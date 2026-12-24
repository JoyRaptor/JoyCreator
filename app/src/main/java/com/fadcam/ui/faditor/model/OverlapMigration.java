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

    private static boolean change(@NonNull Timeline tl, boolean overlap) {
        if (tl.isClipsOverlapAtTransitions() == overlap) return false;
        tl.syncFilmKeys();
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
        // STU-5h: the marks sidecar is not in the timeline; the editor moves them by this once (MarkerClockShift).
        tl.noteClockChange(before, tl.captureClipStarts());
        return true;
    }
}
