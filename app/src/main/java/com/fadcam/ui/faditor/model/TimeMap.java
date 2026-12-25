package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * THE ONE ANSWER TO "WHERE DOES THIS EDITOR MOMENT LAND IN THE EXPORTED FILE" (job STU-5).
 *
 * <p>The editor's timeline is a plain sum of clip spans: a transition is drawn over the seam and
 * takes no time. The export overlaps the two clips at a transition instead, so the file is
 * shorter than the timeline, and everything after a seam sits earlier in the file by the
 * transitions before it (LEDGER §2d, proved on the Note 9 2026-08-03: a picture-in-picture at
 * editor 5501 ms appears at 4.90 s after one 600 ms transition).</p>
 *
 * <p>Overlays were corrected for that long ago ({@code ExportManager.editorTimeOffsetFor});
 * music, voiceover, picture-in-picture sound and the black tail were not, so a voiceover after
 * two transitions came in late and the file ended on black. They all ask this class now, and
 * {@code editorTimeOffsetFor} is {@link #offsetBeforeClip}.</p>
 *
 * <p>The mapping, for every seam {@code s} with an effective transition {@code T} and editor
 * point {@code P} (where the next clip starts on the editor timeline):
 * {@code file(t) = t - sum over seams of clamp(t - P, 0, T)}. Before a seam nothing is taken
 * away; from {@code P + T} on, the whole transition is; the incoming clip's first {@code T}
 * ms (which the export plays under the blend, not after it) fold onto the end of the blend.
 * The result never goes backwards, so a sound placed in that fold starts where the next
 * clip's own picture starts.</p>
 *
 * <p><b>Cut jumps</b> (STU-B3, 2026-11-15): struck words and cut silences stay on the editor
 * timeline but the file jumps over them ({@link CutJumps}). Every jump before {@code t} is taken
 * away too; inside a jump the time folds onto the jump's end. No jump lies under a transition,
 * so the two never overlap and the map still never goes backwards.</p>
 *
 * <p>Pure: no Android, no media. Built once per export from the timeline as it is then.</p>
 */
public final class TimeMap {

    /** Editor start of every master clip; one extra entry at the end = where the track ends. */
    private final long[] clipStartMs;
    /** Editor end of every master clip's visual span (= the next start unless clips overlap at a transition). */
    private final long[] clipEndMs;
    /** Effective transition at seam s (after clip s), 0 where there is none. */
    private final long[] seamMs;
    /**
     * What each seam takes off the editor clock on the way to the file: the transition's length while clips sit end
     * to end on the editor (the older clock), 0 when they already overlap there (STU-5 choice A).
     */
    private final long[] swallowMs;
    /** Where the file jumps over struck words and cut silences (editor clock). */
    @NonNull private final CutJumps cuts;

    private TimeMap(@NonNull long[] clipStartMs, @NonNull long[] clipEndMs, @NonNull long[] seamMs,
                    @NonNull long[] swallowMs, @NonNull CutJumps cuts) {
        this.clipStartMs = clipStartMs;
        this.clipEndMs = clipEndMs;
        this.seamMs = seamMs;
        this.swallowMs = swallowMs;
        this.cuts = cuts;
    }

    @NonNull
    public static TimeMap of(@NonNull Timeline timeline) {
        int n = timeline.getClipCount();
        long[] starts = new long[n + 1];
        long cursor = 0L;
        for (int i = 0; i < n; i++) {
            starts[i] = cursor;
            cursor += timeline.getClip(i).getVisualDurationMs();
        }
        starts[n] = cursor;
        long[] seams = seamLengths(timeline);
        // Choice A: the editor already overlaps the clips, so its starts ARE the file's and nothing is taken away.
        boolean overlap = timeline.isClipsOverlapAtTransitions();
        if (overlap) {
            long off = 0L;
            for (int i = 1; i <= n; i++) {
                if (i - 1 < seams.length) off += seams[i - 1];
                starts[i] -= off;
            }
        }
        long[] ends = new long[n];
        for (int i = 0; i < n; i++) ends[i] = starts[i] + timeline.getClip(i).getVisualDurationMs();
        long[] swallow = overlap ? new long[seams.length] : seams;
        return new TimeMap(starts, ends, seams, swallow, CutJumps.of(timeline));
    }

    /** The jumps this map takes away (never null; empty when nothing is struck or cut). */
    @NonNull
    public CutJumps cuts() { return cuts; }

    public int clipCount() { return clipStartMs.length - 1; }

    /** Editor start of master clip {@code i} (the sum of the visual spans before it). */
    public long clipEditorStartMs(int i) {
        return clipStartMs[Math.max(0, Math.min(i, clipStartMs.length - 1))];
    }

    /**
     * Editor end of master clip {@code i}'s visual span. Use this, not the next clip's start, for "where clip i ends":
     * the two are the same while clips sit end to end, and part by the blend once they overlap (STU-5 choice A).
     */
    public long clipEditorEndMs(int i) {
        if (clipEndMs.length == 0) return 0L;
        return clipEndMs[Math.max(0, Math.min(i, clipEndMs.length - 1))];
    }

    /** Effective length of the transition after clip {@code seam}; 0 if none. */
    public long seamMs(int seam) {
        return seam >= 0 && seam < seamMs.length ? seamMs[seam] : 0L;
    }

    /**
     * True when editor moment {@code editorMs} is drawn by the export's TRANSITION piece: the last
     * {@code T} ms of the outgoing clip's visual span, {@code [end(s) - T, end(s))}, at every seam with a
     * transition. That holds on both clocks: end to end, the blend plays over the outgoing tail and the
     * incoming head folds onto its end; overlapped (choice A), the incoming clip starts at {@code end(s) - T}.
     * The preview asks this so it draws a frame the way the export's piece for that moment does (STU-7
     * step 2, transitions per piece).
     */
    public boolean inTransitionPiece(long editorMs) {
        for (int s = 0; s < seamMs.length; s++) {
            long t = seamMs[s];
            if (t > 0L && editorMs >= clipEndMs[s] - t && editorMs < clipEndMs[s]) return true;
        }
        return false;
    }

    /** How much of clip {@code i}'s head the transition before it plays under the blend. */
    public long headMs(int i) { return seamMs(i - 1); }

    /** Every transition's effective length added up: how much shorter the file is. */
    public long totalSwallowedMs() {
        long all = 0L;
        for (long t : swallowMs) all += t;
        return all;
    }

    /**
     * Editor time minus file time for anything hosted by master clip {@code i}: the transitions
     * at every seam before it. A clip off the master track (the black tail) lies past every seam.
     */
    public long offsetBeforeClip(int i) {
        if (i < 0 || i > swallowMs.length) return totalSwallowedMs();
        long off = 0L;
        for (int s = 0; s < i && s < swallowMs.length; s++) off += swallowMs[s];
        return off;
    }

    /**
     * Editor time minus file time at editor moment {@code editorMs} inside master clip
     * {@code i}: the transitions before the clip plus every jump before the moment. What an
     * export piece adds to its composition clock to read the editor's clock (STU-B3).
     */
    public long offsetAt(int i, long editorMs) {
        return offsetBeforeClip(i) + cuts.cutBeforeMs(editorMs);
    }

    /**
     * The editor time of a frame in an export piece: its presentation time (that piece's own
     * clock, from 0) plus the editor time the piece starts at.
     *
     * <p>Every overlay in a piece reads its keys on the editor's clock this way. Placement always
     * did; the PiP and image EFFECT values used the presentation time alone, so in any piece but
     * the first (after a transition, or a later chunk) a PiP sat in the right place with the
     * wrong blur or colour (Codex round 2, R2-FX-04). One method so the two cannot part again.</p>
     */
    public static long chunkToEditorMs(long presentationTimeUs, long editorTimeOffsetMs) {
        return presentationTimeUs / 1000L + editorTimeOffsetMs;
    }

    /** Microsecond counterpart for shutter samples. Pass the same piece offset as the preview/export map. */
    public static long chunkToEditorUs(long presentationTimeUs, long editorTimeOffsetMs) {
        return presentationTimeUs + editorTimeOffsetMs * 1000L;
    }

    /** Where editor time {@code editorMs} lands in the exported file. */
    public long editorToFileMs(long editorMs) {
        long out = editorMs - cuts.cutBeforeMs(editorMs);
        for (int s = 0; s < swallowMs.length; s++) {
            long t = swallowMs[s];
            if (t <= 0L) continue;
            long into = editorMs - clipStartMs[s + 1];
            if (into <= 0L) continue;
            out -= Math.min(into, t);
        }
        return out;
    }

    /**
     * Clip-local time (timeline ms from the clip's own start, the base of its fades, opacity,
     * placement and volume keys) of source position {@code sourceMs}. The export starts a clip
     * after a transition part-way in, so an item's clock does not begin at clip-local 0.
     */
    public static long clipLocalMsAt(@NonNull Clip clip, long sourceMs) {
        float speed = Math.max(0.1f, clip.getSpeedMultiplier());
        return Math.max(0L, Math.round((sourceMs - clip.getInPointMs()) / (double) speed));
    }

    // ── The transition rules, moved here from ExportManager unchanged ──────────────────────

    /** The transition on the seam after clip {@code seam}: the FIRST one listed, as the export reads it. */
    @Nullable
    public static Transition transitionAtSeam(@NonNull Timeline timeline, int seam) {
        for (Transition t : timeline.getTransitions()) {
            if (t.clipIndex == seam) return t;
        }
        return null;
    }

    /**
     * {@link #effectiveTransitionMs} on every seam (0 = no transition there), in one go through the transitions: a film
     * full of them asked seam by seam goes through all of them for every seam, and does it on every tick.
     */
    @NonNull
    static long[] seamLengths(@NonNull Timeline timeline) {
        int seams = Math.max(0, timeline.getClipCount() - 1);
        long[] out = new long[seams];
        if (timeline.getTransitions().isEmpty()) return out;
        Transition[] at = new Transition[seams + 2];                // by seam + 1, with nothing at both ends
        for (Transition t : timeline.getTransitions()) {
            if (t.clipIndex >= 0 && t.clipIndex < seams && at[t.clipIndex + 1] == null) at[t.clipIndex + 1] = t;
        }
        // A transition left on the last clip still claims its share of it, as transitionAtSeam finds it.
        at[seams + 1] = transitionAtSeam(timeline, seams);
        for (int s = 0; s < seams; s++) {
            if (at[s + 1] == null) continue;
            out[s] = Math.min(Math.max(0L, at[s + 1].durationMs),
                    Math.min(budgetOnClip(timeline, at[s + 1], s, at[s]), budgetOnClip(timeline, at[s + 1], s + 1, at[s + 2])));
        }
        return out;
    }

    /**
     * Effective TIMELINE-ms length of the transition at {@code seam}, clamped so it can never
     * take more than either clip it straddles can give it.
     */
    public static long effectiveTransitionMs(@NonNull Timeline timeline,
                                             @NonNull Transition trans, int seam) {
        long d = Math.max(0L, trans.durationMs);
        if (seam >= 0 && seam < timeline.getClipCount()) {
            d = Math.min(d, transitionBudgetOnClip(timeline, trans, seam, /* clipIsOutgoing = */ true));
        }
        int next = seam + 1;
        if (next >= 0 && next < timeline.getClipCount()) {
            d = Math.min(d, transitionBudgetOnClip(timeline, trans, next, /* clipIsOutgoing = */ false));
        }
        return d;
    }

    /**
     * How much of the clip at {@code clipIndex} the transition may claim: the whole trimmed
     * clip, unless the clip has a transition on both seams that together overspend it; then
     * each gets a share in proportion to its authored length.
     */
    static long transitionBudgetOnClip(@NonNull Timeline timeline, @NonNull Transition trans,
                                       int clipIndex, boolean clipIsOutgoing) {
        return budgetOnClip(timeline, trans, clipIndex,
                transitionAtSeam(timeline, clipIsOutgoing ? clipIndex - 1 : clipIndex));
    }

    /** {@code other} = the transition on the clip's other seam, or null. */
    private static long budgetOnClip(@NonNull Timeline timeline, @NonNull Transition trans, int clipIndex,
                                     @Nullable Transition other) {
        long clipLen = Math.max(0L, timeline.getClip(clipIndex).getTrimmedDurationMs());
        if (other == null) return clipLen;
        long mine = Math.max(0L, trans.durationMs);
        long theirs = Math.max(0L, other.durationMs);
        if (mine + theirs <= clipLen || mine + theirs == 0) return clipLen;
        return Math.max(0L, (clipLen * mine) / (mine + theirs));
    }
}
