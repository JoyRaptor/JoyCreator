package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A tap on a silence (STU-B3): cut a yellow candidate, or put a cut silence back. Only the clip's cut spans and
 * silence marks change; the clip keeps its length on the timeline and playback and export jump over the cut, the
 * whole program together, so no layer moves. Moved out of the editor (STU-8 C-3) so the edit bracket's test runs
 * the editor's own sums.
 */
public final class SilenceTap {
    private SilenceTap() {}

    /** The clip's cut spans and silence marks after the tap, and whether it put a cut back. */
    public static final class Result {
        @NonNull public final List<long[]> cuts;
        @NonNull public final List<long[]> marks;
        public final boolean putBack;

        Result(@NonNull List<long[]> cuts, @NonNull List<long[]> marks, boolean putBack) {
            this.cuts = cuts;
            this.marks = marks;
            this.putBack = putBack;
        }
    }

    /**
     * @param showingMarks whether the yellow marks are on screen: a cut put back becomes a mark again only then
     */
    @NonNull
    public static Result toggle(@NonNull List<long[]> cuts, @NonNull List<long[]> marks, long startMs, long endMs,
                                boolean showingMarks) {
        for (int i = 0; i < cuts.size(); i++) {
            long[] s = cuts.get(i);
            if (s[0] == startMs && s[1] == endMs) {
                List<long[]> left = EditBracket.copy(cuts);
                left.remove(i);
                List<long[]> m = EditBracket.copy(marks);
                if (showingMarks) {
                    m.add(new long[]{startMs, endMs});
                    Collections.sort(m, (a, b) -> Long.compare(a[0], b[0]));
                }
                return new Result(left, m, true);
            }
        }
        List<long[]> spans = EditBracket.copy(cuts);
        spans.add(new long[]{startMs, endMs});
        Collections.sort(spans, (a, b) -> Long.compare(a[0], b[0]));
        List<long[]> merged = new ArrayList<>();
        for (long[] s : spans) {
            if (!merged.isEmpty() && s[0] <= merged.get(merged.size() - 1)[1] + 1) {
                merged.get(merged.size() - 1)[1] = Math.max(merged.get(merged.size() - 1)[1], s[1]);
            } else {
                merged.add(new long[]{s[0], s[1]});
            }
        }
        List<long[]> m = EditBracket.copy(marks);
        m.removeIf(c -> c[0] == startMs && c[1] == endMs);
        return new Result(merged, m, false);
    }
}
