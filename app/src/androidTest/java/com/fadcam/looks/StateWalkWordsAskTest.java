package com.fadcam.looks;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * STATE walk (STU-wordsask): a project of an older version in which the word page and the film disagree. Opening the words asks about
 * it in one line, shows which words it means, and a tap settles it for good, in one Undo. Film A has the words, a silence cut at
 * 3200-3500 and, by the case, words cut and not struck or struck and heard; film B's words are in order.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkWordsAskTest {
    private static final String SILENCE = "3200-3500";

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    private interface Walk { void go() throws Exception; }

    /** @param cut   the first so many words of film A are cut out and not struck
     *  @param heard the next so many are struck and heard */
    private void walk(String name, int words, int cut, int heard, Walk w) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(name)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject films = StateWalkFilmHand.project("films"), p = new FaditorProject("TEST " + name);
            Clip a = films.getTimeline().getClip(0), b = films.getTimeline().getClip(1);
            p.getTimeline().addClip(a);
            p.getTimeline().addClip(b);
            Transcript t = new Transcript();
            long step = 2700 / words;
            for (int i = 0; i < words; i++) t.words.add(new TranscriptWord("word" + i, 300 + i * step, 300 + i * step + step / 3));
            List<long[]> cuts = new ArrayList<>();
            for (int i = 0; i < cut; i++) cuts.add(new long[]{t.words.get(i).startMs - 70, t.words.get(i).endMs + 50});
            for (int i = cut; i < cut + heard; i++) t.words.get(i).struck = true;
            cuts.add(new long[]{3200, 3500});
            a.addTranscript(new NamedTranscript("words", "vosk", t));
            a.setRemovedSpans(cuts);
            Transcript other = new Transcript();
            other.words.add(new TranscriptWord("fine", 500, 700));
            b.addTranscript(new NamedTranscript("words", "vosk", other));
            h.open(p);
            Look.sleep(1000);
            w.go();
            h.end();
        }
    }

    private Clip film() { return f.timeline().getClip(0); }
    private Transcript said() { return film().getActiveNamedTranscript().transcript; }

    /** The words struck, and what is cut. */
    private String state() {
        StringBuilder s = new StringBuilder("struck");
        for (int i = 0; i < said().words.size(); i++) if (said().words.get(i).struck) s.append(' ').append(i);
        s.append("; cut");
        for (long[] c : film().getRemovedSpans()) s.append(' ').append(c[0]).append('-').append(c[1]);
        return s.toString();
    }

    private void is(String when, String want) {
        String now = state();
        h.look.info(when + ": " + now);
        if (!now.equals(want)) throw new AssertionError(when + ": " + now + ", not " + want);
    }

    private void openWords(int clip) {
        f.tapClip(clip, 700);
        if (((View) Look.get(h.a, "transcriptPanel")).getVisibility() != View.VISIBLE) h.press(h.a.findViewById(R.id.tool_transcript));
        Look.sleep(1000);
        if (Look.get(h.a, "currentTranscript") != f.timeline().getClip(clip).getActiveNamedTranscript().transcript) throw new AssertionError("NOTHING PROVEN: the words of clip " + clip + " did not open");
    }

    /** All the line says, its buttons too; empty while none is up. */
    private static List<TextView> line() {
        List<TextView> out = new ArrayList<>();
        Look.main(() -> { if (JoyBanner.showing() != null) texts(JoyBanner.showing(), out); });
        return out;
    }

    private static void texts(View v, List<TextView> out) {
        if (v instanceof TextView && v.getVisibility() == View.VISIBLE && ((TextView) v).length() > 0) out.add((TextView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), out);
    }

    private static String told(List<TextView> of) {
        StringBuilder s = new StringBuilder();
        for (TextView t : of) s.append(s.length() == 0 ? "" : " | ").append(t.getText());
        return s.toString();
    }

    private void asks(String name, String words, int marked) throws Exception {
        List<TextView> up = line();
        for (int i = 0; i < 16 && up.isEmpty(); i++) { Look.sleep(250); up = line(); }
        h.look.shot(name);
        if (!told(up).equals(words)) throw new AssertionError("the line says \"" + told(up) + "\", not \"" + words + "\"");
        if (marks() != marked) throw new AssertionError(marks() + " words are marked on the page, not " + marked);
    }

    private void asksNothing(String when) {
        for (int i = 0; i < 12; i++) {
            List<TextView> up = line();
            if (!up.isEmpty()) throw new AssertionError(when + " it asks: " + told(up));
            Look.sleep(250);
        }
    }

    private int marks() { return ((Collection<?>) Look.get(Look.get(h.a, "transcriptView"), "asked")).size(); }

    private void answer(String button) {
        for (TextView t : line()) {
            if (!button.contentEquals(t.getText())) continue;
            h.look.tap(t);
            Look.sleep(1500);
            if (marks() != 0) throw new AssertionError("answered, and " + marks() + " words are still marked");
            return;
        }
        throw new AssertionError("no button " + button);
    }

    /** One step; Undo and Redo of it; saved and opened again it is settled and not asked about. */
    private void settled(int from, String before, String after) {
        is("answered", after);
        if (h.steps() != from + 1) throw new AssertionError((h.steps() - from) + " steps, not one");
        h.undoTo(from);
        is("undone", before);
        h.redoTo(from + 1);
        is("done again", after);
        h.leaveAndReopen();
        is("opened again", after);
        openWords(0);
        asksNothing("settled, saved and opened again,");
    }

    private static final String TWO_CUT = "2 words here are cut out of the film, but not struck out. | Put back | Keep the cut";

    @Test public void putBack() throws Exception {
        walk("walk-wordsask-back", 5, 2, 0, () -> {
            int from = h.steps();
            String was = state();
            openWords(0);
            asks("asks", TWO_CUT, 2);
            answer("Put back");
            settled(from, was, "struck; cut " + SILENCE);
        });
    }

    @Test public void keepTheCut() throws Exception {
        walk("walk-wordsask-keep", 5, 2, 0, () -> {
            int from = h.steps();
            String was = state();
            openWords(0);
            asks("asks", TWO_CUT, 2);
            answer("Keep the cut");
            settled(from, was, was.replace("struck;", "struck 0 1;"));
        });
    }

    /** Left alone it changes nothing, takes its mark along, is not asked again in this opening, and is in the next. */
    @Test public void leftAlone() throws Exception {
        walk("walk-wordsask-left", 5, 1, 1, () -> {
            int from = h.steps();
            String was = state(), one = "1 word here is cut out of the film, but not struck out. | Put back | Keep the cut";
            openWords(0);
            asks("asks", one, 1);
            for (int i = 0; i < 120 && !line().isEmpty(); i++) Look.sleep(250);
            Look.sleep(800);
            h.look.shot("gone");
            if (!line().isEmpty()) throw new AssertionError("after 30 s it says: " + told(line()));
            if (marks() != 0) throw new AssertionError("the line has gone and " + marks() + " words are marked");
            openWords(1);
            asksNothing("film B's words are in order, and");
            openWords(0);
            asksNothing("a second time in one opening");
            is("left alone", was);
            if (h.steps() != from) throw new AssertionError("left alone it made a step");
            h.leaveAndReopen();
            openWords(0);
            asks("asks-again", one, 1);
            Look.back();
            Look.sleep(2000);
            if (!line().isEmpty() && marks() == 0) throw new AssertionError("the line stands and its words are not marked");
        });
    }

    @Test public void struckAndHeard() throws Exception {
        walk("walk-wordsask-heard", 5, 0, 1, () -> {
            int from = h.steps();
            String was = state();
            openWords(0);
            asks("asks", "1 struck word here is still heard. | Cut it | Bring it back", 1);
            answer("Cut it");
            TranscriptWord w = said().words.get(0);
            settled(from, was, "struck 0; cut " + (w.startMs - 70) + "-" + (w.endMs + 50) + " " + SILENCE);
        });
    }

    @Test public void struckAndHeardBroughtBack() throws Exception {
        walk("walk-wordsask-heard-back", 5, 0, 2, () -> {
            int from = h.steps();
            String was = state();
            openWords(0);
            asks("asks", "2 struck words here are still heard. | Cut them | Bring them back", 2);
            answer("Bring them back");
            settled(from, was, "struck; cut " + SILENCE);
        });
    }

    /** As after transcribing anew: one line for all of them, and one Undo. */
    @Test public void veryMany() throws Exception {
        walk("walk-wordsask-many", 90, 90, 0, () -> {
            int from = h.steps();
            openWords(0);
            asks("asks", "90 words here are cut out of the film, but not struck out. | Put back | Keep the cut", 90);
            answer("Put back");
            settled(from, state0(), "struck; cut " + SILENCE);
        });
    }

    /** What film A of {@link #veryMany} was made with. */
    private String state0() {
        StringBuilder s = new StringBuilder("struck; cut");
        for (TranscriptWord w : said().words) s.append(' ').append(w.startMs - 70).append('-').append(w.endMs + 50);
        return s.append(' ').append(SILENCE).toString();
    }
}
