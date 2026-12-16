package com.fadcam.ui.faditor.export;

/**
 * STU-8m (D-5): which export pieces carry a visualizer. The preview draws a visualizer across its whole time range,
 * over whatever is under it; the export used to hand it only to the pieces of the one film clip it takes its sound
 * from (never to a picture clip, a blend, or anything when its sound is a sound clip), so a visualizer longer than
 * its clip, or on a song, went missing from the film.
 *
 * <p>Now a piece carries every visualizer whose time range touches the piece; the drawing passes keep their own exact
 * gate (start to end, editor time), so this only spares a piece passes that would draw nothing. The margin covers
 * the small offsets between the export clock and editor time (a blend's head, a loop's lead-in).</p>
 */
public final class VisualizerSpan {
    /** Slack around a piece, ms: a visualizer this close is handed over and its own gate decides. */
    static final long MARGIN_MS = 2_000L;

    private VisualizerSpan() {}

    /**
     * Whether a visualizer on editor time {@code [startMs, endMs]} may draw in a piece starting at editor time
     * {@code pieceFromMs} and lasting {@code pieceMs} (unknown, 0 or less: every visualizer is handed over).
     */
    public static boolean onPiece(long startMs, long endMs, long pieceFromMs, long pieceMs) {
        if (pieceMs <= 0) return true;
        return endMs >= pieceFromMs - MARGIN_MS && startMs <= pieceFromMs + pieceMs + MARGIN_MS;
    }
}
