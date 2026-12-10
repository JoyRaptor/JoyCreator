package com.fadcam.ui.faditor.layers;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi-select trim (STU-F4, the trim half): cut every selected object at the playhead, either its
 * front edge or its back edge. Pure logic, no Android: the editor reads each object's window, asks
 * for a plan, applies it inside ONE undo step and reverses it from the recorded "before" values.
 *
 * <p>Only an object the playhead is inside (start &lt; playhead &lt; end) is touched; one wholly
 * before or after it is left alone. An open-ended object ({@link Long#MAX_VALUE}) keeps its open
 * end on a front cut and gets a real end on a back cut. No object is cut shorter than
 * {@link #MIN_MS}, and a cut never moves an edge outward (an object already shorter is left as it is).</p>
 */
public final class BatchTrim {
    public enum Edge { START, END }

    /** The shortest an object may be left, so a cut never makes it invisible or un-grabbable. */
    public static final long MIN_MS = 100L;

    /** What to do to one object; {@code changed()} is false when nothing would move. */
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
    }

    private BatchTrim() {}

    public static List<Change> plan(long[] startMs, long[] endMs, long playheadMs, Edge edge) {
        List<Change> out = new ArrayList<>(startMs.length);
        for (int i = 0; i < startMs.length; i++) {
            long s = startMs[i], e = endMs[i];
            long ns = s, ne = e;
            if (playheadMs > s && playheadMs < e) {
                if (edge == Edge.START) {
                    ns = e == Long.MAX_VALUE ? playheadMs : Math.max(s, Math.min(playheadMs, e - MIN_MS));
                } else {
                    ne = Math.min(e, Math.max(playheadMs, s + MIN_MS));
                }
            }
            out.add(new Change(i, s, e, ns, ne));
        }
        return out;
    }

    /**
     * W1-P012: trim every object by the SAME amount from one edge. START moves each front edge
     * later by {@code amountMs}; END moves each back edge earlier. Each object is clamped on its own
     * so it keeps at least {@link #MIN_MS}; one already that short is left alone. An open-ended
     * object ({@link Long#MAX_VALUE}) has no back edge to pull in, so END leaves it as it is.
     */
    public static List<Change> planBy(long[] startMs, long[] endMs, long amountMs, Edge edge) {
        List<Change> out = new ArrayList<>(startMs.length);
        long amt = Math.max(0, amountMs);
        for (int i = 0; i < startMs.length; i++) {
            long s = startMs[i], e = endMs[i];
            long ns = s, ne = e;
            if (edge == Edge.START) {
                ns = e == Long.MAX_VALUE ? s + amt : Math.max(s, Math.min(s + amt, e - MIN_MS));
            } else if (e != Long.MAX_VALUE) {
                ne = Math.min(e, Math.max(e - amt, s + MIN_MS));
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
