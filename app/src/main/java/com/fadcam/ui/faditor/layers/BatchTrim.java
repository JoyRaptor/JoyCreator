package com.fadcam.ui.faditor.layers;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi-select trim (STU-F4, trim half): cut the start or the end of every selected object at the playhead. Pure
 * logic, no Android: the editor reads each object's absolute start and end, asks for a plan, applies it inside ONE
 * undo step and reverses it from the recorded "before" values.
 *
 * Rule: the playhead must sit strictly inside the object, leaving at least {@link #MIN_MS} on the kept side;
 * anything else is left alone (a trim never deletes or stretches an object).
 */
public final class BatchTrim {
    public enum Edge { START, END }

    public static final long MIN_MS = 100L;

    public static final class Change {
        public final int index;
        public final long beforeStart, beforeEnd, afterStart, afterEnd;

        Change(int index, long beforeStart, long beforeEnd, long afterStart, long afterEnd) {
            this.index = index;
            this.beforeStart = beforeStart;
            this.beforeEnd = beforeEnd;
            this.afterStart = afterStart;
            this.afterEnd = afterEnd;
        }

        public boolean changed() { return beforeStart != afterStart || beforeEnd != afterEnd; }

        /** How far the start moved (audio reads this much further into its source). */
        public long startDelta() { return afterStart - beforeStart; }
    }

    private BatchTrim() {}

    public static List<Change> plan(long[] startMs, long[] endMs, Edge edge, long playheadMs) {
        List<Change> out = new ArrayList<>(startMs.length);
        for (int i = 0; i < startMs.length; i++) {
            long s = startMs[i], e = endMs[i];
            long ns = s, ne = e;
            if (edge == Edge.START) {
                if (playheadMs > s && e - playheadMs >= MIN_MS) ns = playheadMs;
            } else {
                if (playheadMs < e && playheadMs - s >= MIN_MS) ne = playheadMs;
            }
            out.add(new Change(i, s, e, ns, ne));
        }
        return out;
    }

    public static boolean anyChanged(List<Change> plan) {
        for (Change c : plan) if (c.changed()) return true;
        return false;
    }
}
