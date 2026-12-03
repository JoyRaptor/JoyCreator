package com.fadcam.ui.faditor.markers;

import java.util.ArrayList;
import java.util.List;

/**
 * Auto-markers, "chapters" (tasks/SPEC_AUTO_MARKERS_20261124.md, owner decision 3): a busy stretch of moments (a busy two
 * minutes) reads better as ONE region than as a dozen flags. Pure Java, tested off the device.
 *
 * <p>Moments are chained in time order: a moment joins the stretch when it is within {@code gapMs} of the one before it. A
 * stretch with at least {@code minCount} moments becomes a chapter that runs from its first moment to its last plus
 * {@code padMs}; anything else stays a plain mark.</p>
 */
public final class MomentChapters {
    private MomentChapters() {}

    /** One busy stretch: timeline in/out and how many moments it holds. */
    public static final class Chapter {
        public final long inMs, outMs;
        public final int count;

        Chapter(long inMs, long outMs, int count) {
            this.inMs = inMs;
            this.outMs = outMs;
            this.count = count;
        }
    }

    /** The chapters, and the marks that were not part of one (both in timeline order). */
    public static final class Result {
        public final List<Chapter> chapters = new ArrayList<>();
        public final List<AutoMarkMapper.Mark> loose = new ArrayList<>();
    }

    public static Result group(List<AutoMarkMapper.Mark> marks, long gapMs, int minCount, long padMs) {
        Result r = new Result();
        if (marks == null || marks.isEmpty()) return r;
        int need = Math.max(2, minCount);
        List<AutoMarkMapper.Mark> sorted = new ArrayList<>(marks);
        sorted.sort((a, b) -> Long.compare(a.timelineMs, b.timelineMs));
        int from = 0;
        for (int i = 1; i <= sorted.size(); i++) {
            boolean end = i == sorted.size() || sorted.get(i).timelineMs - sorted.get(i - 1).timelineMs > gapMs;
            if (!end) continue;
            int n = i - from;
            if (n >= need) {
                long in = sorted.get(from).timelineMs;
                long out = Math.max(in + 1, sorted.get(i - 1).timelineMs + Math.max(0L, padMs));
                r.chapters.add(new Chapter(in, out, n));
            } else {
                r.loose.addAll(sorted.subList(from, i));
            }
            from = i;
        }
        return r;
    }
}
