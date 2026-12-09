package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.Map;

/**
 * STU-5 choice A: moving a project onto the clock where clips overlap at a transition, without changing what it shows.
 *
 * <p>Turning the clock on moves every clip after a transition earlier by the blends before it. Every layer then moves
 * by the change in the start of the clip it sat over (the editor's own ripple rule, {@link Timeline#applyAnchorShift}),
 * so it stays over the same footage; a layer in a clip's first blend-length lands over that head inside the blend,
 * where the older preview showed it. Sounds, pictures-in-picture, sprites, grades and visualizers move the same way;
 * captions follow their clips. Done in ripple mode whatever the project's own mode, then the mode is put back: this is
 * a change of clock, not an edit.</p>
 *
 * <p>Once only: the flag is saved with the project ({@code clipsOverlapAtTransitions}), so a migrated project, or an
 * undo snapshot taken after, is never shifted again. {@link #off} runs it backwards (the older clock stays selectable).
 * Pure: tools/jvm-harness/OverlapMigrationTest.</p>
 */
public final class OverlapMigration {

    /**
     * Old projects move onto the new clock when they open, and new projects start on it. On since 12-08 (STU-5 choice A
     * step 8, after the timeline drew overlapping clips); the older clock stays selectable per project in Settings.
     */
    public static final boolean ENABLED = true;

    private OverlapMigration() { }

    /** Move {@code tl} onto the overlapping clock. Returns true if it was not on it already. */
    public static boolean on(@NonNull Timeline tl) {
        return change(tl, true);
    }

    /** Back to the older clock (clips end to end), moving layers the other way. Returns true if it changed. */
    public static boolean off(@NonNull Timeline tl) {
        return change(tl, false);
    }

    /**
     * STU-5h: where times kept outside the timeline (bookmarks, region ends: their own sidecar file) land when they
     * were written on the other clock. Each moves with the footage under it, by the same rule as a layer's start, so a
     * bookmark after a transition stays on its frame instead of landing up to one blend late. Returns new times; the
     * timeline itself is left as it was.
     */
    @NonNull
    public static long[] moveTimes(@NonNull Timeline tl, boolean writtenOnOverlap, @NonNull long[] times) {
        long[] out = times.clone();
        boolean now = tl.isClipsOverlapAtTransitions();
        if (now == writtenOnOverlap) return out;
        Map<String, Long> before;
        tl.setClipsOverlapAtTransitions(writtenOnOverlap);
        try {
            before = tl.captureClipStarts();
        } finally {
            tl.setClipsOverlapAtTransitions(now);
        }
        for (int i = 0; i < out.length; i++) out[i] = Math.max(0L, out[i] + tl.rippleDeltaAt(out[i], before));
        return out;
    }

    private static boolean change(@NonNull Timeline tl, boolean overlap) {
        if (tl.isClipsOverlapAtTransitions() == overlap) return false;
        Map<String, Long> before = tl.captureClipStarts();
        String mode = tl.getRippleMode();
        tl.setClipsOverlapAtTransitions(overlap);
        tl.setRippleMode("ripple");
        try {
            tl.applyAnchorShift(before);
        } finally {
            tl.setRippleMode(mode);
        }
        tl.resyncAttachedVisualizers();
        return true;
    }
}
