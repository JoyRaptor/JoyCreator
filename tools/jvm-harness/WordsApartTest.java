import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.transcript.WordCuts;
import com.fadcam.ui.faditor.transcript.WordsApart;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** STU-wordsask: which words the page and the film disagree about, and what each answer does to the cuts. */
public final class WordsApartTest {
    static int passed, failed;

    static void is(String what, Object got, Object want) {
        if (got.equals(want)) passed++;
        else { failed++; if (failed < 20) System.out.println("FAIL " + what + ": " + got + ", not " + want); }
    }

    static String s(List<long[]> cuts) { StringBuilder b = new StringBuilder(); for (long[] c : cuts) b.append(c[0]).append('-').append(c[1]).append(' '); return b.toString().trim(); }

    static Transcript words(long... at) {
        Transcript t = new Transcript();
        for (long ms : at) t.words.add(new TranscriptWord("w", ms, ms + 200));
        return t;
    }

    static List<long[]> cuts(long... ends) {
        List<long[]> out = new ArrayList<>();
        for (int i = 0; i < ends.length; i += 2) out.add(new long[]{ends[i], ends[i + 1]});
        return out;
    }

    static List<Integer> lost(Transcript t, List<long[]> c) { return WordsApart.cutNotStruck(t, 0, 10000, c); }
    static List<Integer> heard(Transcript t, List<long[]> c) { return WordsApart.struckNotCut(t, 0, 10000, c); }

    public static void main(String[] a) {
        Transcript t = words(1000, 2000, 3000);
        is("nothing cut", lost(t, cuts()), Collections.emptyList());
        is("one cut", lost(t, cuts(1930, 2250)), Arrays.asList(1));
        is("a silence that touches a word", lost(t, cuts(1180, 2050)), Collections.emptyList());
        is("a silence over a word", lost(t, cuts(1300, 2900)), Arrays.asList(1));
        is("over the trim's edge", WordsApart.cutNotStruck(t, 1100, 3100, cuts(900, 1300, 2950, 3300)), Collections.emptyList());
        is("struck and heard over the edge", WordsApart.struckNotCut(t, 1100, 3100, cuts()), Collections.emptyList());

        is("put back leaves nothing", s(WordsApart.putBack(t, 0, 10000, cuts(1930, 2250), Arrays.asList(1))), "");
        is("a silence stays", s(WordsApart.putBack(t, 0, 10000, cuts(1930, 2250, 5000, 6000), Arrays.asList(1))), "5000-6000");
        is("a silence over the word stays on both sides", s(WordsApart.putBack(t, 0, 10000, cuts(1300, 2900), Arrays.asList(1))), "1300-1930 2250-2900");
        t.words.get(0).struck = true;
        is("a struck word stays out", s(WordsApart.putBack(t, 0, 10000, cuts(930, 1250, 1930, 2250), Arrays.asList(1))), "930-1250");
        is("struck and heard", heard(t, cuts(1930, 2250)), Arrays.asList(0));
        is("cut them", s(WordsApart.with(t, 0, 10000, cuts(5000, 6000), Arrays.asList(0))), "930-1250 5000-6000");

        // Words cut in one, close together: back without a scrap between them, and the struck one among them still out.
        Transcript near = words(1000, 1300, 1600);
        List<long[]> one = cuts(930, 1850);
        is("three in one", lost(near, one), Arrays.asList(0, 1, 2));
        is("three back", s(WordsApart.putBack(near, 0, 10000, one, Arrays.asList(0, 1, 2))), "");
        near.words.get(1).struck = true;
        is("two back, one out", s(WordsApart.putBack(near, 0, 10000, one, Arrays.asList(0, 2))), "1230-1550");

        // Whatever the words and cuts: each answer settles it, and touches nothing else.
        Random r = new Random(7);
        for (int n = 0; n < 4000; n++) {
            Transcript x = new Transcript();
            long ms = 0;
            for (int i = 0; i < 12; i++) { ms += 130 + r.nextInt(500); long len = 80 + r.nextInt(400); x.words.add(new TranscriptWord("w", ms, ms + len)); ms += len; }
            for (TranscriptWord w : x.words) w.struck = r.nextInt(3) == 0;
            List<long[]> c = WordCuts.of(x, 0, 10000, r.nextBoolean() ? cuts(9000, 9600) : cuts());
            is("a strike by hand leaves nothing to ask", heard(x, c), Collections.emptyList());
            for (TranscriptWord w : x.words) if (r.nextInt(4) == 0) w.struck = !w.struck;
            List<Integer> lost = lost(x, c), still = heard(x, c);
            List<long[]> back = WordsApart.putBack(x, 0, 10000, c, lost);
            List<Integer> near1 = lost(x, back);
            // Only a word as good as inside the padding of a struck neighbour may stay under, as with a strike by hand.
            for (int i : near1) is("put back, or under a struck neighbour", i > 0 && x.words.get(i - 1).struck || i < 11 && x.words.get(i + 1).struck, true);
            is("put back leaves the struck ones as they were", heard(x, back), still);
            is("cut them", heard(x, WordsApart.with(x, 0, 10000, c, still)), Collections.emptyList());
            for (int i : lost) x.words.get(i).struck = true;
            is("keep the cut", lost(x, c), Collections.emptyList());
            is("keep the cut, the rest", heard(x, c), still);
            for (int i : still) x.words.get(i).struck = false;
            is("bring them back", heard(x, c), Collections.emptyList());
            is("bring them back, the rest", lost(x, c), Collections.emptyList());
        }
        System.out.println("WordsApartTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
