package com.fadcam.looks;

import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * STATE walk (STU-strikeundo): a word struck on the page is out of the film, and a word not struck is in it. So it stays through
 * Undo and Redo, whatever clip is chosen and whoever's words are open, after Studio was left and opened again (Undo lives on then), and
 * through every other edit and its Undo. Film A is 0-4000 and film B 4000-7000, each with its own words.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStrikeUndoTest {
    private static final List<Integer> UMS = Arrays.asList(0, 1, 2, 3, 4);

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    private interface Walk { void go() throws Exception; }

    private void walk(String name, Walk w) throws Exception { walk(name, false, w); }

    /** @param struck two words of film A were struck, and cut out, before the project was opened */
    private void walk(String name, boolean struck, Walk w) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(name)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject films = StateWalkFilmHand.project("films"), p = new FaditorProject("TEST " + name);
            Clip a = films.getTimeline().getClip(0), b = films.getTimeline().getClip(1);
            p.getTimeline().addClip(a);
            p.getTimeline().addClip(b);
            a.addTranscript(words(300, 800, 1300, 1800, 2300));
            b.addTranscript(words(300, 800));
            if (struck) {
                List<long[]> cut = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    TranscriptWord um = a.getActiveNamedTranscript().transcript.words.get(i);
                    um.struck = true;
                    cut.add(new long[]{um.startMs - 70, um.endMs + 50});
                }
                a.setRemovedSpans(cut);
            }
            h.open(p);
            Look.sleep(1000);
            agree("as made", struck ? 2 : 0);
            w.go();
            h.end();
        }
    }

    /** An "um" in each 200 ms from here (it is cut from 70 ms before it to 50 ms after it), and one word to keep. */
    private static NamedTranscript words(int... from) {
        Transcript t = new Transcript();
        for (int ms : from) t.words.add(new TranscriptWord("um", ms + 70, ms + 150));
        t.words.add(new TranscriptWord("word", 2700, 2900));
        return new NamedTranscript("words", "vosk", t);
    }

    /** On every clip: struck is cut and not struck is not; and so many are struck altogether. */
    private void agree(String when, int struck) {
        StringBuilder wrong = new StringBuilder();
        int[] n = {0};
        Look.main(() -> {
            Timeline tl = f.timeline();
            for (int i = 0; i < tl.getClipCount(); i++) {
                Clip c = tl.getClip(i);
                NamedTranscript t = c.getActiveNamedTranscript();
                if (t == null) continue;
                for (TranscriptWord w : t.transcript.words) {
                    long from = Math.max(w.startMs, c.getInPointMs()), to = Math.min(w.endMs, c.getOutPointMs());
                    if (from >= to) continue;              // a word a cut went through is in both halves, and is out of both
                    boolean cut = false;
                    for (long[] s : c.getRemovedSpans()) cut |= (from + to) / 2 >= s[0] && (from + to) / 2 < s[1];
                    if (w.struck && from == w.startMs) n[0]++;
                    if (cut != w.struck) wrong.append("clip ").append(i).append(", ").append(w.text).append(" at ").append(w.startMs).append(w.struck ? " is struck and in the film; " : " is not struck and out of the film; ");
                }
            }
        });
        h.look.info(when + ": " + n[0] + " struck; " + (wrong.length() == 0 ? "page and film agree" : wrong) + "; " + f.told());
        if (wrong.length() > 0) throw new AssertionError(when + ": " + wrong);
        if (n[0] != struck) throw new AssertionError(when + ": " + n[0] + " words are struck, not " + struck);
    }

    private Object open() { return Look.get(h.a, "currentTranscript"); }

    /** The words of this clip are open. */
    private void words(int clip) {
        f.tapClip(clip, 700);
        if (((View) Look.get(h.a, "transcriptPanel")).getVisibility() != View.VISIBLE) {
            h.press(h.a.findViewById(R.id.tool_transcript));
            Look.sleep(1500);
        }
        if (open() != f.timeline().getClip(clip).getActiveNamedTranscript().transcript) throw new AssertionError("NOTHING PROVEN: the words of clip " + clip + " did not open");
    }

    /** The ticked fillers, taken out in one. */
    private void strike(List<Integer> which) {
        Look.call(h.a, "strikeWords", open(), which);
        Look.sleep(1000);
    }

    /** A finger over words on the page: it strikes them and then says so. */
    private void onThePage(int... which) {
        Look.main(() -> { for (int i : which) ((Transcript) open()).words.get(i).struck = true; });
        Look.call(Look.get(Look.get(h.a, "transcriptView"), "listener"), "onStrikesChanged");
        Look.sleep(1000);
    }

    private void joybot(String name, Idea.Step step) {
        int before = h.steps();
        AIChatState.liveWriteRequest = name;
        DirectRunner.Result r = DirectRunner.run(Look.app(), h.project().getId(), Collections.singletonList(step), "Joybot: words", null, null);
        AIChatState.liveWriteRequest = "";
        if (r.error != null || !r.changed) throw new AssertionError("he could not: " + r.error + " / " + r.details);
        for (int i = 0; i < 20 && h.steps() == before; i++) Look.sleep(500);
        Look.sleep(1500);
    }

    /** Undo and Redo of one step, with the other clip chosen. */
    private void thereAndBack(String step, int from, int struck, int done) {
        h.look.step(step + "-undo", () -> { h.undoTo(from); agree("undone", struck); });
        h.look.step(step + "-redo", () -> { h.redoTo(from + 1); agree("done again", done); });
        h.look.step(step + "-undo-again", () -> { h.undoTo(from); agree("undone again", struck); });
    }

    @Test public void anotherClipChosen() throws Exception {
        walk("walk-strike-undo-chosen", () -> {
            int before = h.steps();
            words(0);
            strike(UMS);
            agree("struck", 5);
            f.tapClip(1, 1500);
            thereAndBack("1", before, 0, 5);
        });
    }

    @Test public void anotherClipsWordsOpen() throws Exception {
        walk("walk-strike-undo-words", () -> {
            int before = h.steps();
            words(0);
            strike(UMS);
            words(1);
            thereAndBack("1", before, 0, 5);
            h.look.step("2-both", () -> {
                h.redoTo(before + 1);
                words(1);
                strike(Arrays.asList(0, 1));
                agree("both struck", 7);
                words(0);
                h.undoTo(before + 1);
                agree("the second undone", 5);
                words(1);
                h.undoTo(before);
                agree("both undone", 0);
            });
        });
    }

    @Test public void struckOnThePageOfTheClipUnderThePlayhead() throws Exception {
        walk("walk-strike-playhead", () -> {
            words(0);
            h.playhead(5500);
            Look.sleep(1000);
            if (open() != f.timeline().getClip(1).getActiveNamedTranscript().transcript) throw new AssertionError("NOTHING PROVEN: the page did not follow the playhead");
            h.look.info("chosen: clip " + Look.get(h.a, "selectedClipIndex"));
            int before = h.steps();
            h.look.step("1-struck", () -> { onThePage(0, 1); agree("struck", 2); });
            thereAndBack("2", before, 0, 2);
        });
    }

    /** What is saved after an Undo is whole: opened again, page and film agree, and Redo and Undo from there too. */
    @Test public void leftAndOpenedAgain() throws Exception {
        walk("walk-strike-undo-opened", () -> {
            int before = h.steps();
            words(0);
            strike(UMS);
            f.tapClip(1, 1500);
            h.undoTo(before);
            h.leaveAndReopen();
            h.look.step("1-opened-after-undo", () -> agree("opened again", 0));
            h.look.step("2-redo-from-disk", () -> { h.redoTo(before + 1); agree("done again", 5); });
            h.look.step("3-undo-from-disk", () -> { h.undoTo(before); agree("undone", 0); });
            h.redoTo(before + 1);
            h.leaveAndReopen();
            h.look.step("4-opened-struck", () -> agree("opened again", 5));
            h.look.step("5-struck-on", () -> {
                words(1);
                strike(Arrays.asList(0, 1));
                agree("struck on", 7);
                words(0);
                h.undoTo(before + 1);
                agree("that undone", 5);
                h.undoTo(before);
                agree("and the one from disk", 0);
                h.redoTo(before + 2);
                agree("both again", 7);
            });
        });
    }

    /** A project whose words were struck before steps kept their cuts. */
    @Test public void struckInAnOlderVersion() throws Exception {
        walk("walk-strike-undo-older", true, () -> {
            int before = h.steps();
            words(0);
            strike(Arrays.asList(2, 3, 4));
            agree("struck on", 5);
            f.tapClip(1, 1500);
            thereAndBack("1", before, 2, 5);
        });
    }

    @Test public void joybotCutsTheFillers() throws Exception {
        walk("walk-strike-undo-joybot", () -> {
            int before = h.steps();
            words(0);
            joybot("walk-strike-undo-joybot", Idea.Step.of("cut_all_fillers", "clipId", f.timeline().getClip(0).getId()));
            h.look.step("1-cut", () -> agree("cut by Joybot", 5));
            f.tapClip(1, 1500);
            thereAndBack("2", before, 0, 5);
        });
    }

    /** STU-botstrike: words Joybot strikes are out of the film as the hand's are. */
    @Test public void joybotStrikesWords() throws Exception {
        walk("walk-strike-by-joybot", () -> {
            int before = h.steps();
            words(0);
            String film = f.timeline().getClip(0).getId();
            joybot("walk-strike-by-joybot", Idea.Step.of("strike_words", "on", film, "words", "um", "each", true));
            h.look.step("1-struck", () -> agree("struck by Joybot", 5));
            f.tapClip(1, 1500);
            thereAndBack("2", before, 0, 5);
            h.redoTo(before + 1);
            joybot("walk-strike-by-joybot-back", Idea.Step.of("strike_words", "on", film, "words", "um", "which", 2, "restore", true));
            h.look.step("3-one-back", () -> agree("one brought back", 4));
        });
    }

    /** Nothing is worked out again after an Undo: so each other edit must bring words and cuts back by itself. */
    @Test public void everyOtherEdit() throws Exception {
        walk("walk-strike-other-edits", () -> {
            words(0);
            strike(UMS);
            agree("struck", 5);
            Look.back();
            Look.sleep(1000);
            int at = h.steps();
            other("split", at, () -> f.split(1100, 0), 5);
            other("split-in-a-struck-word", at, () -> f.split(1410, 0), 5);
            other("end-trimmed", at, () -> f.pullEnd(0, true, -1500), -1);
            other("start-trimmed", at, () -> f.pullEnd(0, false, 1000), -1);
            other("deleted", at, () -> { f.tapClip(0, 1200); h.tool("Delete"); }, 0);
            other("the-other-deleted", at, () -> { f.tapClip(1, 1200); h.tool("Delete"); }, 5);
            other("twice-as-fast", at, () -> f.speed(0, "2x", 2f), 5);
            other("changed-about", at, () -> f.carry(1, 0), 5);
            other("a-silence-cut", at, () -> {
                Look.main(() -> f.timeline().getClip(0).setSilenceCandidates(new ArrayList<>(Collections.singletonList(new long[]{3000, 3300}))));
                Look.call(h.a, "convertSilenceCandidate", 0, 3000L, 3300L);
            }, 5);
        });
    }

    /** @param struck how many struck words are left in the film's clips; below 0: as many as the trim leaves */
    private void other(String name, int at, Walk edit, int struck) {
        h.look.step(name, () -> {
            edit.go();
            Look.sleep(1000);
            if (h.steps() != at + 1) throw new AssertionError(name + ": " + (h.steps() - at) + " steps, not one");
            int is = struck >= 0 ? struck : left();
            agree(name, is);
            h.undoTo(at);
            agree(name + ", undone", 5);
            h.redoTo(at + 1);
            agree(name + ", done again", is);
        });
        h.undoTo(at);
    }

    private int left() {
        int[] n = {0};
        Look.main(() -> {
            Clip c = f.timeline().getClip(0);
            for (TranscriptWord w : c.getActiveNamedTranscript().transcript.words) if (w.struck && w.startMs >= c.getInPointMs() && w.startMs < c.getOutPointMs()) n[0]++;
        });
        return n[0];
    }
}
