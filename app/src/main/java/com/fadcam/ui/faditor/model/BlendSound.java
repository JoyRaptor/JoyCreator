package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * How two clips' sound crosses over under a transition (STU-transfade): the one place it is worked out, for the film and
 * the preview. Both clips are heard for the whole blend; the first goes down as the second comes up.
 *
 * <p>A clip that has a fade of its own there keeps it as it was drawn and gets nothing more: crossed over as well, a
 * fade of one second would be heard as a much steeper one. The first clip is only turned down when there is a second
 * sound to hear.</p>
 *
 * <p>To change how it crosses over, change {@link #up}. It is a straight line, as an own fade and a cross-fade pill are
 * ({@link AudioCrossfade#progressAt}); {@code (float) Math.sin(p * Math.PI / 2)} would hold two different sounds at one
 * loudness through the middle, and be louder than either where they are alike.</p>
 */
public final class BlendSound {
    private BlendSound() {}

    /** A curve is handed on as this many straight pieces. */
    private static final int PIECES = 16;
    /** At or under this part of its own level a clip's end counts as faded out. */
    private static final float SILENT = 0.02f;

    /** The second clip's part, {@code p} (0 to 1) of the way through the blend. */
    static float up(float p) { return p; }

    /** The first clip's part: the same, backwards. */
    static float down(float p) { return up(1f - p); }

    /**
     * What the first clip is turned down by over the last {@code blendMs} of it, on its own clock; null = nothing.
     *
     * @param nextHeard whether the second clip has any sound under the blend
     */
    @Nullable
    public static SoundHandOver first(@NonNull Clip clip, long blendMs, boolean nextHeard) {
        long end = clip.getTrimmedDurationMs();
        if (!nextHeard || blendMs <= 0 || fadedOutAt(clip, end)) return null;
        return curve(end - blendMs, blendMs, false);
    }

    /** What the second clip comes up by over its first {@code blendMs}, on its own clock; null = nothing. */
    @Nullable
    public static SoundHandOver second(@NonNull Clip clip, long blendMs) {
        if (blendMs <= 0 || fadedOutAt(clip, 0)) return null;
        return curve(0, blendMs, true);
    }

    /** Whether a clip gives any sound at all, as far as its own knobs say. A file without a sound track is the caller's to know. */
    public static boolean heard(@NonNull Clip clip) {
        return !clip.isImageClip() && !clip.isAudioMuted() && clip.getVolumeLevel() > 0f;
    }

    /**
     * Where the second clip's sound under the blend comes from and goes: {from, to, start}, the first two in ms of its file,
     * the last in ms of the film. It ends to the ms where the clip's own piece takes over, so nothing is heard twice or left out.
     *
     * @param overMs     where the blend is over in the film
     * @param freeFromMs the row it is laid on holds something else before this
     * @return null when there is nothing to lay
     */
    @Nullable
    public static long[] head(@NonNull Clip next, long blendMs, long overMs, long freeFromMs) {
        float speed = next.getSpeedMultiplier();
        long to = Math.min(next.getOutPointMs(), next.getInPointMs() + PreviewClock.mediaSpanRoundF(speed, blendMs));
        // the length a piece of the film gets (ExportManager.masterAudioItem, PieceSpan)
        long start = overMs - (long) ((to - next.getInPointMs()) / Math.max(0.1f, speed));
        long from = next.getInPointMs();
        long late = Math.max(0L, freeFromMs - start);
        if (late > 0) {
            from = Math.min(to, from + PreviewClock.mediaSpanRoundF(speed, late));
            start = overMs - (long) ((to - from) / Math.max(0.1f, speed));
        }
        to = Math.min(to, next.getSourceDurationMs());
        return to <= from ? null : new long[]{from, to, start};
    }

    /**
     * The same piece as a sound of its own, for the preview: the clip's trim, speed, level, volume curve, pan, effect cards and
     * clean-up switch, coming up by {@link #second}.
     *
     * @param startMs where the second clip starts on the timeline
     */
    @NonNull
    public static AudioClip headSound(@NonNull Clip next, long blendMs, long startMs, @NonNull android.net.Uri file) {
        AudioClip s = ExtractedSound.make(next, startMs, file, 0L, next.getVolumeLevel(), false, null, "blend");
        long[] h = head(next, blendMs, startMs + blendMs, Long.MIN_VALUE / 4);
        if (h != null) s.setOutPointMs(h[1]);
        s.setVoiceFxEnabled(next.isVoiceFxEnabled());
        if (next.getAudioFx() != null) s.setAudioFx(next.getAudioFx().copy());
        s.setHandOver(second(next, blendMs));
        return s;
    }

    private static boolean fadedOutAt(@NonNull Clip clip, long clipMs) {
        return clip.hasVolumeKeyframes() && clip.volumeAt(clipMs) <= clip.getVolumeLevel() * SILENT;
    }

    @NonNull
    private static SoundHandOver curve(long fromMs, long blendMs, boolean up) {
        long[] ms = new long[PIECES + 1];
        float[] gain = new float[PIECES + 1];
        for (int i = 0; i <= PIECES; i++) {
            float p = i / (float) PIECES;
            ms[i] = fromMs + Math.round(p * (double) blendMs);
            gain[i] = up ? up(p) : down(p);
        }
        return new SoundHandOver(ms, gain);
    }
}
