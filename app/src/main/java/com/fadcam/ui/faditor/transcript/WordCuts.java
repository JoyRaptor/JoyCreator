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
     * no word's (the silences cut with Clean) stay as they are. A word that is still heard loses nothing to one cut beside it
     * (STU-wordneighbour); a cut made before that was so keeps the edges it has.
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
            if (w.struck) struck.add(beside(t, w, s, inMs, outMs, now));
        }
        struck.sort((a, b) -> Long.compare(a[0], b[0]));
        List<long[]> joined = new ArrayList<>();
        for (long[] s : struck) {
            long[] last = joined.isEmpty() ? null : joined.get(joined.size() - 1);
            if (last != null && s[0] <= last[1] + 80 && !heardBetween(t, last[1], s[0], inMs, outMs)) last[1] = Math.max(last[1], s[1]);
            else joined.add(s.clone());
        }
        return CutSpanMerge.rebuild(now, joined, all);
    }

    /** What a struck word takes, {@code wide} where no heard word is near: at most half way to the one before it and the one after it. */
    private static long[] beside(Transcript t, TranscriptWord w, long[] wide, long inMs, long outMs, List<long[]> now) {
        long from = wide[0], to = wide[1];
        for (TranscriptWord k : t.words) {
            if (!heard(k, inMs, outMs)) continue;
            if (k.startMs < w.startMs) from = Math.max(from, w.startMs - Math.max(0, w.startMs - k.endMs) / 2);
            if (k.endMs > w.endMs) to = Math.min(to, w.endMs + Math.max(0, k.startMs - w.endMs) / 2);
        }
        for (long[] c : now) {
            if (c[0] > w.startMs || c[1] < w.endMs) continue;
            if (c[0] == wide[0]) from = wide[0];
            if (c[1] == wide[1]) to = wide[1];
        }
        return new long[]{from, to};
    }

    private static boolean heardBetween(Transcript t, long from, long to, long inMs, long outMs) {
        for (TranscriptWord k : t.words) if (k.startMs < to && k.endMs > from && heard(k, inMs, outMs)) return true;
        return false;
    }

    /** The clip plays some of it: it is not struck, or it is struck and runs over the clip's edge, where it is not cut. */
    private static boolean heard(TranscriptWord k, long inMs, long outMs) {
        return k.endMs > inMs && k.startMs < outMs && (!k.struck || k.startMs < inMs || k.endMs > outMs);
    }
}
