package com.fadcam.ui.faditor.model;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The sound taken out of a video clip ("Extract audio"): it plays exactly what the clip played, where the clip plays it.
 *
 * <p>The extracted file holds the whole source's sound from its start, so the clip's trim maps onto it unchanged. The
 * sound starts where the clip starts on the timeline, plays the clip's trimmed part at the clip's speed, and keeps the
 * clip's level, volume curve (its fades are part of it), pan, channels and pan curve. Owner-facing bug 12-22: it used to
 * land at 0:00 at the source's full length and 1x, out of sync, while the clip itself was muted.
 *
 * <p>Not carried, because a sound clip has no place for them: cut-out silences inside the clip and a clip's loop.
 */
public final class ExtractedSound {

    private ExtractedSound() {}

    /**
     * @param clip       the clip the sound comes from, as it is now (read when the extraction finishes: it may have
     *                   moved, been trimmed or sped up meanwhile)
     * @param startMs    where that clip starts on the timeline now
     * @param levelWas   the clip's own level before Extract audio muted it
     * @param mutedWas   whether the clip's sound was already off
     * @param fileMs     length of the extracted file; 0 or less when unknown (then the clip's source length)
     */
    @NonNull
    public static AudioClip make(@NonNull Clip clip, long startMs, @NonNull Uri file, long fileMs,
                                 float levelWas, boolean mutedWas, @Nullable int[] waveform, @NonNull String label) {
        long length = Math.max(fileMs, clip.getSourceDurationMs());
        AudioClip sound = new AudioClip(file, length);
        sound.setInPointMs(clip.getInPointMs());
        sound.setOutPointMs(Math.min(clip.getOutPointMs(), length));
        sound.setSpeed(clip.getSpeedMultiplier());
        sound.setOffsetMs(startMs);
        sound.setVolumeLevel(levelWas);
        sound.setMuted(mutedWas);
        if (clip.hasVolumeKeyframes()) sound.setVolumeKeyframes(clip.getVolumeKeyframes());
        sound.setPan(clip.getPan());
        sound.setChannelMode(clip.getChannelMode());
        if (!clip.getPanKeys().isEmpty()) sound.setPanKeys(clip.getPanKeys());
        sound.setLabel(label);
        if (waveform != null) sound.setWaveform(waveform);
        return sound;
    }
}
