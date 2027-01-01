package com.fadcam.ui.faditor.transcript;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.CutSpanMerge;

import java.util.ArrayList;
import java.util.List;

/**
 * What struck words take out of their clip or sound: one road for the hand on the transcript page and for Joybot (STU-botstrike; he
 * marked the words and left them playing). Pure.
 */
public final class WordCuts {
    private WordCuts() { }

    /**
     * The cuts of a clip or sound that plays {@code inMs} to {@code outMs} of its recording, as its words are struck now. Cuts that are
     * no word's (the silences cut with Clean) stay as they are.
     *
     * @param now what is cut out of it so far
     */
    @NonNull
    public static List<long[]> of(@NonNull Transcript t, long inMs, long outMs, @NonNull List<long[]> now) {
        List<long[]> struck = new ArrayList<>(), all = new ArrayList<>();
        for (TranscriptWord w : t.words) {
            long[] s = span(w, inMs, outMs);
            if (s == null) continue;
            all.add(s);
            if (w.struck) struck.add(s);
        }
        return CutSpanMerge.rebuild(now, joined(struck), all);
    }

    /** What a word takes out when it is struck; null when it is not in the part that plays: a clip keeps the words of its whole recording. */
    @Nullable
    static long[] span(@NonNull TranscriptWord w, long inMs, long outMs) {
        if (w.startMs < inMs || w.endMs > outMs) return null;
        // A little wider than the word: its onset is timed a touch late, and the start of it would leak through.
        return new long[]{Math.max(inMs, w.startMs - 70), Math.min(outMs, w.endMs + 50)};
    }

    /** In order; what is less than 80 ms apart is one cut. */
    @NonNull
    static List<long[]> joined(@NonNull List<long[]> of) {
        List<long[]> struck = new ArrayList<>(of), joined = new ArrayList<>();
        struck.sort((a, b) -> Long.compare(a[0], b[0]));
        for (long[] s : struck) {
            long[] last = joined.isEmpty() ? null : joined.get(joined.size() - 1);
            if (last != null && s[0] <= last[1] + 80) last[1] = Math.max(last[1], s[1]);
            else joined.add(s.clone());
        }
        return joined;
    }
}
