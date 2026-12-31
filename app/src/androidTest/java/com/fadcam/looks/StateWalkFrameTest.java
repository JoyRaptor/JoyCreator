package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, the frame you pause on: two filmed clips with a picture that stands and one that moves over them are played and paused.
 * The picture on the screen is the playhead's, "Export single frame" saves that very picture, from the second clip and from the film's
 * end too, the whole film has it at that moment, saving changes nothing in the project, and it is the same after leaving.
 * A pause just past a cut is walked by itself: how far the emulator's decoder is behind there is not the same each time.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFrameTest {
    private static final double SLACK = 1.5;

    private static void saved(StateWalkEditHand e, String name, long at, Bitmap screen, boolean jpg) throws Exception {
        String path = e.exportFrame(name, jpg);
        Bitmap b = e.picture(path, name + "-saved");
        e.h.look.step(name + "-is-the-playheads-frame", () -> e.s.isDue(name + "-saved", b, at, SLACK));
        e.h.look.step(name + "-is-what-the-screen-showed", () -> e.h.same(name + "-saved", b, screen));
        e.h.look.step(name + "-is-of-the-kind-asked-for", () -> {
            String file = path.toLowerCase(java.util.Locale.ROOT);
            if (jpg != (file.endsWith(".jpg") || file.endsWith(".jpeg"))) throw new AssertionError(path.substring(path.lastIndexOf('/') + 1));
        });
    }

    @Test public void theFrameYouPauseOnIsTheFrameYouGet() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-frame")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            FaditorProject p = StateWalkShapeHand.films("frame", "A4000 B2000");
            StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.2f, 0.88f, 0.14f, 1, 500, 5500);
            com.fadcam.ui.faditor.model.TextOverlayItem moving = StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.4f, 0.88f, 0.14f, 9, 500, 5500);
            StateWalkMaskHand.slides(moving, StateWalkMaskHand.X, 0.4f, 0.9f);
            moving.setOverlayBlendMode(com.fadcam.ui.faditor.model.BlendModes.MULTIPLY);
            e.s.ownFilms();
            h.open(p);
            int before = h.steps();

            h.letGo();
            h.playhead(700);
            Look.sleep(2000);
            h.look.tap(h.a.findViewById(R.id.btn_play_pause));
            Look.sleep(700);
            h.look.tap(h.a.findViewById(R.id.btn_play_pause));
            Look.sleep(3000);
            long at = e.s.head();
            Bitmap paused = e.s.settled(e.s.now("1-paused"), "1-paused", at, SLACK);
            h.look.shot("paused");
            h.look.step("1-it-played", () -> { if (at < 800 || at > 3900) throw new AssertionError("played from 700 to " + at); });
            h.look.step("1-the-screen-shows-the-playheads-frame", () -> e.s.isDue("1-paused", paused, at, SLACK));
            h.look.step("2-first", () -> saved(e, "2-paused", at, paused, false));
            h.look.step("2-the-playhead-stayed", () -> {
                if (Math.abs(e.s.head() - at) > 40) throw new AssertionError("it was at " + at + " and is at " + e.s.head());
                e.becomes("2-after-saving", paused);
            });

            Bitmap[] next = e.sees("3-second-clip", 4800);
            h.look.step("3-second-clip", () -> saved(e, "3-second", 4800, next[0], true));
            Bitmap[] end = {e.s.settled(e.see(5990, "4-end"), "4-end", 5990, SLACK)};
            h.look.step("4-the-screen-shows-the-last-frame", () -> e.s.isDue("4-end", end[0], 5990, SLACK));
            h.look.step("4-end", () -> saved(e, "4-end", e.s.head(), end[0], false));
            h.look.step("5-saving-changes-nothing", () -> {
                if (h.steps() != before) throw new AssertionError((h.steps() - before) + " steps");
            });
            Look.sleep(5000);       // the emulator's own bars come and go over the Export button after a finished export
            long[] all = {at, 4800};
            h.look.step("6-the-film-has-it-too", () -> e.film(h.export(), "6-film", all, new Bitmap[]{paused, next[0]}));
            h.leaveAndReopen();
            Bitmap back = e.see(4800, "7-reopened");
            h.look.step("7-reopened", () -> h.same("the second clip", back, next[0]));
            h.look.step("7-saved-again", () -> saved(e, "7-again", 4800, back, false));
            h.end();
        }
    }

    /** Played over the cut and paused as soon as the playhead is past it, three times: each time the picture is the playhead's. */
    @Test public void aPauseJustPastACutShowsTheNextClip() throws Exception {
        long cut = 2500;
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-frame-cut")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            FaditorProject p = StateWalkShapeHand.films("frame at a cut", "A" + cut + " B2000");
            e.s.ownFilms();
            h.open(p);
            h.letGo();
            android.view.View play = h.a.findViewById(R.id.btn_play_pause);
            for (int i = 1; i <= 3; i++) {
                String name = i + "-past-the-cut";
                h.playhead(700);
                Look.sleep(2000);
                Look.main(play::performClick);
                long seen = e.s.head();
                for (int k = 0; k < 400 && seen <= cut; k++) { Look.sleep(20); seen = e.s.head(); }
                Look.main(play::performClick);
                Look.sleep(3000);
                long was = seen, at = e.s.head();
                h.look.info(name + ": the playhead was seen at " + was + " and rests at " + at + ", the cut is at " + cut);
                Bitmap b = e.s.settled(e.s.now(name), name, at, SLACK);
                h.look.shot(name);
                h.look.step(name + "-it-was-crossed", () -> { if (was <= cut) throw new AssertionError("play stood at " + was); });
                h.look.step(name + "-the-screen-shows-the-playheads-frame", () -> e.s.isDue(name, b, at, SLACK));
            }
            h.end();
        }
    }
}
