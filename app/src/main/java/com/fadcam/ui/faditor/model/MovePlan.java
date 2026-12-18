package com.fadcam.ui.faditor.model;

/**
 * STU-8v: every decision the merged Move tab makes, as plain numbers (owner's picks 12-18,
 * {@code tasks/design/STU-8v_move_tab_build_spec.md}). The activity gathers the numbers, asks here, and applies the
 * answer; nothing here knows about views, lanes as objects, or undo.
 *
 * <p>One rule per button, each keeping one thing fixed:</p>
 * <ul>
 *   <li><b>Up, in front / Down, behind</b> hop to the nearest lane that is free over the object's time, or a new lane
 *       at the top / bottom when none is. A hop is never refused.</li>
 *   <li><b>New lane above / below</b> go in directly beside the object's own lane.</li>
 *   <li><b>Start here / End here</b>: something with no fixed length (text, sticker, picture, sprite, visualizer,
 *       adjustment layer) has that edge sent to the playhead, stopping at a neighbour on its lane; a video or sound
 *       clip (its length is its footage) slides, same length, so that edge lands on the playhead.</li>
 *   <li><b>Full length</b> grows both ends until something stops it (a neighbour, the film's start or end, for a clip
 *       the end of its footage); a second tap when it already fills its gap gives the whole film (all its footage)
 *       in a free lane in front.</li>
 *   <li><b>Line up</b> moves it, same length, so its start / centre / end meets the target's.</li>
 *   <li>A taken spot never refuses a move: it hops in front ({@link #landingRow}).</li>
 * </ul>
 *
 * <p>Rows count from 0 at the top lane. Times are milliseconds; an object that runs on to the end of the project is
 * given its resolved end by the caller. Plain Java, tested off the phone ({@code tools/jvm-harness/run-moveplan.sh}).</p>
 */
public final class MovePlan {
    private MovePlan() {}

    /** A hop or landing that needs a new lane: at the top going up, at the bottom going down. */
    public static final int NEW_LANE = -2;
    /** The object is on no lane of this band. */
    public static final int NO_LANE = -1;

    /** What a time button did, so the toast can say it. */
    public enum Outcome {
        /** An edge moved out to the target. */
        GREW,
        /** An edge moved in to the target. */
        PULLED,
        /** An edge stopped at a neighbour (or the film's start) before the target. */
        STOPPED,
        /** Already there. */
        UNCHANGED,
        /** Start here with the playhead past the end (or within the shortest length of it). */
        REFUSED_PAST_END,
        /** End here with the playhead before the start (or within the shortest length of it). */
        REFUSED_BEFORE_START,
        /** Full length filled the gap between its neighbours. */
        FILLED,
        /** Full length reached the whole film on its own lane. */
        WHOLE_FILM,
        /** Already the whole film. */
        ALREADY_WHOLE,
        /** The second tap: the whole film, in a free lane in front. */
        WHOLE_IN_FREE_LANE,
        /** A clip shows all its footage again. */
        FOOTAGE,
        /** A clip grew as far as its neighbours (or the film's start or end) allow. */
        FOOTAGE_STOPPED,
        /** A clip already shows all its footage. */
        ALREADY_ALL_FOOTAGE,
        /** The second tap on a clip: all its footage, in a free lane in front. */
        ALL_FOOTAGE_IN_FREE_LANE
    }

    /** Which edges a line-up meets. */
    public enum Edge { START, CENTRE, END }

    /** A new start and end for something with no fixed length, and what happened. */
    public static final class Span {
        public final long start, end;
        public final Outcome outcome;
        /** Where an edge stopped ({@link Outcome#STOPPED}), else 0. */
        public final long stopMs;
        private final long fromStart, fromEnd;

        Span(long start, long end, Outcome outcome, long stopMs, long fromStart, long fromEnd) {
            this.start = start;
            this.end = end;
            this.outcome = outcome;
            this.stopMs = stopMs;
            this.fromStart = fromStart;
            this.fromEnd = fromEnd;
        }

        /** Whether applying it changes anything. */
        public boolean changes() { return start != fromStart || end != fromEnd; }

        /** The second tap of Full length: it only fits in a lane that is free over the whole film. */
        public boolean needsFreeLane() { return outcome == Outcome.WHOLE_IN_FREE_LANE; }
    }

    /** A new footage window for a video or sound clip, and what happened. */
    public static final class Footage {
        public final ItemOps.Window window;
        public final Outcome outcome;

        Footage(ItemOps.Window window, Outcome outcome) {
            this.window = window;
            this.outcome = outcome;
        }

        /** The second tap of Full length on a clip: it goes into a lane free over all its footage. */
        public boolean needsFreeLane() { return outcome == Outcome.ALL_FOOTAGE_IN_FREE_LANE; }
    }

    /**
     * Whether an object's length is its footage, so the flags slide it rather than stretch it: a video clip and a
     * sound clip. A still picture placed as a clip has no footage to keep and stretches like a title.
     *
     * @param payloadKind {@code TimedItem.payloadKind()}: "clip", "audioClip", "textOverlay", "sprite", ...
     */
    public static boolean hasFixedLength(String payloadKind, boolean stillClip) {
        return "audioClip".equals(payloadKind) || ("clip".equals(payloadKind) && !stillClip);
    }

    // ── LANE ─────────────────────────────────────────────────────────────────────────────────────

    /** Whether Up (Down) is offered at all: not on the top (bottom) lane, as the old edge rule. */
    public static boolean offersStep(int row, int laneCount, boolean up) {
        return LaneRules.neighbourRow(row, laneCount, up) >= 0;
    }

    /**
     * Up, in front / Down, behind: the nearest row above ({@code up}) or below that is free over the object's time,
     * hopping over any lane whose objects are in the way.
     *
     * @param free whether each lane, top first, is free over the object's time (its own lane's entry is not read)
     * @return that row; {@link #NEW_LANE} when no lane that way is free; {@link #NO_LANE} when {@code row} is no lane
     */
    public static int hopRow(int row, boolean[] free, boolean up) {
        if (row < 0 || row >= free.length) return NO_LANE;
        final int step = up ? -1 : 1;
        for (int r = row + step; r >= 0 && r < free.length; r += step) {
            if (free[r]) return r;
        }
        return NEW_LANE;
    }

    /** New lane above / below: the band index the new lane is inserted at (between the object's lane and its neighbour). */
    public static int insertAt(int row, boolean above) {
        return above ? row : row + 1;
    }

    /**
     * Where an object lands after a slide or a line-up: its own lane when the new time is free there, else the hop in
     * front ({@link #hopRow} going up, which may be {@link #NEW_LANE}).
     *
     * @param free whether each lane, top first, is free over the object's NEW time (the object itself left out)
     */
    public static int landingRow(int row, boolean[] free) {
        if (row >= 0 && row < free.length && free[row]) return row;
        return hopRow(row, free, true);
    }

    // ── ROOM ─────────────────────────────────────────────────────────────────────────────────────

    /**
     * How far the object's edges may grow on its own lane: from the end of the nearest neighbour before it (or the
     * film's start) to the start of the nearest neighbour after it (or the film's end). Never inside the object: an
     * object already past the film's end keeps its end.
     *
     * @param os      the starts of the other objects on its lane
     * @param oe      their ends, same order
     * @param filmEnd the film's end; 0 or less when unknown (then nothing stops the end but a neighbour)
     * @return {lo, hi}
     */
    public static long[] room(long start, long end, long[] os, long[] oe, long filmEnd) {
        long lo = 0L;
        long hi = filmEnd > 0 ? filmEnd : Long.MAX_VALUE;
        final int n = Math.min(os.length, oe.length);
        for (int i = 0; i < n; i++) {
            if (oe[i] <= start) lo = Math.max(lo, oe[i]);
            if (os[i] >= end) hi = Math.min(hi, os[i]);
        }
        return new long[] {Math.min(lo, start), Math.max(hi, end)};
    }

    // ── TIME: no fixed length ────────────────────────────────────────────────────────────────────

    /**
     * Start here on something with no fixed length: its front goes to {@code target}, stretching or pulling it in; the
     * end stays. It stops at {@code lo} (a neighbour's end, or 0). Refused when the target is past the end or within
     * the shortest length of it.
     */
    public static Span stretchStart(long start, long end, long target, long lo, long minLen) {
        if (target > end - Math.max(1L, minLen)) {
            return new Span(start, end, Outcome.REFUSED_PAST_END, 0L, start, end);
        }
        final long floor = Math.max(0L, Math.min(lo, start));
        if (target < floor) return new Span(floor, end, Outcome.STOPPED, floor, start, end);
        if (target == start) return new Span(start, end, Outcome.UNCHANGED, 0L, start, end);
        return new Span(target, end, target < start ? Outcome.GREW : Outcome.PULLED, 0L, start, end);
    }

    /** End here: the mirror of {@link #stretchStart}; it stops at {@code hi} (a neighbour's start, or the film's end). */
    public static Span stretchEnd(long start, long end, long target, long hi, long minLen) {
        if (target < start + Math.max(1L, minLen)) {
            return new Span(start, end, Outcome.REFUSED_BEFORE_START, 0L, start, end);
        }
        final long ceil = Math.max(hi, end);
        if (target > ceil) return new Span(start, ceil, Outcome.STOPPED, ceil, start, end);
        if (target == end) return new Span(start, end, Outcome.UNCHANGED, 0L, start, end);
        return new Span(start, target, target > end ? Outcome.GREW : Outcome.PULLED, 0L, start, end);
    }

    /**
     * Full length on something with no fixed length: fill the gap between its neighbours ({@code lo..hi}, see
     * {@link #room}). When it already fills it, the whole film, which then needs a free lane (the second tap).
     */
    public static Span fill(long start, long end, long lo, long hi, long filmEnd) {
        if (start > lo || end < hi) {
            return new Span(lo, hi, lo <= 0 && hi >= filmEnd ? Outcome.WHOLE_FILM : Outcome.FILLED, 0L, start, end);
        }
        if (start <= 0 && end >= filmEnd) return new Span(start, end, Outcome.ALREADY_WHOLE, 0L, start, end);
        return new Span(0L, filmEnd, Outcome.WHOLE_IN_FREE_LANE, 0L, start, end);
    }

    // ── TIME: video and sound ────────────────────────────────────────────────────────────────────

    /** Start here / End here on a clip: the start that puts its start (or, {@code byEnd}, its end) on the target. */
    public static long slideStart(long len, long target, boolean byEnd) {
        return Math.max(0L, byEnd ? target - len : target);
    }

    /**
     * Full length on a video or sound clip: undo its trims, front and back, as far as {@code lo..hi} (its neighbours,
     * the film's start and end) and its footage allow; a side with room keeps growing when the other is blocked. The
     * handles' own rule does the sums ({@link ItemOps#trimLeftTo}, {@link ItemOps#trimRightTo}), so footage, speed and
     * the shortest length are counted exactly as a drag counts them. When it cannot grow and is not yet all its
     * footage: all its footage, placed so every moment of it stays where it was in the film (or at 0), in a free lane.
     */
    public static Footage fillFootage(ItemOps.Window w, long lo, long hi, long minLen) {
        final ItemOps.Window grown = ItemOps.trimRightTo(ItemOps.trimLeftTo(w, lo, lo, minLen), hi, hi, minLen);
        final boolean changed = grown.startMs != w.startMs || grown.inMs != w.inMs || grown.outMs != w.outMs;
        if (changed) return new Footage(grown, allFootage(grown) ? Outcome.FOOTAGE : Outcome.FOOTAGE_STOPPED);
        if (allFootage(w) || w.sourceMs <= 0) return new Footage(w, Outcome.ALREADY_ALL_FOOTAGE);
        final long back = SplitPoint.timelineMs(0L, w.inMs, w.speed);   // the footage before its in-point, on the timeline
        return new Footage(w.at(Math.max(0L, w.startMs - back), 0L, w.sourceMs), Outcome.ALL_FOOTAGE_IN_FREE_LANE);
    }

    private static boolean allFootage(ItemOps.Window w) {
        return w.inMs <= 0 && (w.sourceMs <= 0 || w.outMs >= w.sourceMs);
    }

    // ── LINE UP ──────────────────────────────────────────────────────────────────────────────────

    /** The start that lines an object of length {@code len} up with a target's start, centre or end. */
    public static long alignStart(long len, long tStart, long tEnd, Edge e) {
        final long s;
        switch (e) {
            case END: s = tEnd - len; break;
            case CENTRE: s = Math.round((tStart + tEnd) / 2.0 - len / 2.0); break;
            default: s = tStart; break;
        }
        return Math.max(0L, s);
    }

    /** Several selected: each lines up with the FIRST, which stays put. Returns the new starts (input untouched). */
    public static long[] alignEachOther(long[] starts, long[] lens, Edge e) {
        final long[] out = starts.clone();
        if (out.length == 0) return out;
        final long ts = starts[0], te = starts[0] + lens[0];
        for (int i = 1; i < out.length; i++) out[i] = alignStart(lens[i], ts, te, e);
        return out;
    }

    // ── NEAREST ──────────────────────────────────────────────────────────────────────────────────

    /** The other objects' indexes, nearest first by the distance between centres; a tie keeps their order. */
    public static int[] nearestOrder(long start, long end, long[] os, long[] oe) {
        final int n = Math.min(os.length, oe.length);
        final Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        final long twiceCentre = start + end;
        java.util.Arrays.sort(idx, (a, b) -> Long.compare(Math.abs(os[a] + oe[a] - twiceCentre),
                Math.abs(os[b] + oe[b] - twiceCentre)));   // stable: ties keep the timeline's order
        final int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = idx[i];
        return out;
    }

    /** A tap on the target chip: the next nearest after {@code current}, back to the nearest after the farthest. */
    public static int nextInOrder(int[] order, int current) {
        if (order.length == 0) return -1;
        for (int i = 0; i < order.length; i++) {
            if (order[i] == current) return order[(i + 1) % order.length];
        }
        return order[0];
    }
}
