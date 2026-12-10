import com.fadcam.ui.faditor.transcript.CaptionPhrases;
import com.fadcam.ui.faditor.transcript.CaptionRich;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** W1-P016 rich text inside captions: a per-word bold flag that every caption path reads the same way. */
public class CaptionRichTest {
    static int passed = 0, failed = 0;

    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }

    static Transcript of(String... texts) {
        Transcript t = new Transcript();
        long at = 0;
        for (String s : texts) {
            t.words.add(new TranscriptWord(s, at, at + 400));
            at += 400;
        }
        return t;
    }

    public static void main(String[] a) {
        Transcript k = of("John", "3:16", "for", "God");
        k.words.get(0).bold = true;
        k.words.get(1).bold = true;
        CaptionPhrases g = CaptionPhrases.of(k, 8);
        List<Boolean> b = CaptionRich.layoutBold(g, k, 0);
        check("karaoke: one flag per layout word", b.size() == g.layoutWords(0).size());
        check("karaoke: bold reference, plain body", b.equals(Arrays.asList(true, true, false, false)));
        check("any() sees a bold word", CaptionRich.any(k));

        // A slide entry can hold a whole phrase; layoutWords splits it into words, each keeps its entry's flag.
        Transcript s = of("John 3:16", "For God so loved");
        s.words.get(0).bold = true;
        CaptionPhrases sg = CaptionPhrases.ofSlides(s);
        int phrases = sg.phraseOf(s.words.size() - 1) + 1;
        List<Boolean> all = new ArrayList<>();
        List<String> words = new ArrayList<>();
        boolean lined = true;
        for (int p = 0; p < phrases; p++) {
            List<Boolean> pb = CaptionRich.layoutBold(sg, s, p);
            List<String> pw = sg.layoutWords(p);
            if (pb.size() != pw.size()) lined = false;
            all.addAll(pb);
            words.addAll(pw);
        }
        check("slides: flags line up with layoutWords", lined);
        check("slides: entries split into words", words.equals(Arrays.asList("John", "3:16", "For", "God", "so", "loved")));
        check("slides: each piece keeps its entry's bold", all.equals(Arrays.asList(true, true, false, false, false, false)));

        Transcript st = of("a", "b");
        st.words.get(0).bold = true;
        st.words.get(0).struck = true;
        check("a struck bold word does not count", !CaptionRich.any(st));
        check("plain transcript has no bold", !CaptionRich.any(of("plain")));

        Transcript sig = of("a", "b");
        int before = sig.contentSignature();
        sig.words.get(1).bold = true;
        check("bold changes the signature, so cached captions redraw", before != sig.contentSignature());

        Transcript c = sig.copy();
        check("copy keeps bold", !c.words.get(0).bold && c.words.get(1).bold);

        TranscriptWord six = new TranscriptWord("x", 0, 10, false, true, true);
        check("six-argument word keeps every flag", six.bold && six.forceLineBreakAfter && !six.struck);

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
