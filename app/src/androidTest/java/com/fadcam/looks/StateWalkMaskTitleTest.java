package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, STU-maskwhere piece 1: a mask on a TITLE, set with the Mask tab's own buttons. The title is white letters on
 * a red box, so the mask can be seen. Alone and going along with the title; then in the middle of a stack, a yellow picture
 * on its way across under it and a green one on its way down over it, mixed in with Multiply. In each the paused preview
 * shows the title inside the mask and what lies under it outside, and the film's frames are the preview's.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskTitleTest {
    private static final long[] AT = {500, 2000, 3500};
    private static final String LINK = "Move with the object";

    /** White letters on a red box, about three quarters of the film wide and a third high. */
    private static TextOverlayItem title(FaditorProject p, float x, int z) {
        TextOverlayItem o = new TextOverlayItem("MMMMM", 0xFFFFFFFF, x, 0.5f, 0.3f, 0f);
        o.setBackgroundColorInt(StateWalkMaskHand.RED);
        o.setName("red");
        o.setLayerId("red");
        o.setTimeRange(0, 4000);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags("red").zIndex = z;
        return o;
    }

    private static FaditorProject moving(String name, boolean red) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask title " + name, 4000);
        StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.5f, 0.35f, 0.3f, 1, 0, 4000);
        if (red) StateWalkMaskHand.slides(title(p, 0.4f, 3), StateWalkMaskHand.X, 0.4f, 0.6f);
        return p;
    }

    private static FaditorProject stack(String name, boolean red) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask title stack " + name, 4000);
        StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.25f, 0.5f, 0.3f, 1, 0, 4000), StateWalkMaskHand.X, 0.25f, 0.55f);
        if (red) title(p, 0.5f, 3);
        TextOverlayItem over = StateWalkMaskHand.picture(p, "over", StateWalkMaskHand.GREEN, 0.68f, 0.3f, 0.25f, 9, 0, 4000);
        over.setOverlayBlendMode(BlendModes.MULTIPLY);
        StateWalkMaskHand.slides(over, KeyframeSet.Y, 0.3f, 0.7f);
        return p;
    }

    private static void judge(StateWalkMaskHand h, String what, Bitmap[] seen, Bitmap[] with, Bitmap[] without, int wide, float... middle) {
        for (int i = 0; i < AT.length; i++) {
            int k = i;
            RectF mask = StateWalkMaskHand.mask(middle[k], 50, wide, 60);
            h.look.step(what + "-" + AT[i], () -> h.masked(what + "-" + AT[k], seen[k], with[k], without[k], mask, false));
        }
    }

    /** The title's drawer: chosen by a tap, opened by a double tap (its words), then the Mask tab. */
    private static void maskTab(StateWalkMaskHand h, float x, float y) throws Exception {
        h.maskTab(h.item("red").getId(), x, y, true);
        h.look.shot("mask-tab");
    }

    @Test public void aloneAndGoingAlong() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-title-move")) {
            h.open(moving("without", false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(moving("with", true));
            Bitmap[] with = h.previews("1-unmasked", AT);

            // Not linked: the mask stays, the title goes by under it.
            h.playhead(2000);
            maskTab(h, 0.5f, 0.6f);
            h.addMask(50, 50, 24, 60);
            h.look.shot("mask-set");
            Bitmap[] apart = h.previews("2-apart", AT);
            judge(h, "2-apart", apart, with, without, 24, 50, 50, 50);
            h.look.step("2-film-apart", () -> h.filmIsThePreview(h.export(), "2-film", AT, apart));

            // Linked at 2 s, where the title is in the middle: the mask goes along, 5 hundredths a second.
            h.playhead(2000);
            maskTab(h, 0.5f, 0.6f);
            h.tick(LINK, true);
            h.look.shot("linked");
            Bitmap[] together = h.previews("3-together", AT);
            judge(h, "3-together", together, with, without, 24, 42.5f, 50, 57.5f);
            h.look.step("3-film-together", () -> h.filmIsThePreview(h.export(), "3-film", AT, together));
            h.end();
        }
    }

    @Test public void whatLiesOverAndUnderStaysAsItWas() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-title-stack")) {
            h.open(stack("without", false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(stack("with", true));
            Bitmap[] with = h.previews("1-unmasked", AT);
            h.playhead(500);
            maskTab(h, 0.45f, 0.6f);
            h.addMask(50, 50, 40, 60);
            Bitmap[] masked = h.previews("2-masked", AT);
            judge(h, "2-masked", masked, with, without, 40, 50, 50, 50);
            h.look.step("the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "3-film", AT, masked));
            h.end();
        }
    }
}
