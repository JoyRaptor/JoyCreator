import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.transcript.WordCuts;
import com.fadcam.ui.faditor.transcript.WordCutsFollow;
import com.fadcam.ui.faditor.undo.EditAction;
import com.fadcam.ui.faditor.undo.EditActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * STU-wordedit: a struck word is out of the film; slid or emptied, it takes its cut along, and one Undo brings word and cut back.
 * Only what the changed words cut is touched. The words "um" are 80 ms long; each is cut from 70 ms before to 50 ms after.
 *
 * Run: bash tools/jvm-harness/run-wordedit.sh
 */
public final class WordEditTest {
    private static int pass, fail;

    private static void check(String what, boolean ok, String detail) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL " + what + ": " + detail); }
    }

    /** Words by their start, struck when negative. */
    private static Transcript words(long... at) {
        Transcript t = new Transcript();
        for (long a : at) t.words.add(new TranscriptWord("um", Math.abs(a), Math.abs(a) + 80, a < 0));
        return t;
    }

    private static Timeline film(Transcript t, long in, long out, long... silence) {
        Timeline tl = new Timeline();
        tl.addClip(clip(t, in, out, silence));
        return tl;
    }

    private static Clip clip(Transcript t, long in, long out, long... silence) {
        Clip c = new Clip(null, 20_000);
        c.setInPointMs(in);
        c.setOutPointMs(out);
        c.addTranscript(new NamedTranscript("t", "words", "vosk", t));
        List<long[]> s = new ArrayList<>();
        for (int i = 0; i < silence.length; i += 2) s.add(new long[]{silence[i], silence[i + 1]});
        c.setRemovedSpans(WordCuts.of(t, in, out, s));
        return c;
    }

    private static String cuts(List<long[]> l) {
        StringBuilder b = new StringBuilder();
        for (long[] s : l) b.append(s[0]).append('-').append(s[1]).append(' ');
        return b.toString().trim();
    }

    private static String cuts(Timeline tl) { return cuts(tl.getClip(0).getRemovedSpans()); }

    private static String said(Transcript t) {
        StringBuilder b = new StringBuilder();
        for (TranscriptWord w : t.words) b.append(w.struck ? "-" : "").append(w.startMs).append('+').append(w.endMs - w.startMs).append(' ');
        return b.toString();
    }

    /** As the drawer does it: the words are moved, then the step is made. */
    private static EditAction slide(Transcript t, Timeline tl, long... to) {
        long[] before = new long[t.words.size()], after = before.clone();
        for (int i = 0; i < before.length; i++) {
            TranscriptWord w = t.words.get(i);
            before[i] = w.startMs;
            after[i] = to[i];
            t.words.set(i, new TranscriptWord(w.text, to[i], to[i] + w.endMs - w.startMs, w.struck));
        }
        return WordCutsFollow.edited(new EditActions.WordTimingAction(t, before, after), t, WordCutsFollow.at(t, before), tl);
    }

    private static List<TranscriptWord> copy(List<TranscriptWord> of) {
        List<TranscriptWord> l = new ArrayList<>();
        for (TranscriptWord w : of) l.add(new TranscriptWord(w.text, w.startMs, w.endMs, w.struck));
        return l;
    }

    /** The words of {@code t} become these, as one step that holds them before and after. */
    private static EditAction change(Transcript t, Timeline tl, List<TranscriptWord> to) {
        List<TranscriptWord> was = copy(t.words), is = copy(to);
        EditAction did = new EditAction() {
            private void put(List<TranscriptWord> l) { t.words.clear(); t.words.addAll(copy(l)); }
            @Override public void execute() { put(is); }
            @Override public void undo() { put(was); }
            @Override public String getDescription() { return "words"; }
        };
        did.execute();
        return WordCutsFollow.edited(did, t, was, tl);
    }

    /** What is cut after the step, and after each of Undo, Redo, Undo. */
    private static void is(String what, Transcript t, Timeline tl, String cutBefore, String saidBefore, EditAction step, String want) {
        String saidAfter = said(t);
        check(what, cuts(tl).equals(want), cuts(tl) + ", due " + want);
        for (int i = 0; i < 2; i++) {
            step.undo();
            check(what + ", Undo", cuts(tl).equals(cutBefore) && said(t).equals(saidBefore), cuts(tl) + " | " + said(t));
            step.execute();
            check(what + ", Redo", cuts(tl).equals(want) && said(t).equals(saidAfter), cuts(tl) + " | " + said(t));
        }
    }

    private static void slid(String what, Transcript t, Timeline tl, String want, long... to) {
        String c = cuts(tl), s = said(t);
        is(what, t, tl, c, s, slide(t, tl, to), want);
    }

    public static void main(String[] x) {
        Transcript t = words(1000, -2000, 3000);
        slid("a struck word slid", t, film(t, 0, 9000), "2330-2530", 1000, 2400, 3000);

        t = words(1000, -2000, 3000);
        slid("past its neighbour", t, film(t, 0, 9000), "3930-4130", 1000, 4000, 3000);

        t = words(1000, -2000, 3000);
        slid("a word not struck makes no cut, and takes none", t, film(t, 0, 9000), "1930-2130", 1400, 2000, 3500);

        t = words(1000, 2000, 3000);
        Timeline none = film(t, 0, 9000);
        slid("no word struck", t, none, "", 1100, 2100, 3100);

        t = words(-1000, -1150, -1300, 3000);
        slid("the middle of a struck run", t, film(t, 0, 9000), "930-1130 1230-1430 1930-2130", 1000, 2000, 1300, 3000);

        t = words(-1000, -1150, -1300, 3000);
        slid("the middle of a run, past its neighbour", t, film(t, 0, 9000), "930-1130 1230-1630", 1000, 1500, 1300, 3000);

        t = words(-1000, -1150, -1300, 3000);
        slid("the whole run", t, film(t, 0, 9000), "1430-1930", 1500, 1650, 1800, 3000);

        t = words(1000, -2000, 3000);
        slid("a silence apart from it stays", t, film(t, 0, 9000, 5000, 5600), "2330-2530 5000-5600", 1000, 2400, 3000);

        t = words(1000, -2000, 3000);
        slid("a silence that ends where its cut begins stays", t, film(t, 0, 9000, 1500, 1930), "1500-1930 2330-2530", 1000, 2400, 3000);

        t = words(1000, -2000, 3000);
        slid("a silence that begins where its cut ends stays", t, film(t, 0, 9000, 2130, 2700), "1330-1530 2130-2700", 1000, 1400, 3000);

        t = words(1000, -2000, 3000);
        slid("slid to the clip's own beginning", t, film(t, 1000, 9000), "1000-1130", 1900, 1000, 3000);

        t = words(1000, -2000, 3000);
        slid("slid to where the blade cut the clip off", t, film(t, 0, 4000), "3850-4000", 1000, 3920, 3000);

        t = words(1000, -2000, 3000);
        slid("slid out of the clip", t, film(t, 0, 4000), "", 1000, 4500, 3000);

        t = words(1000, 2000, 3000);
        Timeline heard = film(t, 0, 9000);
        t.words.get(1).struck = true;
        slid("struck and still heard: no cut comes by sliding it", t, heard, "", 1000, 2400, 3000);

        t = words(-1000, 2000, -3000);
        heard = film(t, 0, 9000);
        t.words.get(1).struck = true;
        slid("nor by sliding another", t, heard, "930-1130 3330-3530", 1000, 2000, 3400);

        // Emptied, and one that becomes two.
        t = words(1000, -2000, -3000);
        Timeline tl = film(t, 0, 9000, 5000, 5600);
        String c = cuts(tl), s = said(t);
        List<TranscriptWord> to = copy(t.words);
        to.remove(1);
        is("emptied", t, tl, c, s, change(t, tl, to), "2930-3130 5000-5600");

        t = words(-1000, -1150, -1300);
        tl = film(t, 0, 9000);
        c = cuts(tl); s = said(t);
        to = copy(t.words);
        to.remove(1);
        is("emptied in the middle of a struck run", t, tl, c, s, change(t, tl, to), "930-1130 1230-1430");

        t = words(1000, -2000, 3000);
        tl = film(t, 0, 9000);
        c = cuts(tl); s = said(t);
        to = copy(t.words);
        to.remove(1);
        to.add(1, new TranscriptWord("u", 2000, 2040, true));
        to.add(2, new TranscriptWord("m", 2040, 2080, true));
        is("one that becomes two is cut as it was", t, tl, c, s, change(t, tl, to), "1930-2130");

        t = words(1000, -2000, 3000);
        tl = film(t, 0, 9000);
        c = cuts(tl); s = said(t);
        to = copy(t.words);
        to.remove(0);
        is("one not struck emptied", t, tl, c, s, change(t, tl, to), "1930-2130");

        // The halves of a split recording say the same words, each its own part of them; and a sound.
        t = words(1000, -3000, 5000);
        tl = film(t, 0, 4000);
        tl.addClip(clip(t, 4000, 9000));
        AudioClip a = new AudioClip(null, 20_000);
        a.setInPointMs(0);
        a.setOutPointMs(9000);
        a.addTranscript(new NamedTranscript("t", "words", "vosk", t));
        a.setRemovedSpans(WordCuts.of(t, 0, 9000, new ArrayList<>()));
        tl.addAudioClip(a);
        EditAction step = slide(t, tl, 1000, 6000, 5000);
        String halves = cuts(tl) + " / " + cuts(tl.getClip(1).getRemovedSpans()) + " / " + cuts(a.getRemovedSpans());
        check("from one half into the other, and the sound", halves.equals(" / 5930-6130 / 5930-6130"), halves);
        step.undo();
        halves = cuts(tl) + " / " + cuts(tl.getClip(1).getRemovedSpans()) + " / " + cuts(a.getRemovedSpans());
        check("and Undo", halves.equals("2930-3130 /  / 2930-3130"), halves);

        // Many steps, back and forth: with every struck word cut, the cuts are always what the words say, and Undo is exact.
        Random r = new Random(7);
        for (int k = 0; k < 400; k++) {
            long[] at = new long[2 + r.nextInt(8)];
            for (int i = 0; i < at.length; i++) at[i] = (400 + 700L * i + r.nextInt(300)) * (r.nextBoolean() ? -1 : 1);
            t = words(at);
            tl = film(t, 0, 12_000);
            List<String> was = new ArrayList<>();
            List<EditAction> steps = new ArrayList<>();
            for (int n = 0; n < 6; n++) {
                was.add(cuts(tl) + "|" + said(t));
                if (r.nextInt(4) == 0 && t.words.size() > 1) {
                    to = copy(t.words);
                    to.remove(r.nextInt(to.size()));
                    steps.add(change(t, tl, to));
                } else {
                    long[] go = new long[t.words.size()];
                    for (int i = 0; i < go.length; i++) go[i] = t.words.get(i).startMs;
                    go[r.nextInt(go.length)] = 400 + r.nextInt(9000);
                    steps.add(slide(t, tl, go));
                }
                String want = cuts(WordCuts.of(t, 0, 12_000, new ArrayList<>()));
                check("walk " + k + "." + n, cuts(tl).equals(want), cuts(tl) + ", due " + want + " | " + said(t));
            }
            String end = cuts(tl) + "|" + said(t);
            for (int n = 5; n >= 0; n--) { steps.get(n).undo(); check("walk " + k + " back to " + n, was.get(n).equals(cuts(tl) + "|" + said(t)), cuts(tl)); }
            for (EditAction e : steps) e.execute();
            check("walk " + k + " again", end.equals(cuts(tl) + "|" + said(t)), cuts(tl));
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}