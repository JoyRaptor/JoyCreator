package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.ai.joybot.MarkBook;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * STATE walk (STU-botmarks): Joybot throws the first film away. The region and the bookmark in the second go with it as its layers do, and
 * one Undo puts clip, layer and marks back (the black film Studio adds under a layer that lasts longer is not counted): with Studio open (Studio's own Undo button), with Studio shut (his Undo), and with the
 * layers left in their places, where the marks stay too. No AI is asked: his real tool is run as his chat runs it.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkBotMarksTest {
    private static final String MADE = "Intro 500-1500; Verse 4500-5500; bookmark 5000; later 4500-5500; 2 clips", CUT = "Verse 500-1500; bookmark 1000; later 500-1500; 1 clips";

    private final ProjectStorage storage = new ProjectStorage(Look.app());
    private StateWalkMaskHand h;
    private String pid;

    private static String told(MarkerWorkspace.State s, FaditorProject p) {
        StringBuilder b = new StringBuilder();
        for (MarkerWorkspace.Region r : s.sortedRegions()) b.append(r.name).append(' ').append(r.inMs).append('-').append(r.outMs).append("; ");
        for (MarkerWorkspace.Point t : s.sortedPoints()) b.append("bookmark ").append(t.timeMs).append("; ");
        for (TextOverlayItem o : p.getTimeline().getTextOverlays()) {
            if ("later".equals(o.getName())) b.append("later ").append(o.getStartMs()).append('-').append(o.getEndMs()).append("; ");
        }
        return b.append(com.fadcam.ui.faditor.pick.FilmState.realCount(p.getTimeline())).append(" clips").toString();
    }

    private String inStudio() {
        String[] s = {null};
        Look.main(() -> s[0] = told((MarkerWorkspace.State) Look.get(h.a, "markerState"), h.project()));
        return s[0];
    }

    private String onDisk() { return told(MarkBook.load(dir()), storage.load(pid)); }

    private File dir() { return storage.projectDir(pid); }

    private void is(String when, String now, String want) {
        h.look.info(when + ": " + now);
        if (!want.equals(now)) throw new AssertionError(when + ": " + now + "; it should be " + want);
    }

    /** One request of his: the first clip thrown away. */
    private void he(String clip) {
        AIChatState.liveWriteRequest = "bot-marks-" + System.nanoTime();
        AIChatState.liveWriteLabel = "Joybot: \u201Cthrow the first one away\u201D";
        DirectRunner.Result r = DirectRunner.run(Look.app(), pid, Collections.singletonList(Idea.Step.of("delete_clip", "clipId", clip)), AIChatState.liveWriteLabel, null, null);
        AIChatState.liveWriteRequest = "";
        if (r.error != null || !r.changed) throw new AssertionError("he could not: " + r.error + " / " + r.details);
        Look.sleep(3000);
    }

    private void make() {
        MarkerWorkspace.State s = ((MarkerWorkspace.State) Look.get(h.a, "markerState")).copy();
        s.regions.add(new MarkerWorkspace.Region("Intro", 500, 1500, 1));
        s.regions.add(new MarkerWorkspace.Region("Verse", 4500, 5500, 2));
        s.points.add(new MarkerWorkspace.Point("here", 5000, 1));
        Look.call(h.a, "changeMarkerState", s, "TEST marks");
        Look.sleep(1500);
    }

    @Test public void marksGoAndComeBackWithHisEdit() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-bot-marks")) {
            h = hand;
            FaditorProject p = StateWalkFilmHand.project("bot marks");
            for (TextOverlayItem o : new ArrayList<>(p.getTimeline().getTextOverlays())) p.getTimeline().removeTextOverlay(o);
            StateWalkMaskHand.picture(p, "later", StateWalkMaskHand.RED, 0.85f, 0.88f, 0.12f, 5, 4500, 5500);
            pid = p.getId();
            String first = p.getTimeline().getClip(0).getId();
            h.open(p);
            make();
            h.look.step("1-made", () -> is("made", inStudio(), MADE));

            int before = h.steps();
            h.look.step("2-studio-open-they-go", () -> {
                he(first);
                h.look.shot("2-gone");
                is("he threw it away", inStudio(), CUT);
                is("and in the files", onDisk(), CUT);
                if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps");
                List<UndoManager.HistoryEntry> steps = ((UndoManager) Look.get(h.a, "undoManager")).getUndoHistory();
                String name = steps.get(steps.size() - 1).getDescription();
                h.look.info("his step is called " + name);
                if (!name.startsWith("Joybot")) throw new AssertionError("the step is called " + name);
            });
            h.look.step("3-one-undo-one-redo", () -> {
                h.undoTo(before);
                h.look.shot("3-back");
                is("one Undo", inStudio(), MADE);
                h.redoTo(before + 1);
                is("one Redo", inStudio(), CUT);
                h.undoTo(before);
                is("Undo again", inStudio(), MADE);
            });

            Look.main(() -> h.project().getTimeline().setRippleMode("gap"));
            Look.call(h.a, "scheduleAutoSave");
            Look.sleep(3000);
            h.look.step("4-left-in-their-places", () -> {
                he(first);
                is("with the layers left", inStudio(), MADE.replace("2 clips", "1 clips"));
                h.undoTo(before);
                is("undone", inStudio(), MADE);
            });
            Look.main(() -> h.project().getTimeline().setRippleMode("ripple"));
            Look.call(h.a, "scheduleAutoSave");
            Look.sleep(3000);

            Look.main(() -> h.a.finish());
            Look.sleep(4000);
            h.look.step("5-studio-shut-they-go", () -> {
                is("shut", onDisk(), MADE);
                he(first);
                is("he threw it away, Studio shut", onDisk(), CUT);
            });
            h.look.step("6-his-one-undo", () -> {
                if (!DirectRunner.undo(Look.app(), pid)) throw new AssertionError("he could not take it back");
                is("his Undo", onDisk(), MADE);
            });
            h.look.step("7-opened-again", () -> {
                h.open(storage.load(pid));
                h.look.shot("7-opened");
                is("Studio opened", inStudio(), MADE);
            });
            h.end();
        } finally {
            AIChatState.clearModified();
            AIChatState.drainSteps(pid);
        }
    }
}