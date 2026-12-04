package com.fadcam.ui.faditor.markers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Stepping through the timeline's marks (bookmarks, region starts and ends, the waiting flag of a half-made region), with the
 * name of the mark you land on and "mark 2 of 5". Pure Java, so the host harness checks it ({@code run-step.sh}).
 * Two marks at the same time count as one stop; the first one found names it.
 */
public final class MarkStep {
    private MarkStep() { }

    public enum Kind { BOOKMARK, REGION_START, REGION_END, PENDING }

    /** One stop: where, what it is, what it is called, and its place among all stops (1-based). */
    public static final class Hit {
        public final long timeMs;
        public final Kind kind;
        public final String name;
        public final int index;
        public final int total;
        Hit(long timeMs, Kind kind, String name, int index, int total) {
            this.timeMs = timeMs; this.kind = kind; this.name = name; this.index = index; this.total = total;
        }
    }

    private static final class Stop {
        final long timeMs; final Kind kind; final String name;
        Stop(long t, Kind k, String n) { timeMs = t; kind = k; name = n; }
    }

    private static List<Stop> stops(MarkerWorkspace.State s, long pendingMs) {
        List<Stop> all = new ArrayList<>();
        if (s != null) {
            for (MarkerWorkspace.Point p : s.points) if (p != null) all.add(new Stop(p.timeMs, Kind.BOOKMARK, p.name));
            for (MarkerWorkspace.Region r : s.regions) if (r != null) {
                all.add(new Stop(r.inMs, Kind.REGION_START, r.name));
                all.add(new Stop(r.outMs, Kind.REGION_END, r.name));
            }
        }
        if (pendingMs >= 0) all.add(new Stop(pendingMs, Kind.PENDING, ""));
        Collections.sort(all, (x, y) -> Long.compare(x.timeMs, y.timeMs));   // stable: ties keep insertion order
        List<Stop> out = new ArrayList<>();
        for (Stop st : all) if (out.isEmpty() || out.get(out.size() - 1).timeMs != st.timeMs) out.add(st);
        return out;
    }

    /** How many different times carry a mark. */
    public static int total(MarkerWorkspace.State s, long pendingMs) { return stops(s, pendingMs).size(); }

    /** The next (or previous) stop strictly after (before) {@code fromMs}, or null. */
    public static Hit step(MarkerWorkspace.State s, long fromMs, boolean forward, long pendingMs) {
        List<Stop> st = stops(s, pendingMs);
        if (forward) {
            for (int i = 0; i < st.size(); i++) if (st.get(i).timeMs > fromMs) return hit(st, i);
        } else {
            for (int i = st.size() - 1; i >= 0; i--) if (st.get(i).timeMs < fromMs) return hit(st, i);
        }
        return null;
    }

    /** The number of the last mark at or before {@code atMs} (0 when the playhead is before the first). */
    public static int position(MarkerWorkspace.State s, long atMs, long pendingMs) {
        List<Stop> st = stops(s, pendingMs);
        int n = 0;
        for (Stop x : st) if (x.timeMs <= atMs) n++;
        return n;
    }

    private static Hit hit(List<Stop> st, int i) {
        Stop x = st.get(i);
        return new Hit(x.timeMs, x.kind, x.name, i + 1, st.size());
    }
}
