import com.fadcam.ui.faditor.model.CutSpanMerge;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.transcript.WordCuts;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * STU-botstrike: what struck words take out was worked out in the editor, for the hand alone; it moved to WordCuts for Joybot too.
 * The editor's sums as they were ({@link #asItWas}, copied out of it) and WordCuts give the same cuts. A clip's speed has no part in
 * either: words and cuts are both told in the recording's own time.
 *
 * Run: bash tools/jvm-harness/run-wordcuts.sh
 */
public final class WordCutsTest {
    private static int pass, fail;

    /** FaditorEditorActivity.syncRemovedSpansFromTranscript before the move. */
    private static List<long[]> asItWas(Transcript currentTranscript, long inMs, long outMs, List<long[]> existing) {
        List<long[]> raw = new ArrayList<>();
        List<long[]> allWords = new ArrayList<>();
        for (TranscriptWord w : currentTranscript.words) {
            if (w.startMs < inMs || w.endMs > outMs) continue;
            long s = Math.max(inMs, w.startMs - 70);
            long e = Math.min(outMs, w.endMs + 50);
            allWords.add(new long[]{s, e});
            if (w.struck) raw.add(new long[]{s, e});
        }
        java.util.Collections.sort(raw, (a, b) -> Long.compare(a[0], b[0]));
        List<long[]> merged = new ArrayList<>();
        for (long[] s : raw) {
            if (!merged.isEmpty() && s[0] <= merged.get(merged.size() - 1)[1] + 80) {
                long[] last = merged.get(merged.size() - 1);
                last[1] = Math.max(last[1], s[1]);
            } else {
                merged.add(new long[]{s[0], s[1]});
            }
        }
        return CutSpanMerge.rebuild(existing, merged, allWords);
    }

    private static String told(List<long[]> l) {
        StringBuilder b = new StringBuilder();
        for (long[] s : l) b.append(s[0]).append('-').append(s[1]).append(' ');
        return b.toString().trim();
    }

    private static List<long[]> spans(long... of) {
        List<long[]> l = new ArrayList<>();
        for (int i = 0; i < of.length; i += 2) l.add(new long[]{of[i], of[i + 1]});
        return l;
    }

    /** Words as from, to, struck (1) or not (0). */
    private static Transcript words(long... of) {
        Transcript t = new Transcript();
        for (int i = 0; i < of.length; i += 3) t.words.add(new TranscriptWord("w", of[i], of[i + 1], of[i + 2] == 1));
        return t;
    }

    private static void check(String what, Transcript t, long in, long out, List<long[]> now, String want) {
        String was = told(asItWas(t, in, out, now)), before = told(now), is = told(WordCuts.of(t, in, out, now));
        boolean ok = was.equals(is) && (want == null || want.equals(is)) && told(now).equals(before);
        if (ok) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what + ": was " + was + " is " + is + " wanted " + want);
        }
    }

    public static void main(String[] a) {
        check("a word at the clip's beginning", words(0, 300, 1, 900, 1200, 0), 0, 5000, spans(), "0-350");
        check("a word at a trimmed beginning", words(1020, 1300, 1), 1000, 5000, spans(), "1000-1350");
        check("a word at the clip's end", words(4700, 4990, 1), 0, 5000, spans(), "4630-5000");
        check("a word over the edge is not this clip's", words(900, 1300, 1, 4800, 5100, 1), 1000, 5000, spans(), "");
        check("struck side by side: one cut", words(1000, 1300, 1, 1350, 1700, 1), 0, 5000, spans(), "930-1750");
        check("struck 200 ms apart: one cut", words(1000, 1300, 1, 1500, 1700, 1), 0, 5000, spans(), "930-1750");
        check("struck 201 ms apart: two", words(1000, 1300, 1, 1501, 1700, 1), 0, 5000, spans(), "930-1350 1431-1750");
        check("out of order", words(3000, 3300, 1, 1000, 1300, 1), 0, 5000, spans(), "930-1350 2930-3350");
        check("a silence stays", words(1000, 1300, 1), 0, 5000, spans(2000, 2600), "930-1350 2000-2600");
        check("a silence stays when a word comes back", words(1000, 1300, 0), 0, 5000, spans(930, 1350, 2000, 2600), "2000-2600");
        check("a silence over the edge of a word", words(1000, 1300, 1), 0, 5000, spans(1250, 2000), "930-2000");
        check("not struck: the silence stays", words(1000, 1300, 0), 0, 5000, spans(1250, 2000), "1250-2000");
        check("nothing struck, nothing cut", words(1000, 1300, 0), 0, 5000, spans(), "");
        check("no words at all: a silence stays", new Transcript(), 0, 5000, spans(100, 400), "100-400");
        // Transcribed again: the words lie elsewhere now, the cuts are of the old ones.
        check("transcribed again, a little beside", words(1040, 1330, 0), 0, 5000, spans(930, 1350), "");
        check("transcribed again and struck", words(1040, 1330, 1), 0, 5000, spans(930, 1350), "970-1380");

        Random r = new Random(7);
        for (int n = 0; n < 20000; n++) {
            long in = r.nextInt(4) == 0 ? 0 : r.nextInt(1500), out = in + 500 + r.nextInt(6000), at = r.nextInt(400);
            Transcript t = new Transcript();
            for (int i = r.nextInt(14); i > 0; i--) {
                long len = 20 + r.nextInt(600);
                t.words.add(new TranscriptWord("w", at, at + len, r.nextBoolean()));
                at += r.nextInt(8) == 0 ? len / 2 : len + r.nextInt(r.nextBoolean() ? 40 : 700);   // now and then two at once
            }
            List<long[]> now = new ArrayList<>();
            if (r.nextBoolean()) now = asItWas(t, in, out, now);   // struck before
            if (r.nextInt(3) == 0) for (TranscriptWord w : t.words) w.struck = r.nextBoolean();
            for (int i = r.nextInt(4); i > 0; i--) {
                long from = in + r.nextInt((int) (out - in));
                now.add(new long[]{from, Math.min(out, from + r.nextInt(900))});
            }
            if (r.nextInt(5) == 0) {
                Transcript again = new Transcript();
                for (TranscriptWord w : t.words) {
                    again.words.add(new TranscriptWord("w", w.startMs + r.nextInt(20), w.endMs + 120, r.nextBoolean()));
                }
                t = again;
            }
            check("case " + n, t, in, out, now, null);
        }
        System.out.println("WordCutsTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
