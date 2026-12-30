package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: the mask moves, the picture moves, together when "Move with the object" is ticked and apart when it is not. By the
 * picture's own keys, by the mask's keys, and by a finger that drags the picture. Then the film against the preview.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskMoveTest {
    private static final long[] AT = {500, 2000, 3500};
    private static final String LINK = "Move with the object";

    /** The red picture, on its way from 0.4 to 0.6 of the film's width when {@code moving}. */
    private static FaditorProject project(String name, boolean red, boolean moving) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask move " + name, 4000);
        StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.5f, 0.35f, 0.3f, 1, 0, 4000);
        if (red) {
            com.fadcam.ui.faditor.model.TextOverlayItem o = StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, moving ? 0.4f : 0.5f, 0.5f, 0.6f, 3, 0, 4000);
            if (moving) StateWalkMaskHand.slides(o, StateWalkMaskHand.X, 0.4f, 0.6f);
        }
        return p;
    }

    /** Where the mask's middle should be, in hundredths, at each moment. */
    private static void judge(StateWalkMaskHand h, String what, Bitmap[] seen, Bitmap[] with, Bitmap[] without, float... middle) {
        for (int i = 0; i < AT.length; i++) {
            int k = i;
            h.look.step(what + "-" + AT[i], () -> h.masked(what + "-" + AT[k], seen[k], with[k], without[k], StateWalkMaskHand.mask(middle[k], 50, 24, 40), false));
        }
    }

    @Test public void byKeysTogetherAndApart() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-move-keys")) {
            h.open(project("without", false, true));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project("with", true, true));
            Bitmap[] with = h.previews("1-unmasked", AT);
            String red = h.item("red").getId();

            // Not linked: the mask stays, the picture goes by under it.
            h.playhead(2000);
            h.maskTab(red, 0.42f, 0.62f, false);
            h.addMask(50, 50, 24, 40);
            h.look.shot("mask-set");
            Bitmap[] apart = h.previews("2-apart", AT);
            judge(h, "2-apart", apart, with, without, 50, 50, 50);

            // Linked at 2 s, where the picture is in the middle: the mask goes along, 5 hundredths a second.
            h.playhead(2000);
            h.maskTab(red, 0.42f, 0.62f, false);
            h.tick(LINK, true);
            h.look.shot("linked");
            Bitmap[] together = h.previews("3-together", AT);
            judge(h, "3-together", together, with, without, 42.5f, 50, 57.5f);
            h.look.step("3-film-together", () -> h.filmIsThePreview(h.export(), "3-film", AT, together));
            h.end();
        }
    }

    @Test public void theMasksOwnKeys() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-own-keys")) {
            h.open(project("without", false, false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project("with", true, false));
            Bitmap[] with = h.previews("1-unmasked", AT);
            h.playhead(500);
            h.maskTab(h.item("red").getId(), 0.42f, 0.62f, false);
            h.addMask(35, 50, 24, 40);
            h.pressInDrawer("Key this shape at the playhead");
            h.playhead(3500);
            h.slide("Centre X", -100, 65);
            h.pressInDrawer("Key this shape at the playhead");
            h.look.shot("two-keys");
            Bitmap[] moves = h.previews("2-moves", AT);
            judge(h, "2-moves", moves, with, without, 35, 50, 65);     // the ease is even on both ends, so half way at half time
            h.look.step("2-film", () -> h.filmIsThePreview(h.export(), "2-film", AT, moves));
            h.end();
        }
    }

    @Test public void byAFingerTogetherAndApart() throws Exception {
        for (boolean linked : new boolean[]{false, true}) {
            String way = linked ? "together" : "apart";
            try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-finger-" + way)) {
                h.open(project(way, true, false));
                h.playhead(2000);
                String red = h.item("red").getId();
                h.maskTab(red, 0.42f, 0.62f, false);
                h.addMask(50, 50, 24, 40);
                h.tick(LINK, linked);
                h.stands("0-before", h.preview(2000, "0-before"), StateWalkMaskHand.RED, 0.38f, 0.3f, 0.62f, 0.7f);
                int steps = h.steps();
                h.choose(red, 0.42f, 0.62f);
                Look.sleep(1000);
                h.look.shot("chosen");
                h.dragPicture(0.42f, 0.62f, 0.62f, 0.62f);
                h.look.shot("dragged");
                float x = h.item("red").getCenterX(), gone = x - 0.5f, y = h.item("red").getCenterY() - 0.5f;
                h.look.info(way + ": the finger moved the picture by " + gone + ", " + y);
                if (gone < 0.1f) throw new AssertionError("the picture did not go with the finger: " + gone);
                Bitmap after = h.preview(2000, "1-dragged");
                float l = linked ? 0.38f + gone : Math.max(0.38f, 0.2f + gone), r = linked ? 0.62f + gone : 0.62f, up = linked ? y : 0;
                h.look.step("1-dragged-" + way, () -> h.stands("1-dragged", after, StateWalkMaskHand.RED, l, 0.3f + up, r, 0.7f + up));
                h.look.step("2-undone-" + way, () -> {
                    h.undoTo(steps);
                    h.stands("2-undone", h.preview(2000, "2-undone"), StateWalkMaskHand.RED, 0.38f, 0.3f, 0.62f, 0.7f);
                });
                h.end();
            }
        }
    }
}
