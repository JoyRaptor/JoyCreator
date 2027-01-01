package com.fadcam.ui.faditor.transcript;

import androidx.annotation.NonNull;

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
            if (w.startMs < inMs || w.endMs > outMs) continue;   // a clip keeps the words of its whole recording
            // A little wider than the word: its onset is timed a touch late, and the start of it would leak through.
            long[] s = {Math.max(inMs, w.startMs - 70), Math.min(outMs, w.endMs + 50)};
            all.add(s);
            if (w.struck) struck.add(s);
        }
        struck.sort((a, b) -> Long.compare(a[0], b[0]));
        List<long[]> joined = new ArrayList<>();
        for (long[] s : struck) {
            long[] last = joined.isEmpty() ? null : joined.get(joined.size() - 1);
            if (last != null && s[0] <= last[1] + 80) last[1] = Math.max(last[1], s[1]);
            else joined.add(s.clone());
        }
        return CutSpanMerge.rebuild(now, joined, all);
    }
}
