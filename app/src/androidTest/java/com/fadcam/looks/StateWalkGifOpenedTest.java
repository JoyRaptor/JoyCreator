package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonObject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

/**
 * STATE walk, a project from before GIFs became films, with a GIF on the film's track: opened, the GIF moves in the preview as it does in
 * the finished film. Only looking changes nothing on disk, and the film made for it is found again the next time; one that is gone is made again.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifOpenedTest extends StateWalkGifOpenedHand {
    /** Seen three times, never touched: it moves each time, the file on disk keeps every byte, and one film is made once. */
    @Test public void lookingShowsItMoveAndWritesNothing() throws Exception {
        with("walk-gif-opened", asBefore(gif("walk-gif-opened", 3)), p -> {
            String id = p.getTimeline().getClip(0).getId();
            byte[] first = saved(), folder = inFolder();
            h.look.info(folder == null ? "NOT COVERED: this device has no Joy Creator folder, so its copy of the project is not compared" : "the folder has a copy of the project");
            h.look.step("moves", () -> {
                moves("opened");
                if (p.getTimeline().getTotalDurationMs() != h.project().getTimeline().getTotalDurationMs()) throw new AssertionError("the film became " + h.project().getTimeline().getTotalDurationMs() + " ms long");
                if (h.steps() != 0) throw new AssertionError("there is something to undo");
            });
            h.look.step("on-disk-as-before", () -> {
                if (!clip(new String(first, StandardCharsets.UTF_8), id).get("imageClip").getAsBoolean()) throw new AssertionError("the file on disk was changed by looking");
                Map<String, Long> made = films();
                h.look.info("made: " + made);
                for (int i = 0; i < 2; i++) {
                    h.leaveAndReopen();
                    Look.sleep(12000);
                    if (!Arrays.equals(first, saved())) throw new AssertionError("visit " + (i + 2) + " changed the project's file");
                    if (!Arrays.equals(folder, inFolder())) throw new AssertionError("visit " + (i + 2) + " changed the folder's copy");
                    if (!made.equals(films())) throw new AssertionError("visit " + (i + 2) + ": the films are " + films() + ", they were " + made);
                }
                if (made.size() != 1) throw new AssertionError(made.size() + " films were made");
                moves("third visit");
            });
            h.look.step("finished-film", () -> {
                StateWalkGifLiftTest.lateEnough(h, AT);
                h.filmIsThePreview(h.export(), "opened", AT, h.previews("opened", AT));
            });
        });
    }

    /** A change of the person's own: then the film is saved with the project, the GIF stays known, and its film is made again when it is gone. */
    @Test public void savedWithTheNextChange() throws Exception {
        with("walk-gif-opened-saved", asBefore(gif("walk-gif-opened-saved", 3)), p -> {
            String id = p.getTimeline().getClip(0).getId();
            h.look.step("changed", () -> {
                f.split(6500, 1);
                h.leaveAndReopen();
                Look.sleep(8000);
                JsonObject c = clip(new String(saved(), StandardCharsets.UTF_8), id);
                h.look.info("saved: " + c.get("sourceUri") + ", gif " + c.get("gif"));
                if (c.get("imageClip").getAsBoolean() || !c.has("gif")) throw new AssertionError("the clip was saved as " + c);
                moves("after the change");
            });
            h.look.step("its-film-is-gone", () -> {
                byte[] before = saved();
                File film = new File(h.project().getTimeline().getClip(0).getSourceUri().getPath());
                if (!film.delete()) throw new AssertionError("no film to take away: " + film);
                h.leaveAndReopen();
                Look.sleep(15000);
                h.look.shot("film-gone");
                moves("made again");
                if (!Arrays.equals(before, saved())) throw new AssertionError("making it again changed the project's file");
            });
        });
    }

    private int redos() { return ((com.fadcam.ui.faditor.undo.UndoManager) Look.get(h.a, "undoManager")).getRedoCount(); }

    /** A step from before, kept with the project, holds the GIF as it was saved then: it moves at opening all the same, and that step still goes back and forth. */
    @Test public void anOldStepStillUndoes() throws Exception {
        with("walk-gif-opened-undo", asBefore(gif("walk-gif-opened-undo", 3)), p -> {
            ProjectStorage s = new ProjectStorage(Look.app());
            p.getTimeline().getClip(0).setName("Before");
            String was = s.toJson(p);
            p.getTimeline().getClip(0).setName("After");
            if (!s.save(p) || !s.saveUndoHistory(p.getId(), Arrays.asList("Name"), Arrays.asList(was))) throw new AssertionError("the old step was not kept");
        }, p -> h.look.step("old-step", () -> {
            if (h.steps() != 1) throw new AssertionError("the project opened with " + h.steps() + " steps to undo");
            moves("opened with a step");
            h.undoTo(0);
            Look.sleep(8000);
            h.look.shot("undone");
            Clip is = h.project().getTimeline().getClip(0);
            if (!"Before".equals(is.getName())) throw new AssertionError("undone, its name is " + is.getName());
            moves("undone");
            h.look.info("undone, and its film is in: " + h.steps() + " to undo, " + redos() + " to do again");
            if (h.steps() != 0) throw new AssertionError("the film that came after Undo made a step: " + h.steps());
            if (redos() != 1) throw new AssertionError("after the film came there are " + redos() + " steps to do again, not 1");
            h.redoTo(1);
            Look.sleep(3000);
            if (!"After".equals(h.project().getTimeline().getClip(0).getName())) throw new AssertionError("done again, its name is " + h.project().getTimeline().getClip(0).getName());
            moves("done again");
            if (h.steps() != 1 || redos() != 0) throw new AssertionError("done again: " + h.steps() + " to undo, " + redos() + " to do again");
        }));
    }
}
