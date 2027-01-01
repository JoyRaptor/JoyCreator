package com.fadcam.ui.faditor.compositor;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Player;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.BlendSound;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.model.VolumeKeyframe;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * The incoming clip's sound under a transition, in the preview (STU-transfade). The film's own player is still on the outgoing
 * clip there; this plays the incoming one's start beside it, through the chain the film is made with and coming up as it does
 * there ({@link BlendSound}). It holds nothing past the end of the transition, so it cannot run on by itself.
 *
 * <p>Costs one sound decoder and one audio output from a few seconds before a transition to its end. Main thread only.</p>
 */
public final class BlendHeadSound {
    /** Further off than this from where the film is, it is put right. Less is not worth the silence a jump costs. */
    private static final long OFF_MS = 250;
    /** A jump costs a moment of silence: not more often than this. */
    private static final long BETWEEN_JUMPS_MS = 700;
    /** A jump takes its time, and the film goes on meanwhile: it goes this far ahead and waits there for the film. */
    private static final long LEAD_MS = 150, MOST_LEAD_MS = 1200;
    /** The playhead ticks twenty times a second: whether the clip was changed is not asked each time. */
    private static final long LOOK_MS = 250;
    /** Ready only in the middle of a transition, the clip before it goes down to its share in this time, not at a stroke. */
    private static final float SLIDE_MS = 100;
    /** Reads the films' openings: a long film's would hold up the picture on the main thread. */
    private static final ExecutorService READER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "blend-sound-read");
        t.setDaemon(true);
        return t;
    });

    @NonNull private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable begin = this::begin;
    @Nullable private AudioClipPreviewPlayer player;
    @Nullable private AudioClip sound;
    /** What it was made for: another clip, or the same one changed, is made anew. */
    @Nullable private String madeFor;
    @Nullable private Clip lookedAt;
    private long lookedMs;
    private long heardSinceMs;
    private Supplier<Float> level = () -> 1f;
    private boolean playing;
    private long jumpedAt;
    /** Where it waits for the film, in ms from the clip's start, or -1. */
    private long waitsAt = -1;
    /** Where the film was when it last played here: somewhere else now means that the playhead was moved. */
    private long lastInMs = Integer.MIN_VALUE;
    /** Grows by what it was late: some phones are slower. */
    private long leadMs = LEAD_MS;
    /** Twice as much after each jump in one transition: where the phone cannot keep up, a sound a little late is better than one in pieces. */
    private long offMs = OFF_MS;
    /** For the log: the jumps made while it played in this transition, and how far from the film it was at the last look. */
    private int jumps;
    private long wasOffMs;

    public BlendHeadSound(@NonNull Context context) { this.context = context; }

    /**
     * Has it ready to play. Cheap when it is already. The file is read on another thread: until that is through there is no second
     * sound, and the picture does not wait for it.
     *
     * @param startMs where {@code next} starts on the timeline
     * @param level   0 while the clip or its lane is muted, else the film's sound-group volume
     */
    public void ready(@NonNull Clip next, long blendMs, long startMs, @NonNull Uri film, boolean voiceBypassed,
                      @NonNull Supplier<Float> level) {
        this.level = level;
        long now = SystemClock.uptimeMillis();
        if (next == lookedAt && now - lookedMs < LOOK_MS) return;
        lookedAt = next;
        lookedMs = now;
        long beganNs = System.nanoTime();
        String clean = next.getCleanSoundFile();
        Uri file = clean != null && new File(clean).isFile() ? Uri.fromFile(new File(clean)) : film;
        String key = key(next, blendMs, startMs, file, voiceBypassed);
        long keyUs = (System.nanoTime() - beganNs) / 1000;
        if (key.equals(madeFor)) return;
        release();
        lookedAt = next;
        madeFor = key;
        sound = BlendSound.headSound(next, blendMs, startMs, file);
        AudioClipPreviewPlayer made = new AudioClipPreviewPlayer(context, sound, -1, voiceBypassed, sound.isVoiceFxEnabled(), () -> this.level.get());
        player = made;
        READER.execute(() -> {
            long readNs = System.nanoTime();
            try {
                made.readSource();
            } catch (RuntimeException e) {   // the film is gone, or its link is dead: no second sound
                FLog.w("BlendHeadSound", "the incoming clip's film could not be read", e);
                return;
            }
            long readMs = (System.nanoTime() - readNs) / 1_000_000;
            main.post(() -> {
                if (player != made || !made.foundSound()) return;   // let go meanwhile, or nothing to hear
                long makeNs = System.nanoTime();
                made.prepareAsync();
                heardSinceMs = SystemClock.uptimeMillis();
                FLog.i("PreviewTiming", "blend-sound read=" + readMs + " ms on its own thread, made=" + (System.nanoTime() - makeNs) / 1000
                        + " us and looked=" + keyUs + " us on the main thread");
            });
        });
    }

    /** Whether there is a second sound to hear under the transition, now. */
    public boolean isHeard() { return player != null && player.hasSoundTrack() && level.get() > 0f; }

    /** What the clip before it is turned down by, where the curve says {@code down}. */
    public float crossing(float down) {
        return 1f - (1f - down) * Math.min(1f, (SystemClock.uptimeMillis() - heardSinceMs) / SLIDE_MS);
    }

    /**
     * Where the film is, and whether it plays.
     *
     * @param inMs how far into the incoming clip, on the timeline's clock
     */
    public void follow(long inMs, boolean plays) {
        if (player == null || sound == null || !player.hasSoundTrack()) return;
        if (!plays || inMs < 0) {
            stop();
            offMs = OFF_MS;
            jumps = 0;
            return;
        }
        player.refresh();   // a mute or a group's volume moved meanwhile
        // All in the timeline's ms, from the incoming clip's start.
        float speed = sound.getSpeed();
        long lengthMs = PreviewClock.editorSpan(speed, sound.getOutPointMs() - sound.getInPointMs());
        if (inMs >= lengthMs) return;   // it ends there by itself
        boolean moved = !playing && waitsAt < 0 && Math.abs(inMs - lastInMs) > OFF_MS;
        lastInMs = inMs;
        if (playing && !player.isPlaying()) return;   // it is filling up, or through
        long now = SystemClock.uptimeMillis();
        if (waitsAt >= 0) {
            boolean ready = player.getPlaybackState() == Player.STATE_READY;
            main.removeCallbacks(begin);
            if (inMs < waitsAt && waitsAt - inMs <= MOST_LEAD_MS) {   // the film is not there yet
                if (ready) main.postDelayed(begin, waitsAt - inMs);
                return;
            }
            if (!ready) return;
            // The film was there first. Late is better than not at all; the next jump goes further ahead.
            leadMs = Math.min(MOST_LEAD_MS, leadMs + Math.max(0, inMs - waitsAt));
            jumpedAt = now;
            begin();
            return;
        }
        wasOffMs = PreviewClock.editorSpan(speed, player.getCurrentPosition() - sound.getInPointMs()) - inMs;
        boolean off = Math.abs(wasOffMs) > offMs;
        // while it plays, only when what is left is worth the gap
        if (off && (!playing || now - jumpedAt > BETWEEN_JUMPS_MS && lengthMs - inMs > 2 * leadMs)) {
            if (playing) {
                offMs *= 2;
                jumps++;
            }
            halt();
            long ahead = Math.min(inMs + leadMs, lengthMs - 1);
            // Too far on, it waits in its place for the film: sent back, it would say those words a second time.
            if (!moved && wasOffMs > 0 && wasOffMs <= MOST_LEAD_MS) ahead = inMs + wasOffMs;
            else player.seekTo(sound.getInPointMs() + PreviewClock.mediaSpan(speed, ahead));
            jumpedAt = now;
            waitsAt = ahead;
        } else if (!playing) {
            begin();
        }
    }

    private void begin() {
        waitsAt = -1;
        if (player == null) return;
        playing = true;
        player.start();
    }

    /** Not heard any more; ready to go on from anywhere. */
    public void stop() {
        if (playing) FLog.i("PreviewTiming", "blend-sound stops: jumps=" + jumps + ", " + wasOffMs + " ms from the film");
        halt();
    }

    private void halt() {
        playing = false;
        waitsAt = -1;
        main.removeCallbacks(begin);
        if (player != null && player.getPlayWhenReady()) player.pause();
    }

    public void release() {
        stop();
        jumps = 0;
        madeFor = null;
        lookedAt = null;
        offMs = OFF_MS;
        sound = null;
        if (player != null) player.release();
        player = null;
    }

    @NonNull
    private static String key(@NonNull Clip c, long blendMs, long startMs, @NonNull Uri file, boolean voiceBypassed) {
        StringBuilder s = new StringBuilder(c.getId()).append('|').append(file).append('|').append(blendMs).append('|').append(startMs)
                .append('|').append(c.getInPointMs()).append('|').append(c.getOutPointMs()).append('|').append(c.getSpeedMultiplier())
                .append('|').append(c.getVolumeLevel()).append('|').append(c.getPan()).append('|').append(c.getChannelMode())
                .append('|').append(c.getPanKeys()).append('|').append(c.isVoiceFxEnabled()).append('|').append(voiceBypassed).append('|');
        for (VolumeKeyframe k : c.getVolumeKeyframes()) s.append(k.timeMs).append(':').append(k.volume).append(' ');
        if (c.getAudioFx() != null) s.append(c.getAudioFx().toJson());
        return s.toString();
    }
}
