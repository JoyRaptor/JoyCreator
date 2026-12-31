package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, filters and colour after leaving and coming back (STU-filterreopen): the Filter sheet still does what it says: a slider,
 * "Copy look to all clips" and "Reset all", each with its Undo. The film: {@link StateWalkFilterReopenTest}.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilterAgainTest {
    private static final long[] AT = {1000, 3000};
    private static final double SEEN = 0.3;

    /** Sliders alone, so that the paused picture says everything: slider, copy and reset after coming back, each one step. */
    @Test public void theSheetWorksAfterLeaving() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-filter-again")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            h.open(StateWalkShapeHand.films("filter again", "A2000 B2000"));
            Bitmap[] plain = e.sees("0-plain", AT);
            e.filterSheet(0, AT[0]);
            e.pullInSheet("Exposure", 0.3f);
            shut();
            h.leaveAndReopen();
            Bitmap[] back = e.sees("1-back", AT);

            int before = h.steps();
            e.filterSheet(0, AT[0]);
            e.pullInSheet("Exposure", -0.4f);
            e.pullInSheet("Temperature", 0.8f);
            shut();
            h.look.step("2-one-visit-is-one-step", () -> e.oneStep(before));
            Bitmap[] set = e.sees("2-set", AT);
            h.look.step("2-the-sliders-show", () -> e.changed("the first clip", set[0], back[0], SEEN));
            h.look.step("2-undo-and-redo-show-at-once", () -> {
                h.letGo();
                h.playhead(AT[0]);
                h.undoTo(before);
                e.becomes("2-undone", back[0]);
                h.redoTo(before + 1);
                e.becomes("2-redone", set[0]);
            });
            h.look.step("2-one-step-again", () -> h.redoTo(before + 1));

            int copying = h.steps();
            e.filterSheet(0, AT[0]);
            e.inSheet("Copy look to all clips");
            shut();
            h.look.step("3-copying-is-one-step", () -> e.oneStep(copying));
            Bitmap[] both = e.sees("3-both", AT);
            h.look.step("3-the-other-clip-has-it", () -> e.changed("the other clip", both[1], plain[1], SEEN));
            h.look.step("3-undo-of-the-copy-shows-at-once", () -> {
                h.letGo();
                h.playhead(AT[1]);
                h.undoTo(copying);
                e.becomes("3-undone", plain[1]);
                h.redoTo(copying + 1);
                e.becomes("3-redone", both[1]);
            });
            h.look.step("4-the-film-is-the-preview", () -> e.film(e.exportFilm("4-film"), "4-film", AT, both));
            h.leaveAndReopen();
            e.same("5-reopened", AT, e.sees("5-reopened", AT), both);

            e.filterSheet(1, AT[1]);
            e.inSheet("Reset all");
            shut();
            Bitmap[] reset = e.sees("6-reset", AT);
            h.look.step("6-the-other-clip-is-plain", () -> h.same("the other clip", reset[1], plain[1]));
            h.look.step("6-the-first-keeps-its-colours", () -> h.same("the first clip", reset[0], both[0]));

            int resetting = h.steps();
            e.filterSheet(0, AT[0]);
            e.inSheet("Reset all");
            shut();
            h.look.step("7-reset-is-one-step", () -> e.oneStep(resetting));
            h.look.step("7-the-first-is-plain", () -> h.same("the first clip", e.sees("7-reset", AT)[0], plain[0]));
            h.look.step("7-undo-of-the-reset-shows-at-once", () -> {
                h.letGo();
                h.playhead(AT[0]);
                h.undoTo(resetting);
                e.becomes("7-undone", both[0]);
            });
            h.end();
        }
    }

    private static void shut() {
        Look.back();
        Look.sleep(1000);
    }
}
