package com.fadcam.ui.faditor.export;

/**
 * SPEC_C_SINGLE_FRAME: the bookkeeping that lets {@link ExportManager#exportSingleFrame} reuse
 * {@code ExportManager.buildComposition} — THE one composer — for a single frame instead of
 * growing a second compositor.
 *
 * <p>Two passes over the same deterministic builder:</p>
 * <ol>
 *   <li><b>Record</b> ({@link #framePlan}): every emitted video item reports its
 *       composition start ({@code c0}), its media3-computed duration, and its EDITOR
 *       span ({@code e0}, {@code editorLenMs}). The item whose editor span contains
 *       the requested time is the covering item; the requested time maps into
 *       composition time by {@code c0 + (T - e0) * compLen / editorLen}. The ratio
 *       is 1 for every item except a transition item, whose composition length is
 *       the outgoing-leg only while its editor span also covers the incoming leg —
 *       exactly the compression LEDGER §2d documents.</li>
 *   <li><b>Clamp</b> ({@link #frameClamp}): the builder runs again, emitting ONLY the
 *       covering item, preceded by one black filler of exactly its composition start
 *       so every effect sees the same presentationTimeUs it would see in a full
 *       export, and with the covering item's source window END clamped to just past
 *       the requested frame. The clip's local-clock semantics (clipMsFor,
 *       editorTimeOffsetFor, caption fades) never see the truncation.</li>
 * </ol>
 */
final class FrameExportDirective {
    /** Pass-1 target: editor-timeline ms of the requested frame. */
    final long targetEditorMs;
    /** Pass-2: ordinal (emission order) of the covering item, as recorded in pass 1. */
    final int coveringIndex;
    /** Pass-2: composition start of the covering item == the lead filler's duration. */
    final long leadFillerMs;
    /** Pass-2: covering item's clamped composition length (target + lookahead). */
    final long clampLocalMs;
    /** Pass-2: the covering item's natural composition length (never clamp past it). */
    final long coveringNaturalCompMs;
    /** Number of items this directive has counted so far (both passes). */
    int itemOrdinal = 0;
    /** Clamp pass: true once the covering ordinal has actually been emitted. */
    boolean coveringEmitted = false;
    /** Clamp pass: true once the lead filler has been emitted. */
    boolean leadFillerEmitted = false;
    // Pass-1 recording state.
    private int bestIndex = -1;
    private long bestC0, bestE0, bestCompLen, bestEditorLen;
    private long bestTransitionLegMs = 0;
    private long lastEndCompMs = 0;
    private int lastOrdinal = -1;
    private boolean tailFillerLast = false;

    private FrameExportDirective(long targetEditorMs, int coveringIndex, long leadFillerMs,
                                 long clampLocalMs, long coveringNaturalCompMs) {
        this.targetEditorMs = targetEditorMs;
        this.coveringIndex = coveringIndex;
        this.leadFillerMs = leadFillerMs;
        this.clampLocalMs = clampLocalMs;
        this.coveringNaturalCompMs = coveringNaturalCompMs;
    }

    static FrameExportDirective framePlan(long targetEditorMs) {
        return new FrameExportDirective(targetEditorMs, -1, 0, 0, 0);
    }

    static FrameExportDirective frameClamp(int coveringIndex, long leadFillerMs,
                                           long clampLocalMs, long coveringNaturalCompMs) {
        return new FrameExportDirective(-1, coveringIndex, leadFillerMs, clampLocalMs,
                coveringNaturalCompMs);
    }

    /**
     * STU-8af (12-16): the editor span of loop pass {@code rep} (passes of {@code repMs} timeline ms tile a loop of
     * {@code loopMs}; a still loop is one item over the whole loop). It ran from the pass's start to the loop's END,
     * so the record pass mapped a time inside a later pass by (pass length / rest of the loop): a one-frame export
     * paused on frame 122 of a 2x loop's later pass wrote frame 10 (emulator run 49791780694).
     */
    static long loopRepEditorLenMs(boolean still, long loopMs, long repMs, int rep) {
        if (still) return Math.max(1L, loopMs);
        return Math.max(1L, Math.min(repMs, loopMs - Math.min((long) rep * repMs, loopMs)));
    }

    boolean isRecordPass() { return coveringIndex < 0; }
    boolean isClampPass() { return coveringIndex >= 0; }

    /**
     * STU-5l (12-10): the composition cursor the builder starts this pass with. A clamp pass emits only
     * [lead filler] + [covering item], and the filler gives the covering item's frames their FULL-export
     * presentation times; every item before it is skipped without advancing the cursor. So the cursor must
     * START at the filler's length: that is the covering item's composition start, which its effects are
     * built with (a shader transition's progress = (pts - start) / duration; clip-local clocks for opacity,
     * spine and captions). It started at 0, so a one-frame export inside a shader transition read progress 1
     * (no Defocus blur, the blend already over) wherever the blend did not open the project.
     */
    long startCursorMs() { return isClampPass() ? Math.max(0L, leadFillerMs) : 0L; }

    /** True when the item about to be built at the current site is the covering one. */
    boolean isCoveringItem() { return isClampPass() && itemOrdinal == coveringIndex; }

    /** Count a site that emits nothing in this pass (degenerate / skipped). */
    void skipSite() {
        if (isRecordPass()) {
            throw new IllegalStateException("skipSite outside clamp pass");
        }
        itemOrdinal++;
    }

    /**
     * Note one emitted video item. In the record pass this runs the covering-item
     * match; in the clamp pass it only keeps the ordinal in step with pass 1.
     *
     * @param c0          composition start of the item (the cursor before it)
     * @param compDurMs   the item's media3-computed duration
     * @param e0          the item's start in EDITOR-timeline ms
     * @param editorLenMs the item's span in EDITOR-timeline ms
     */
    void noteItem(long c0, long compDurMs, long e0, long editorLenMs) {
        noteItem(c0, compDurMs, e0, editorLenMs, 0L);
    }

    /**
     * Transition-item variant. {@code transitionLegMs} is the transition's effective
     * length, and it changes the TIME MAPPING, not just the span — see
     * {@link #coveringLocalTargetMs}.
     */
    void noteItem(long c0, long compDurMs, long e0, long editorLenMs, long transitionLegMs) {
        int ordinal = itemOrdinal++;
        if (isClampPass() && ordinal == coveringIndex) {
            coveringEmitted = true;
        }
        if (isRecordPass()) {
            long e1 = e0 + Math.max(1L, editorLenMs);
            if (e0 <= targetEditorMs && targetEditorMs < e1) {
                // LAST match wins: at a seam the transition item is recorded after the
                // main body it overlaps, and the transition is what the preview shows.
                bestIndex = ordinal;
                bestC0 = c0;
                bestE0 = e0;
                bestCompLen = Math.max(1L, compDurMs);
                bestEditorLen = Math.max(1L, editorLenMs);
                bestTransitionLegMs = Math.max(0L, transitionLegMs);
            }
            lastEndCompMs = c0 + Math.max(0L, compDurMs);
            lastOrdinal = ordinal;
        }
    }

    boolean foundCovering() { return bestIndex >= 0; }
    int coveringOrdinal() { return foundCovering() ? bestIndex : lastOrdinal; }
    long coveringNaturalCompMs() { return foundCovering() ? bestCompLen : Math.max(1L, lastEndCompMs); }
    long coveringLeadFillerMs() { return foundCovering() ? Math.max(0L, bestC0) : 0L; }
    /** Pass-1 record: the LAST emitted item was the tail filler. */
    void markTailFiller() { tailFillerLast = true; }
    boolean lastItemWasTailFiller() { return tailFillerLast; }
    boolean wasCoveringEmitted() { return coveringEmitted; }
    long coveringLocalTargetMs() {
        if (!foundCovering()) {
            // Requested time beyond every recorded span (e.g. the tail filler could not
            // be created): fall back to the last emitted frame rather than failing.
            return Math.max(0L, lastEndCompMs - 1L);
        }
        if (bestTransitionLegMs > 0L) {
            // ⚠ A TRANSITION ITEM'S CLOCK IS PIECEWISE, NOT A RATIO. The blend's
            // composition span is 1:1 with the editor's A-side region
            // [e0, e0+leg): at editor time T there, the file shows the blend at
            // progress (T - e0)/leg — the same blend the preview scrubs across the
            // outgoing clip's tail (FaditorEditorActivity.updateScrubTransitionPreview).
            // The incoming leg's head [e0+leg, e0+2·leg) does not exist as plain
            // timeline in the file — its content is the blend's own second half, so
            // editor time there maps to comp = T - leg (blend progress (T-e0-leg)/leg),
            // which is also exactly what the §2d clock (editorTimeOffsetMs) assigns.
            // A linear compLen/editorLen ratio would put a mid-blend playhead at HALF
            // the blend — a visibly half-faded frame where the playhead shows half.
            long leg = bestTransitionLegMs;
            long fromEditor = targetEditorMs - bestE0;
            if (fromEditor >= leg) fromEditor -= leg; // incoming-leg head → blend's second half
            long local = Math.round((double) fromEditor * bestCompLen
                    / (double) Math.max(1L, leg));
            return Math.max(0L, Math.min(bestCompLen - 1L, local));
        }
        long local = Math.round((targetEditorMs - bestE0) * (double) bestCompLen
                / (double) bestEditorLen);
        return Math.max(0L, Math.min(bestCompLen - 1L, local));
    }
}
