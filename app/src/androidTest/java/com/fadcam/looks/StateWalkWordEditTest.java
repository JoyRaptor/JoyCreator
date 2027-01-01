package com.fadcam.looks;

import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * STATE walk (STU-wordedit): a struck word is out of the film. In the word's own drawer it can be slid, put in the middle of its gap, or
 * emptied; its cut goes along, and one Undo brings word and cut back together. A silence cut with Clean (3100-3300) is no word's and
 * stays, and a word that is not struck makes no cut. Film A, 4 s, an "um" in each half second.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkWordEditTest {
    private static final long[] SILENCE = {3100, 3300};

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    private interface Walk { void go() throws Exception; }

    private void walk(String name, List<Integer> struck, int open, Walk w) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(name)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject films = StateWalkFilmHand.project("films"), p = new FaditorProject("TEST " + name);
            Clip a = films.getTimeline().getClip(0);
            p.getTimeline().addClip(a);
            p.getTimeline().addClip(films.getTimeline().getClip(1));
            Transcript t = new Transcript();
            for (int ms : new int[]{300, 800, 1300, 1800, 2300}) t.words.add(new TranscriptWord("um", ms + 70, ms + 150));
            t.words.add(new TranscriptWord("word", 2700, 2900));
            a.addTranscript(new NamedTranscript("words", "vosk", t));
            List<long[]> cut = new ArrayList<>();
            cut.add(SILENCE.clone());
            a.setRemovedSpans(cut);
            h.open(p);
            Look.sleep(1000);
            f.tapClip(0, 200);
            h.press(h.a.findViewById(R.id.tool_transcript));
            Look.sleep(1500);
            if (Look.get(h.a, "currentTranscript") != words()) throw new AssertionError("NOTHING PROVEN: the words did not open");
            if (!struck.isEmpty()) Look.call(h.a, "strikeWords", words(), struck);
            Look.sleep(1000);
            whole("struck", struck.size());
            Look.call(h.a, "showWordScrubDrawer", open);
            Look.sleep(1500);
            h.look.shot("0-drawer");
            w.go();
            h.end();
        }
    }

    private Transcript words() { return f.timeline().getClip(0).getActiveNamedTranscript().transcript; }

    /** What is cut out of film A is its struck words, each a little wider than the word, and the silence; nothing else. */
    private void whole(String when, int struck) {
        StringBuilder is = new StringBuilder(), want = new StringBuilder();
        int[] n = {0};
        Look.main(() -> {
            List<long[]> due = new ArrayList<>();
            due.add(SILENCE.clone());
            for (TranscriptWord w : words().words) if (w.struck) { n[0]++; due.add(new long[]{w.startMs - 70, w.endMs + 50}); }
            due.sort((a, b) -> Long.compare(a[0], b[0]));
            for (long[] s : due) want.append(s[0]).append('-').append(s[1]).append(' ');
            for (long[] s : f.timeline().getClip(0).getRemovedSpans()) is.append(s[0]).append('-').append(s[1]).append(' ');
        });
        h.look.info(when + ": " + n[0] + " struck, cut " + is + ", due " + want);
        if (n[0] != struck) throw new AssertionError(when + ": " + n[0] + " words are struck, not " + struck);
        if (!is.toString().contentEquals(want)) throw new AssertionError(when + ": cut is " + is + ", and the words say " + want);
    }

    private long start(int word) { return words().words.get(word).startMs; }

    /** Later by this many presses of the drawer's arrow, each one step. */
    private void later(int word, int presses) {
        long was = start(word);
        for (int i = 0; i < presses; i++) { h.press(h.a.findViewById(R.id.word_scrub_next)); Look.sleep(500); }
        if (start(word) - was < presses * 25L) throw new AssertionError("NOTHING PROVEN: the word went " + (start(word) - was) + " ms");
    }

    private void empty() {
        EditText t = (EditText) Look.get(h.a, "wordScrubWordText");
        Look.main(() -> t.setText(""));
        Look.call(h.a, "commitWordTextEdit");
        Look.sleep(1000);
    }

    @Test public void slid() throws Exception {
        walk("walk-word-slid", Arrays.asList(1), 1, () -> {
            int before = h.steps();
            h.look.step("1-slid", () -> { later(1, 5); whole("slid", 1); });
            int after = h.steps();
            h.look.step("2-one-undo-each", () -> { h.undoTo(after - 1); whole("one back", 1); h.undoTo(before); whole("all back", 1); });
            h.look.step("3-redo", () -> { h.redoTo(after); whole("slid again", 1); });
            Look.sleep(4000);
            h.press(h.a.findViewById(R.id.word_scrub_close));   // the word's drawer lies over the button that leaves
            Look.sleep(2000);
            h.leaveAndReopen();
            h.look.step("4-opened-again", () -> whole("opened again", 1));
        });
    }

    @Test public void centred() throws Exception {
        walk("walk-word-centred", Arrays.asList(1), 1, () -> {
            later(1, 4);
            int before = h.steps();
            h.look.step("1-in-the-middle", () -> {
                h.press(h.a.findViewById(R.id.word_scrub_center));
                Look.sleep(1000);
                if (h.steps() != before + 1) throw new AssertionError("NOTHING PROVEN: " + (h.steps() - before) + " steps");
                whole("centred", 1);
            });
            h.look.step("2-undo", () -> { h.undoTo(before); whole("undone", 1); });
        });
    }

    @Test public void emptied() throws Exception {
        walk("walk-word-emptied", Arrays.asList(1, 3), 1, () -> {
            int before = h.steps(), had = words().words.size();
            h.look.step("1-emptied", () -> {
                empty();
                if (words().words.size() != had - 1) throw new AssertionError("NOTHING PROVEN: " + words().words.size() + " words of " + had);
                whole("emptied", 1);
            });
            h.look.step("2-undo", () -> { h.undoTo(before); whole("undone", 2); });
            h.look.step("3-redo", () -> { h.redoTo(before + 1); whole("emptied again", 1); });
        });
    }

    /** The page keeps what was struck before for its own Undo; a word gone from the list must not put that on the wrong word. */
    @Test public void struckAfterOneWasEmptied() throws Exception {
        walk("walk-word-then-struck", Arrays.asList(3), 1, () -> {
            empty();
            whole("one that was not struck is emptied", 1);
            int before = h.steps();
            h.look.step("1-struck-on-the-page", () -> {
                Look.main(() -> words().words.get(0).struck = true);
                Look.call(Look.get(Look.get(h.a, "transcriptView"), "listener"), "onStrikesChanged");
                Look.sleep(1000);
                whole("struck on the page", 2);
            });
            h.look.step("2-undo", () -> {
                h.undoTo(before);
                whole("undone", 1);
                if (!words().words.get(2).struck) throw new AssertionError("another word is struck now");
            });
        });
    }

    @Test public void notStruck() throws Exception {
        walk("walk-word-not-struck", Arrays.asList(3), 1, () -> h.look.step("1-slid", () -> { later(1, 5); whole("a word that is not struck was slid", 1); }));
    }
}