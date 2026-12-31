package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: a mask on a picture, from the picture's own drawer. A red picture lies over a yellow one and a blue film. The mask is
 * added and sized with the Mask tab's buttons and sliders: inside it the red shows, outside it what lies under it; the film is the
 * preview; a second shape set to Subtract, taking shapes away, and the tick taken out do what they say; Undo and Redo take the whole visit to the drawer as one step.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskPictureTest {
    private static final long[] AT = {500, 2000, 3500};

    private static FaditorProject project(boolean red) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask picture " + red, 4000);
        StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.3f, 0.5f, 0.3f, 1, 0, 4000);
        if (red) StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.5f, 0.5f, 0.6f, 3, 0, 4000);
        return p;
    }

    @Test public void onlyWhatIsInTheMaskShows() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-picture")) {
            h.open(project(false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project(true));
            Bitmap[] with = h.previews("1-unmasked", AT);
            RectF mask = StateWalkMaskHand.mask(50, 50, 40, 40);
            int steps = h.steps();
            String red = h.item("red").getId();

            h.playhead(500);
            h.maskTab(red, 0.42f, 0.62f, false);
            h.look.shot("mask-tab");
            h.addMask(50, 50, 40, 40);
            h.look.shot("mask-set");
            Bitmap[] masked = h.previews("2-masked", AT);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("masked-in-the-preview-" + AT[i], () -> h.masked("2-masked-" + AT[k], masked[k], with[k], without[k], mask, false));
            }
            h.look.step("one-visit-is-one-step", () -> {
                if (h.steps() != steps + 1) throw new AssertionError((h.steps() - steps) + " steps");
                h.undoTo(steps);
                h.same("Undo shows the whole picture", h.preview(2000, "3-undone"), with[1]);
                h.redoTo(steps + 1);
                h.same("Redo masks it again", h.preview(2000, "4-redone"), masked[1]);
            });
            h.look.step("the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "5-film", AT, masked));
            h.look.step("a-second-shape-subtracts", () -> {
                h.maskTab(red, 0.42f, 0.62f, false);
                // Back from the export with the tab open again: the mask still cuts, its hidden part faint.
                h.aided("6-tab-open-after-the-film", h.pictureNow("6-tab-open-after-the-film"), with[1], without[1], mask, 1 / 3f, false);
                h.addMask(50, 50, 16, 16);
                h.pressInDrawer("Subtract");
                h.look.shot("subtract");
                h.masked("6-subtract", h.preview(2000, "6-subtract"), masked[1], without[1], StateWalkMaskHand.mask(50, 50, 16, 16), true);
            });
            h.look.step("both-shapes-taken-away", () -> {
                h.maskTab(red, 0.42f, 0.62f, false);
                h.pressInDrawer("Remove this shape");
                h.pressInDrawer("Remove this shape");
                h.same("the whole picture again", h.preview(2000, "7-removed"), with[1]);
            });
            h.look.step("without-the-tick-it-is-a-hole", () -> {
                h.maskTab(red, 0.42f, 0.62f, false);
                h.addMask(50, 50, 40, 40);
                h.tick(StateWalkMaskHand.INSIDE, false);
                h.masked("8-hole", h.preview(2000, "8-hole"), with[1], without[1], mask, true);
            });
            h.end();
        }
    }
}
