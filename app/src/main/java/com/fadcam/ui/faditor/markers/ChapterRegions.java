package com.fadcam.ui.faditor.markers;

import java.util.ArrayList;
import java.util.List;

/**
 * Chapter regions from bookmarks: each bookmark starts a chapter that runs to the next bookmark (the last to the end of
 * the project), with an "Intro" before the first one. Pure, so the same plan can be tested on a laptop. Chapters shorter
 * than {@code minMs} are folded into the one before, and a chapter that already exists is not added twice.
 */
public final class ChapterRegions {
    private ChapterRegions() { }

    public static List<MarkerWorkspace.Region> plan(MarkerWorkspace.State state, long durationMs, long minMs) {
        List<MarkerWorkspace.Region> out = new ArrayList<>();
        if (state == null || durationMs <= 0L) return out;
        List<MarkerWorkspace.Point> kept = new ArrayList<>();
        long last = 0L;
        for (MarkerWorkspace.Point p : state.sortedPoints()) {
            if (p.timeMs < 0L || p.timeMs >= durationMs) continue;
            long t = p.timeMs < minMs ? 0L : p.timeMs;           // a mark just after the start begins at the start
            if (!kept.isEmpty() && t - last < minMs) continue;     // too close to the one before: that chapter absorbs it
            if (durationMs - t < minMs && !kept.isEmpty()) continue; // too close to the end
            MarkerWorkspace.Point q = p.copy();
            q.timeMs = t;
            kept.add(q);
            last = t;
        }
        if (kept.isEmpty()) return out;
        List<long[]> spans = new ArrayList<>();
        List<String> names = new ArrayList<>();
        if (kept.get(0).timeMs > 0L) { spans.add(new long[]{0L, kept.get(0).timeMs}); names.add("Intro"); }
        for (int i = 0; i < kept.size(); i++) {
            long end = i + 1 < kept.size() ? kept.get(i + 1).timeMs : durationMs;
            spans.add(new long[]{kept.get(i).timeMs, end});
            names.add(kept.get(i).name == null || kept.get(i).name.trim().isEmpty() ? "Chapter" : kept.get(i).name);
        }
        for (int i = 0; i < spans.size(); i++) {
            if (exists(state, spans.get(i))) continue;
            MarkerWorkspace.Region r = new MarkerWorkspace.Region(names.get(i), spans.get(i)[0], spans.get(i)[1], i % 4);
            r.exportEnabled = false;
            out.add(r);
        }
        return out;
    }

    private static boolean exists(MarkerWorkspace.State s, long[] span) {
        for (MarkerWorkspace.Region r : s.regions) if (r != null && r.inMs == span[0] && r.outMs == span[1]) return true;
        return false;
    }
}
