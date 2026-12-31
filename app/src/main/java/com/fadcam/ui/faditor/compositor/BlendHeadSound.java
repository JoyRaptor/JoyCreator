package com.fadcam.ui.faditor.compositor;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.BlendSound;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.VolumeKeyframe;

import java.io.File;
import java.util.function.Supplier;

/**
 * The incoming clip's sound under a transition, in the preview (STU-transfade). The film's own player is still on the outgoing
 * clip there; this plays the incoming one's start beside it, through the chain the film is made with and coming up as it does
 * there ({@link BlendSound}). It holds nothing past the end of the transition, so it cannot run on by itself.
 *
 * <p>Costs one sound decoder and one audio output from a few seconds before a transition to its end. Main thread only.</p>
 */
public final class BlendHeadSound {
    /** Further off than this from where the film is, it is put right. */
    private static final long OFF_MS = 80;
    /** A jump costs a moment of silence: not more often than this. */
    private static final long BETWEEN_JUMPS_MS = 700;

    @NonNull private final Context context;
    @Nullable private AudioClipPreviewPlayer player;
    @Nullable private AudioClip sound;
    /** What it was made for: another clip, or the same one changed, is made anew. */
    @Nullable private String madeFor;
    private Supplier<Float> level = () -> 1f;
    private boolean playing;
    private long jumpedAt;

    public BlendHeadSound(@NonNull Context context) { this.context = context; }

    /**
     * Has it ready to play. Cheap when it is already.
     *
     * @param startMs where {@code next} starts on the timeline
     * @param level   0 while the clip or its lane is muted, else the film's sound-group volume
     */
    public void ready(@NonNull Clip next, long blendMs, long startMs, @NonNull Uri film, boolean voiceBypassed,
                      @NonNull Supplier<Float> level) {
        this.level = level;
        String clean = next.getCleanSoundFile();
        Uri file = clean != null && new File(clean).isFile() ? Uri.fromFile(new File(clean)) : film;
        String key = key(next, blendMs, startMs, file, voiceBypassed);
        if (key.equals(madeFor)) return;
        release();
        madeFor = key;
        sound = BlendSound.headSound(next, blendMs, startMs, file);
        player = new AudioClipPreviewPlayer(context, sound, -1, voiceBypassed, sound.isVoiceFxEnabled(), () -> this.level.get());
        player.prepareAsync();
    }

    /** Whether there is a second sound to hear under the transition, now. */
    public boolean isHeard() { return player != null && player.hasSoundTrack() && level.get() > 0f; }

    /**
     * Where the film is, and whether it plays.
     *
     * @param inMs how far into the incoming clip, on the timeline's clock
     */
    public void follow(long inMs, boolean plays) {
        if (player == null || sound == null || !player.hasSoundTrack()) return;
        if (!plays || inMs < 0) {
            stop();
            return;
        }
        player.refresh();   // a mute or a group's volume moved meanwhile
        long at = sound.getInPointMs() + Math.round(inMs * (double) sound.getSpeed());
        if (at >= sound.getOutPointMs()) return;   // it ends there by itself
        long now = SystemClock.uptimeMillis();
        boolean off = Math.abs(player.getCurrentPosition() - at) > OFF_MS * Math.max(1f, sound.getSpeed());
        if (off && (!playing || player.isPlaying() && now - jumpedAt > BETWEEN_JUMPS_MS)) {
            player.seekTo(at);
            jumpedAt = now;
        }
        if (!playing) {
            playing = true;
            player.start();
        }
    }

    /** Not heard any more; ready to go on from anywhere. */
    public void stop() {
        playing = false;
        if (player != null && player.getPlayWhenReady()) player.pause();
    }

    public void release() {
        playing = false;
        madeFor = null;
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
