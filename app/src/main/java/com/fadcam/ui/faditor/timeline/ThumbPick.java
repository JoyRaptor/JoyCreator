package com.fadcam.ui.faditor.timeline;

/**
 * Which cached thumbnail shows a clip's own first frame (STU-8r).
 *
 * <p>Thumbnails are cached per SOURCE file as one strip spanning the whole file, so the picture for a piece of a
 * cut clip is the one whose source time is nearest at or before the piece's in-point, not always the first.
 * Plain Java.</p>
 */
public final class ThumbPick {
    private ThumbPick() {}

    /** floor(inPointMs / sourceDurationMs * count) clamped to [0, count-1]; 0 when the duration or count is unknown. */
    public static int indexFor(long inPointMs, long sourceDurationMs, int count) {
        if (count <= 0 || sourceDurationMs <= 0 || inPointMs <= 0) return 0;
        long idx = (inPointMs * (long) count) / sourceDurationMs;
        return (int) Math.min(count - 1, Math.max(0, idx));
    }
}
