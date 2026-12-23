package com.fadcam.ui.faditor.audio.live;

import android.content.Context;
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
 * own the lanes were a steady 44 ms behind (Note 9, 12-23).
 */
@OptIn(markerClass = UnstableApi.class)
final class LaneOutput extends Thread {
    private static final String TAG = "LaneOutput";
    private static final int BLOCK = LaneMixer.RATE / 100;
    /** How much is mixed ahead: what a knob takes to be heard. */
    private static final int AHEAD_MS = 80;

    private final Context context;
    private final LaneMixer mixer;
    private final LaneFollower follower;
    private final FilmClock clock;
    private final Runnable noOutput;

    private volatile boolean quit, playing, ready, timed;
    private volatile long seekTo = -1;
    @Nullable private AudioSink sink;
    private boolean refused, running;
    private long written;

    LaneOutput(@NonNull Context context, @NonNull LaneMixer mixer, @NonNull FilmClock clock, @NonNull Runnable noOutput) {
        super("lane-mixer");
        this.context = context;
        this.mixer = mixer;
        this.clock = clock;
        this.noOutput = noOutput;
        follower = new LaneFollower(mixer);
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

    void quit() { quit = true; poke(); }

    /** Something changed: look again. */
    void poke() { synchronized (this) { notifyAll(); } }

    @Override public void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        float[] block = new float[BLOCK * 2];
        ByteBuffer pcm = ByteBuffer.allocateDirect(BLOCK * 4).order(ByteOrder.nativeOrder());
        try {
            while (!quit) {
                long to = seekTo;
                if (to >= 0) {
                    seekTo = -1;
                    follower.reset();
                    mixer.seek(to);
                }
                ready = mixer.ready(BLOCK * 20);
                if (!playing) {
                    rest();
                    boolean settled = mixer.settled();   // the pieces after the first ones too, so that Play has a start
                    synchronized (this) { if (!playing && seekTo < 0 && !quit) wait(ready && settled ? 1000 : 15); }
                    continue;
                }
                if (!begin()) { Thread.sleep(20); continue; }
                follower.next(block, BLOCK, clock.at(heardNs()));
                pcm.clear();
                for (float v : block) pcm.putShort((short) Math.max(-32768, Math.min(32767, Math.round(v * 32768f))));
                pcm.flip();
                long us = written * 1_000_000 / LaneMixer.RATE;
                try {
                    while (!quit && playing && !sink.handleBuffer(pcm, us, 1)) Thread.sleep(3);
                } catch (AudioSink.InitializationException | AudioSink.WriteException e) {
                    if (e instanceof AudioSink.InitializationException) refuse(e);
                    else { FLog.w(TAG, "the output is gone, asked for again", e); drop(); }
                    continue;
                }
                written += BLOCK;
            }
        } catch (InterruptedException ignored) {
        } finally {
            drop();
            mixer.close();
        }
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
