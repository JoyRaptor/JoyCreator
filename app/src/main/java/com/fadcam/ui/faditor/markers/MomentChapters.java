package com.fadcam.ui.faditor.markers;

import java.util.ArrayList;
import java.util.List;

/**
 * Auto-markers (SPEC_AUTO_MARKERS owner decision 2): a burst of moments (Detect events or loud sounds) close together is one
 * chapter, so it becomes a region instead of a pile of flags. Pure Java, tested off the device.
 */
public final class MomentChapters {
    private MomentChapters() {}

    /** One chapter: where it starts and ends on the timeline, and how many moments are in it. */
    public static final class Chapter {
        public final String name;
        public final long inMs, outMs;
        public final int count;

        Chapter(String name, long inMs, long outMs, int count) {
            this.name = name; this.inMs = inMs; this.outMs = outMs; this.count = count;
        }
    }

    /**
     * Group moments whose neighbours are at most {@code maxGapMs} apart; keep groups of at least {@code minCount}.
     * Each chapter starts {@code padMs} before its first moment and ends {@code padMs} after its last, kept inside
     * 0..{@code durationMs}. Any input order; never throws.
     */
    public static List<Chapter> group(List<AutoMarkMapper.Mark> marks, long maxGapMs, int minCount, long padMs, long durationMs) {
        List<Chapter> out = new ArrayList<>();
        if (marks == null || marks.isEmpty()) return out;
        long[] t = new long[marks.size()];
        for (int i = 0; i < t.length; i++) t[i] = marks.get(i).timelineMs;
        java.util.Arrays.sort(t);
        int start = 0;
        for (int i = 1; i <= t.length; i++) {
            if (i < t.length && t[i] - t[i - 1] <= maxGapMs) continue;
            int n = i - start;
            if (n >= Math.max(1, minCount)) {
                long in = Math.max(0L, t[start] - padMs);
                long end = Math.min(Math.max(durationMs, t[i - 1]), t[i - 1] + padMs);
                out.add(new Chapter("Chapter " + (out.size() + 1), in, end, n));
            }
            start = i;
        }
        return out;
    }

    /** Drop chapters that overlap a region the project already has (adding twice must not double them). Regions are {in, out}. */
    public static List<Chapter> withoutExisting(List<Chapter> chapters, List<long[]> existing) {
        List<Chapter> out = new ArrayList<>();
        outer:
        for (Chapter c : chapters) {
            for (long[] e : existing) if (e[0] < c.outMs && e[1] > c.inMs) continue outer;
            out.add(c);
        }
        return out;
    }
}
