package com.fadcam.ui.faditor.audio.live;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.os.Process;

import com.fadcam.FLog;

/**
 * The one sound output of all the preview's lanes, and the thread that mixes for it. It is asked for once and kept, so a lane
 * never takes an output from the film. While it is warm and the film has not begun it plays silence; what is mixed is always
 * the moment of the film that is heard when the sound comes out.
 */
final class LaneOutput extends Thread {
    private static final String TAG = "LaneOutput";
    private static final int BLOCK = LaneMixer.RATE / 100;

    private final LaneMixer mixer;
    private final LaneFollower follower;
    private final FilmClock clock;
    private final Runnable noOutput;

    private volatile boolean quit, playing, ready, timed;
    private volatile long seekTo = -1;
    /** What the sound path adds after the output has taken a frame, learnt from its own times. */
    private volatile long pathNs = 40_000_000L;
    private AudioTrack track;
    private boolean refused;
    private long written;
    private final AudioTimestamp stamp = new AudioTimestamp();
    private long stampAskedNs;
    private boolean stamped;

    LaneOutput(LaneMixer mixer, FilmClock clock, Runnable noOutput) {
        super("lane-mixer");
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
                int n = track.write(block, 0, block.length, AudioTrack.WRITE_BLOCKING);
                if (n < 0) { FLog.w(TAG, "the output is gone: " + n); drop(); continue; }
                written += n / 2;
            }
        } catch (InterruptedException ignored) {
        } finally {
            drop();
            mixer.close();
        }
    }

    private boolean begin() {
        if (refused) return false;
        if (track == null) {
            try {
                int min = AudioTrack.getMinBufferSize(LaneMixer.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT);
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(LaneMixer.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
                        .setBufferSizeInBytes(Math.max(min, LaneMixer.RATE * 8 * 6 / 100)).build();
                if (track.getState() != AudioTrack.STATE_INITIALIZED) throw new IllegalStateException("not initialised");
            } catch (RuntimeException e) {
                FLog.e(TAG, "the phone gives no sound output for the lanes", e);
                drop();
                refused = true;
                noOutput.run();
                return false;
            }
        }
        if (track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
            written = 0;
            stamped = false;
            stampAskedNs = 0;
            track.play();
        }
        return true;
    }

    /** Stops at once and forgets what was still to come. The output itself is kept. */
    private void rest() {
        if (track == null || track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) return;
        track.pause();
        track.flush();
        written = 0;
        stamped = false;
    }

    private void drop() {
        if (track != null) try { track.release(); } catch (RuntimeException ignored) { }
        track = null;
    }

    /** When the next frame written will be heard. */
    private long heardNs() {
        long now = System.nanoTime();
        if (now - stampAskedNs > (stamped ? 200_000_000L : 10_000_000L)) {
            stampAskedNs = now;
            if (track.getTimestamp(stamp) && stamp.framePosition > 0 && now - stamp.nanoTime < 1_000_000_000L) {
                long head = track.getPlaybackHeadPosition() & 0xFFFFFFFFL;
                long path = stamp.nanoTime + frames(head - stamp.framePosition) - now;
                if (path > 0 && path < 500_000_000L) pathNs = stamped ? (pathNs * 7 + path) / 8 : path;
                stamped = timed = true;
            }
        }
        if (stamped) return stamp.nanoTime + frames(written - stamp.framePosition);
        return now + frames(written - (track.getPlaybackHeadPosition() & 0xFFFFFFFFL)) + pathNs;
    }

    private static long frames(long n) { return n * 1_000_000_000L / LaneMixer.RATE; }
}
