package com.fadcam.ui.faditor.export;

import androidx.annotation.Nullable;

/**
 * The volume a piece of a clip plays at in the export: the flat level, or the level times the clip's drawn
 * envelope read from where the piece starts on the clip's own clock (STU-E3).
 *
 * <p>The body of a clip, its sound-only pass and a transition piece (the clip's tail under the blend) all
 * need the same answer. The transition piece used to take only the flat level, so a fade-out drawn on a clip
 * that ends in a transition came back at full volume for the whole blend and then cut to the next clip.</p>
 */
final class ClipVolumePlan {
    final float level;
    /** Clip-local keyframe times in ms, or null for a flat level. */
    @Nullable final long[] times;
    /** Multipliers over {@link #level}, matching {@link #times}. */
    @Nullable final float[] vols;
    /** Where this piece starts on the clip's own clock. */
    final long startMs;

    private ClipVolumePlan(float level, @Nullable long[] times, @Nullable float[] vols, long startMs) {
        this.level = level; this.times = times; this.vols = vols; this.startMs = startMs;
    }

    boolean hasEnvelope() { return times != null; }

    /** Null when the piece plays at unity with no envelope (nothing to add to the audio chain). */
    @Nullable
    static ClipVolumePlan of(float level, @Nullable long[] times, @Nullable float[] vols, long pieceClipStartMs) {
        if (times != null && vols != null && times.length > 0 && times.length == vols.length) {
            return new ClipVolumePlan(level, times, vols, Math.max(0L, pieceClipStartMs));
        }
        if (Math.abs(level - 1.0f) >= 0.01f) return new ClipVolumePlan(level, null, null, 0L);
        return null;
    }
}
