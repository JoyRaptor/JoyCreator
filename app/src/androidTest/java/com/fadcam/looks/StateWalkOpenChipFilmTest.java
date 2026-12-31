package com.fadcam.looks;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STU-openblack: the film the sound walks used until 12-31, drawn through the graphics chip, opened the same way. Their pictures of a project opened
 * again were all black. What Studio shows at the start must be what the film's file has there.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkOpenChipFilmTest {
    @Test public void whatTheFileHasIsShown() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-open-chip")) {
            StateWalkOpenHand o = new StateWalkOpenHand(h);
            File film = new File(Look.app().getFilesDir(), "TEST_walk_open_chip.mp4");
            // As SoundWalkRig.project made it.
            MotionFootageTransitionTest.filmBouncing(film, 10, 80, 0, 24);
            boolean[] begins = {false};
            h.look.step("0-the-film-itself", () -> begins[0] = o.firstPicture(film));
            FaditorProject p = new FaditorProject("TEST walk open chip");
            p.getTimeline().addClip(StateWalkOpenHand.clip(film, 8000));
            o.save(p);
            h.look.step("1-app-just-started", () -> same(begins[0], o.open("1-just-started")));
            h.look.step("2-opened-again", () -> { o.leave(); same(begins[0], o.open("2-opened-again")); });
            h.look.step("3-the-playhead-a-second-on", () -> {
                h.playhead(1000);
                o.shows("a second on", o.watch("3-a-second-on", SystemClock.uptimeMillis()), 5000);
            });
            h.look.step("4-and-back-at-the-start", () -> {
                h.playhead(0);
                same(begins[0], o.watch("4-back-at-the-start", SystemClock.uptimeMillis()));
            });
            o.leave();
            o.delete();
            h.end();
        }
    }

    private static void same(boolean file, long came) {
        if (file != came >= 0) throw new AssertionError("the file's first picture is " + (file ? "the film" : "black") + ", the preview " + (came >= 0 ? "shows the film" : "is black"));
    }
}
