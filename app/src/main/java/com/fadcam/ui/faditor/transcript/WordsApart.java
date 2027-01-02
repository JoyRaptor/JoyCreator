package com.fadcam.ui.faditor.transcript;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.CutSpanMerge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where the word page and the film disagree: words cut out and not struck (an Undo of an older version left them so), and words struck
 * and still heard (Joybot's strikes of an older version). A word counts as cut when its middle is, so a silence cut that only touches
 * it does not count; one over the edge of a trimmed clip is never asked about, as striking does not cut it. Pure.
 */
public final class WordsApart {
    private WordsApart() { }

    /** Their places in the transcript, first to last; of a clip or sound that plays {@code inMs} to {@code outMs}. */
    @NonNull
    public static List<Integer> cutNotStruck(@NonNull Transcript t, long inMs, long outMs, @NonNull List<long[]> cuts) {
        return find(t, inMs, outMs, cuts, false);
    }

    @NonNull
    public static List<Integer> struckNotCut(@NonNull Transcript t, long inMs, long outMs, @NonNull List<long[]> cuts) {
        return find(t, inMs, outMs, cuts, true);
    }

    @NonNull
    private static List<Integer> find(@NonNull Transcript t, long inMs, long outMs, @NonNull List<long[]> cuts, boolean struck) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < t.words.size(); i++) {
            TranscriptWord w = t.words.get(i);
            if (w.startMs < inMs || w.endMs > outMs || w.struck != struck) continue;
            if (isCut(w, cuts) != struck) out.add(i);
        }
        return out;
    }

    private static boolean isCut(@NonNull TranscriptWord w, @NonNull List<long[]> cuts) {
        long mid = (w.startMs + w.endMs) / 2;
        for (long[] s : cuts) if (mid >= s[0] && mid < s[1]) return true;
        return false;
    }

    /** The cuts with these words heard again. What struck words and silences take out stays out. */
    @NonNull
    public static List<long[]> putBack(@NonNull Transcript t, long inMs, long outMs, @NonNull List<long[]> cuts, @NonNull List<Integer> which) {
        List<long[]> left = new ArrayList<>();
        for (long[] s : cuts) left.add(s.clone());
        for (int i : which) {
            long[] w = around(t.words.get(i), inMs, outMs);
            List<long[]> next = new ArrayList<>();
            for (long[] s : left) {
                if (w[1] <= s[0] || w[0] >= s[1]) { next.add(s); continue; }
                // What is left between two words that were cut in one is no silence of its own.
                if (w[0] - s[0] > JOIN_MS) next.add(new long[]{s[0], w[0]});
                if (s[1] - w[1] > JOIN_MS) next.add(new long[]{w[1], s[1]});
            }
            left = next;
        }
        List<Integer> struck = new ArrayList<>();
        for (int i = 0; i < t.words.size(); i++) {
            TranscriptWord w = t.words.get(i);
            if (w.struck && w.startMs >= inMs && w.endMs <= outMs && isCut(w, cuts)) struck.add(i);
        }
        return with(t, inMs, outMs, left, struck);
    }

    /** The cuts with these words taken out too, as wide as a strike takes them. */
    @NonNull
    public static List<long[]> with(@NonNull Transcript t, long inMs, long outMs, @NonNull List<long[]> cuts, @NonNull List<Integer> which) {
        List<long[]> spans = new ArrayList<>(), joined = new ArrayList<>();
        for (int i : which) spans.add(around(t.words.get(i), inMs, outMs));
        spans.sort((a, b) -> Long.compare(a[0], b[0]));
        for (long[] s : spans) {
            long[] last = joined.isEmpty() ? null : joined.get(joined.size() - 1);
            if (last != null && s[0] <= last[1] + JOIN_MS) last[1] = Math.max(last[1], s[1]);
            else joined.add(s);
        }
        return CutSpanMerge.rebuild(cuts, joined, Collections.emptyList());
    }

    /** As {@link WordCuts} pads and joins them. */
    private static final long JOIN_MS = 80;

    @NonNull
    private static long[] around(@NonNull TranscriptWord w, long inMs, long outMs) {
        return new long[]{Math.max(inMs, w.startMs - 70), Math.min(outMs, w.endMs + 50)};
    }
}
