import com.fadcam.ui.faditor.transcript.CaptionFit;
import com.fadcam.ui.faditor.transcript.CaptionPhrases;
import com.fadcam.ui.faditor.transcript.CaptionStyle;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.List;
import java.util.Random;

/**
 * Captions on a three-hour talk (12-24): the word at a moment is found without reading all 27,000, the size that fits
 * them all is found by measuring each different word once, and both answers are the plain ones.
 */
public final class CaptionLongTalkTest {
    static int bad;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    static final class Count implements CaptionFit.Measurer {
        int asked;
        @Override public float widthOf(String t, float size) { asked++; return size * (0.4f * t.length() + (t.hashCode() & 7) * 0.02f); }
        @Override public float lineHeight(float size) { return size * 1.35f; }
    }

    static String word(Random r) {
        int k = (int) Math.min(4000, Math.abs(r.nextGaussian()) * 1000);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 2 + k % 9; i++) sb.append((char) ('a' + (k * 31 + i * 7 + k / 26) % 26));
        return sb.toString();
    }

    static Transcript talk(int n, long seed, boolean jumbled) {
        Random r = new Random(seed);
        Transcript t = new Transcript();
        long at = 0;
        for (int i = 0; i < n; i++) {
            t.words.add(new TranscriptWord(word(r), at, at + 300));
            at += 380 + (r.nextInt(12) == 0 ? 700 : 0);
            if (jumbled && r.nextInt(5) == 0) at = Math.max(0, at - r.nextInt(3000));   // words dragged out of order
        }
        return t;
    }

    /** The size every phrase fits at, asked phrase by phrase as it was before. */
    static float plain(Transcript t, CaptionStyle s, float size, float w, float h, CaptionFit.Measurer m) {
        CaptionPhrases g = CaptionPhrases.of(t, s.maxWords);
        float least = size;
        for (int i = 0; i < g.phrases.size(); i++) {
            List<String> words = g.layoutWords(i);
            least = Math.min(least, CaptionFit.fitSizeForWords(words, size, w, h, s.fitMinScale, s.fitMaxLines, m, s.pill));
        }
        return least;
    }

    public static void main(String[] a) {
        for (int seed = 0; seed < 40; seed++) {
            Transcript t = talk(seed == 0 ? 0 : 60 + seed, seed, seed % 2 == 1);
            CaptionPhrases g = CaptionPhrases.of(t, 6);
            int off = 0;
            for (long ms = -50; ms < 40_000; ms += 37) if (g.wordAt(ms) != t.indexAtOrBeforeTime(ms)) off++;
            if (off > 0) check("seed " + seed + ": the word at a moment is the plain one (" + off + " off)", false);
        }
        check("the word at a moment, in order or jumbled", bad == 0);

        CaptionStyle s = CaptionStyle.presets().get(0);
        s.fitMode = CaptionStyle.FitMode.UNIFORM;
        s.fitMaxLines = 2;
        for (float w : new float[]{300, 420, 640, 5000}) {
            Transcript t = talk(27_000, 7, false);
            Count fast = new Count(), slow = new Count();
            float got = CaptionFit.uniformSizeForTranscript(t, s, 40f, w, 330f, fast);
            float want = plain(t, s, 40f, w, 330f, slow);
            check("27,000 words in a box of " + (int) w + ": size " + got + ", phrase by phrase " + want, Math.abs(got - want) <= 0.5f);
            check("  measured " + fast.asked + " times (phrase by phrase " + slow.asked + ")", fast.asked < 40_000);
        }

        CaptionStyle c = s.copyAs(s.id, "another name");
        check("a style and its copy draw alike", s.drawsAs(c));
        c.outline = !c.outline;
        check("... and not when its outline changes", !s.drawsAs(c));
        if (bad > 0) { System.out.println(bad + " FAILED"); System.exit(1); }
        System.out.println("ALL OK");
    }
}
