package com.fadcam.ui.faditor.markers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Chapter regions: the project's marks cut it into stretches, each becoming a named region (start to first mark, mark to
 * next mark, last mark to the end). Pure Java so it is tested off the device. Auto-markers beyond Detect: once Detect or
 * the loud moments have dropped marks, one tap turns them into chapters that can be looped or exported.
 */
public final class ChapterRegions {
    private ChapterRegions() {}

    /** A chapter that already exists (same start and end within this) is not made again. */
    static final long SAME_MS = 100L;

    /**
     * @param points     the project's marks (any order)
     * @param existing   regions already there; chapters matching one are skipped, so adding twice does not double
     * @param durationMs the project's length
     * @param minLenMs   a mark that would leave a stretch shorter than this is not used as a cut
     * @return only the new regions, in time order, "Chapter N" where N is the stretch's place, colours rotating 0..3
     */
    public static List<MarkerWorkspace.Region> make(List<MarkerWorkspace.Point> points,
            List<MarkerWorkspace.Region> existing, long durationMs, long minLenMs) {
        List<MarkerWorkspace.Region> out = new ArrayList<>();
        if (points == null || durationMs <= 0) return out;
        List<Long> times = new ArrayList<>();
        for (MarkerWorkspace.Point p : points) if (p != null && p.timeMs > 0 && p.timeMs < durationMs) times.add(p.timeMs);
        Collections.sort(times);
        List<Long> cuts = new ArrayList<>();
        cuts.add(0L);
        for (long t : times) {
            if (t - cuts.get(cuts.size() - 1) >= minLenMs && durationMs - t >= minLenMs) cuts.add(t);
        }
        cuts.add(durationMs);
        if (cuts.size() < 3) return out;                       // no usable mark: nothing to cut at
        for (int i = 0; i + 1 < cuts.size(); i++) {
            long in = cuts.get(i), end = cuts.get(i + 1);
            if (alreadyThere(existing, in, end)) continue;
            out.add(new MarkerWorkspace.Region("Chapter " + (i + 1), in, end, i % 4));
        }
        return out;
    }

    private static boolean alreadyThere(List<MarkerWorkspace.Region> existing, long in, long out) {
        if (existing == null) return false;
        for (MarkerWorkspace.Region r : existing) {
            if (r != null && Math.abs(r.inMs - in) <= SAME_MS && Math.abs(r.outMs - out) <= SAME_MS) return true;
        }
        return false;
    }
}
