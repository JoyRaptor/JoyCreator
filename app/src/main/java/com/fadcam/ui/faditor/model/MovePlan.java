package com.fadcam.ui.faditor.model;

/** STU-8v STUB: the test is written against this first and must fail. */
public final class MovePlan {
    private MovePlan() {}

    public static final int NEW_LANE = -2;
    public static final int NO_LANE = -1;

    public enum Outcome {
        GREW, PULLED, STOPPED, UNCHANGED, REFUSED_PAST_END, REFUSED_BEFORE_START,
        FILLED, WHOLE_FILM, ALREADY_WHOLE, WHOLE_IN_FREE_LANE,
        FOOTAGE, FOOTAGE_STOPPED, ALREADY_ALL_FOOTAGE, ALL_FOOTAGE_IN_FREE_LANE
    }

    public enum Edge { START, CENTRE, END }

    public static final class Span {
        public final long start, end;
        public final Outcome outcome;
        public final long stopMs;
        Span(long start, long end, Outcome outcome, long stopMs) {
            this.start = start; this.end = end; this.outcome = outcome; this.stopMs = stopMs;
        }
        public boolean changes() { return false; }
        public boolean needsFreeLane() { return false; }
    }

    public static final class Footage {
        public final ItemOps.Window window;
        public final Outcome outcome;
        Footage(ItemOps.Window window, Outcome outcome) { this.window = window; this.outcome = outcome; }
        public boolean needsFreeLane() { return false; }
    }

    public static boolean hasFixedLength(String payloadKind, boolean stillClip) { return false; }
    public static boolean offersStep(int row, int laneCount, boolean up) { return LaneRules.neighbourRow(row, laneCount, up) >= 0; }
    public static int hopRow(int row, boolean[] free, boolean up) { return LaneRules.neighbourRow(row, free.length, up); }
    public static int insertAt(int row, boolean above) { return row; }
    public static int landingRow(int row, boolean[] free) { return row; }
    public static long[] room(long start, long end, long[] os, long[] oe, long filmEnd) { return new long[] {0, filmEnd}; }
    public static Span stretchStart(long start, long end, long target, long lo, long minLen) { return new Span(target, end, Outcome.UNCHANGED, 0); }
    public static Span stretchEnd(long start, long end, long target, long hi, long minLen) { return new Span(start, target, Outcome.UNCHANGED, 0); }
    public static long slideStart(long len, long target, boolean byEnd) { return target; }
    public static Span fill(long start, long end, long lo, long hi, long filmEnd) { return new Span(0, filmEnd, Outcome.WHOLE_FILM, 0); }
    public static Footage fillFootage(ItemOps.Window w, long lo, long hi, long minLen) { return new Footage(w, Outcome.UNCHANGED); }
    public static long alignStart(long len, long tStart, long tEnd, Edge e) { return tStart; }
    public static long[] alignEachOther(long[] starts, long[] lens, Edge e) { return starts.clone(); }
    public static int[] nearestOrder(long start, long end, long[] os, long[] oe) { return new int[os.length]; }
    public static int nextInOrder(int[] order, int current) { return current; }
}
