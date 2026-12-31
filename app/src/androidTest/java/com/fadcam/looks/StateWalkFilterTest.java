package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, filters and colour: a look and a slider on the first of two filmed clips, a yellow picture over both. The look shows on
 * its clip and on nothing else, a visit to the sheet is one Undo, "Copy look to all clips" gives it to the other clip and is an Undo
 * of its own, the film is the preview, it is there after leaving, and "Reset all" takes it away.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilterTest {
    private static final long[] AT = {1000, 3000};
    private static final double SEEN = 0.3;

    @Test public void theLookShowsAndIsInTheFilm() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-filter")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            FaditorProject p = StateWalkShapeHand.films("filter", "A2000 B2000");
            StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.5f, 0.88f, 0.16f, 1, 500, 3500);
            e.s.ownFilms();
            h.open(p);
            Bitmap[] plain = e.sees("0-plain", AT);
            int before = h.steps();

            e.filterSheet(0, AT[0]);
            e.inSheet("Warm");
            h.look.shot("warm");
            e.pullInSheet("Exposure", 0.4f);
            h.look.shot("warm-and-brighter");
            Look.back();
            Look.sleep(1000);
            h.look.step("1-one-visit-is-one-step", () -> e.oneStep(before));
            Bitmap[] warm = e.sees("1-warm", AT);
            h.look.step("1-the-look-shows", () -> e.changed("the first clip", warm[0], plain[0], SEEN));
            h.look.step("1-the-next-clip-is-as-it-was", () -> h.same("the next clip", warm[1], plain[1]));
            h.look.step("1-the-picture-over-it-is-as-it-was", () -> e.yellowStands(warm[0]));
            h.look.step("2-undo-and-redo-show-at-once", () -> {
                h.letGo();
                h.playhead(AT[0]);
                h.undoTo(before);
                e.becomes("2-undone", plain[0]);
                h.redoTo(before + 1);
                e.becomes("2-redone", warm[0]);
            });
            h.redoTo(before + 1);

            e.filterSheet(0, AT[0]);
            e.inSheet("Copy look to all clips");
            h.look.shot("copied");
            Look.back();
            Look.sleep(1000);
            h.look.step("3-copying-is-one-step", () -> e.oneStep(before + 1));
            Bitmap[] both = e.sees("3-both", AT);
            h.look.step("3-the-other-clip-has-it", () -> e.changed("the other clip", both[1], plain[1], SEEN));
            h.look.step("3-the-first-keeps-it", () -> h.same("the first clip", both[0], warm[0]));
            h.look.step("4-undo-of-the-copy-shows-at-once", () -> {
                h.letGo();
                h.playhead(AT[1]);
                h.undoTo(before + 1);
                e.becomes("4-undone", plain[1]);
                h.redoTo(before + 2);
                e.becomes("4-redone", both[1]);
            });
            h.redoTo(before + 2);

            h.look.step("5-the-film-is-the-preview", () -> e.film(h.export(), "5-film", AT, both));
            h.leaveAndReopen();
            e.same("6-reopened", AT, e.sees("6-reopened", AT), both);

            int again = h.steps();
            e.filterSheet(0, AT[0]);
            e.inSheet("Reset all");
            Look.back();
            Look.sleep(1000);
            h.look.step("7-reset-is-one-step", () -> e.oneStep(again));
            Bitmap[] reset = e.sees("7-reset", AT);
            h.look.step("7-the-first-is-plain", () -> h.same("the first clip", reset[0], plain[0]));
            h.look.step("7-the-other-keeps-its-look", () -> h.same("the other clip", reset[1], both[1]));
            h.end();
        }
    }

    /** The sliders by themselves, without the colour table a look brings: in the film, and still at work after leaving. */
    @Test public void theSlidersAreInTheFilmAndWorkAgain() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-filter-sliders")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            h.open(StateWalkShapeHand.films("filter sliders", "A2000 B2000"));
            Bitmap[] plain = e.sees("0-plain", AT);
            e.filterSheet(0, AT[0]);
            e.pullInSheet("Exposure", 0.3f);
            e.pullInSheet("Temperature", 0.8f);
            h.look.shot("two-sliders");
            Look.back();
            Look.sleep(1000);
            Bitmap[] set = e.sees("1-set", AT);
            h.look.step("1-the-sliders-show", () -> e.changed("the first clip", set[0], plain[0], SEEN));
            h.look.step("2-the-film-is-the-preview", () -> e.film(h.export(), "2-film", AT, set));
            h.leaveAndReopen();
            e.same("3-reopened", AT, e.sees("3-reopened", AT), set);

            e.filterSheet(0, AT[0]);
            h.look.shot("sheet-after-reopening");
            e.pullInSheet("Exposure", -0.4f);
            h.look.shot("darker-after-reopening");
            Look.back();
            Look.sleep(1000);
            h.look.step("4-the-slider-works-after-reopening", () -> e.changed("the first clip", e.see(AT[0], "4-darker"), set[0], SEEN));
            h.end();
        }
    }
}
