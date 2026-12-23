package com.fadcam.ui.faditor.audio.live;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The one sound output of all the preview's lanes, and the thread that mixes for it. It is asked for once and kept, so a lane
 * never takes an output from the film. While it is warm and the film has not begun it plays silence; what is mixed is always
 * the moment of the film that is heard when the sound comes out.
 *
 * <p>It is Media3's own output, the film player's kind: both then say in the same way what is heard now. With an output of our
 * own the lanes were a steady 44 ms behind (Note 9, 12-23). It wants a thread with a message queue, so every step is a message.
 * Whatever goes wrong in a step, the lanes fall silent and the editor says so; the film and the editor go on.
 */
@OptIn(markerClass = UnstableApi.class)
final class LaneOutput extends HandlerThread {
    private static final String TAG = "LaneOutput";
    private static final int BLOCK = LaneMixer.RATE / 100;
    /**
     * How much is mixed ahead: what a knob takes to be heard. Not less than 100 ms: below that Android sends a sound through
     * another mixer than the film's, with a delay of its own.
     */
    private static final int AHEAD_MS = 120;

    private final Context context;
    private final LaneMixer mixer;
    private final LaneFollower follower;
    private final FilmClock clock;
    private final Runnable noOutput, tell;

    private volatile boolean quit, playing, ready, timed;
    private volatile long seekTo = -1;
    @Nullable private AudioSink sink;
    private boolean refused, running;
    private long written, blockUs;
    private final Handler handler;
    private final Runnable step = this::step;
    private final float[] block = new float[BLOCK * 2];
    private final ByteBuffer pcm = ByteBuffer.allocateDirect(BLOCK * 4).order(ByteOrder.nativeOrder());

    LaneOutput(@NonNull Context context, @NonNull LaneMixer mixer, @NonNull FilmClock clock, @NonNull Runnable noOutput, @NonNull Runnable tell) {
        super("lane-mixer", Process.THREAD_PRIORITY_AUDIO);
        this.context = context;
        this.mixer = mixer;
        this.clock = clock;
        this.noOutput = noOutput;
        this.tell = tell;
        follower = new LaneFollower(mixer);
        start();
        handler = new Handler(getLooper());
        handler.post(step);
    }

    /** Read what is heard from {@code frame} on; nothing is played. */
    void park(long frame) {
        ready = false;
        playing = false;
        seekTo = frame;
        poke();
    }

    /** As {@link #park}, and the output is started, silent until the film plays. */
    void warm(long frame) {
        ready = false;
        timed = false;
        seekTo = frame;
        playing = true;
        poke();
    }

    /** The first sounds are read, and the output says when it is heard. */
    boolean ready() { return ready && (timed || refused); }

    boolean sounds() { return ready; }

    boolean playing() { return playing; }

    int jumps() { return follower.jumps(); }

    /** Lets go of everything and ends the thread. */
    void end() { quit = true; poke(); }

    /** Something changed: look again. */
    void poke() {
        handler.removeCallbacks(step);
        handler.post(step);
    }

    private void step() {
        if (quit) {
            drop();
            mixer.close();
            quitSafely();
            return;
        }
        long again;
        try {
            again = playing && !refused ? play() : rests();
        } catch (RuntimeException e) {
            refuse(e);
            again = 1000;
        }
        handler.removeCallbacks(step);
        handler.postDelayed(step, again);
    }

    /** A new place, if one was given. */
    private void place() {
        long to = seekTo;
        if (to < 0) return;
        seekTo = -1;
        pcm.limit(0);
        follower.reset();
        mixer.seek(to);
    }

    /** Nothing plays: read ahead. @return when to look again, in ms */
    private long rests() {
        rest();
        place();
        ready = mixer.ready(BLOCK * 20);
        boolean settled = mixer.settled();   // the pieces after the first ones too, so that Play has a start
        return ready && settled ? 1000 : 15;
    }

    /** Mixes until the output is full. @return when it has room again, in ms */
    private long play() {
        place();
        ready = mixer.ready(BLOCK * 20);
        if (!begin()) return 20;
        try {
            for (int i = 0; i < 20; i++) {
                if (!pcm.hasRemaining()) {
                    long film = clock.at(heardNs());
                    follower.next(block, BLOCK, film);
                    if (written % (LaneMixer.RATE * 2L) == 0) {
                        tell.run();
                        FLog.d(TAG, "film " + film * 1000 / LaneMixer.RATE + " ms, lanes " + Math.round(follower.place() * 1000 / LaneMixer.RATE)
                            + " ms, missed " + mixer.missed() * 1000 / LaneMixer.RATE + " ms, reading " + mixer.reading() + ", put right " + follower.jumps());
                    }
                    pcm.clear();
                    for (float v : block) pcm.putShort((short) Math.max(-32768, Math.min(32767, Math.round(v * 32768f))));
                    pcm.flip();
                    blockUs = written * 1_000_000 / LaneMixer.RATE;
                    written += BLOCK;
                }
                if (!sink.handleBuffer(pcm, blockUs, 1)) return 4;
                pcm.limit(0);
            }
        } catch (AudioSink.InitializationException e) {
            refuse(e);
        } catch (AudioSink.WriteException e) {
            FLog.w(TAG, "the output is gone, asked for again", e);
            drop();
        }
        return 0;
    }

    private void refuse(Exception why) {
        FLog.e(TAG, "the phone gives no sound output for the lanes", why);
        drop();
        refused = true;
        noOutput.run();
    }

    private boolean begin() {
        if (refused) return false;
        if (sink == null) {
            try {
                sink = new DefaultAudioSink.Builder(context).setEnableAudioTrackPlaybackParams(false)
                        .setAudioTrackBufferSizeProvider((min, encoding, mode, frame, rate, bitrate, speed) -> Math.max(min, rate * frame / 1000 * AHEAD_MS)).build();
                sink.configure(new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_16BIT)
                        .setSampleRate(LaneMixer.RATE).setChannelCount(2).build(), 0, null);
            } catch (AudioSink.ConfigurationException | RuntimeException e) {
                refuse(e);
                return false;
            }
            running = false;
        }
        if (!running) {
            written = 0;
            pcm.limit(0);
            running = true;
            sink.play();
        }
        return true;
    }

    /** Stops at once and forgets what was still to come. The output itself is kept. */
    private void rest() {
        if (sink == null || !running) return;
        running = false;
        sink.pause();
        sink.flush();
        written = 0;
    }

    private void drop() {
        if (sink != null) try {
            sink.reset();
            sink.release();
        } catch (RuntimeException ignored) { }
        sink = null;
        running = false;
    }

    /** When the next frame written will be heard. */
    private long heardNs() {
        long now = System.nanoTime(), us = written * 1_000_000 / LaneMixer.RATE, heard = sink.getCurrentPositionUs(false);
        if (heard == AudioSink.CURRENT_POSITION_NOT_SET) return now + (us + 40_000) * 1000;
        if (heard > 20_000) timed = true;
        return now + (us - heard) * 1000;
    }
}
