package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: an effect layer (Invert) with a mask, over a red picture and a blue film, under a green picture. Inside the mask
 * everything beneath the layer is inverted, outside it nothing is, and the green one over it never; the film is the preview. Told
 * apart: the film of the same project before it had a mask, and the green picture plain or mixed in with Multiply.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskEffectTest {
    private static final long[] AT = {500, 3500};

    private static FaditorProject project(boolean invert, boolean blend) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask effect " + invert + " " + blend, 4000);
        StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.4f, 0.5f, 0.6f, 3, 0, 4000);
        if (invert) {
            AdjustmentLayer l = new AdjustmentLayer();
            l.setLayerId("effect");
            l.setStartMs(0);
            l.setDurationMs(4000);
            l.getFx().add("invert");
            p.getTimeline().addAdjustmentLayer(l);
            p.getTimeline().getOrCreateTrackFlags("effect").zIndex = 5;
        }
        com.fadcam.ui.faditor.model.TextOverlayItem over = StateWalkMaskHand.picture(p, "over", StateWalkMaskHand.GREEN, 0.75f, 0.3f, 0.25f, 9, 0, 4000);
        if (blend) over.setOverlayBlendMode(BlendModes.MULTIPLY);
        return p;
    }

    @Test public void underAPlainPicture() throws Exception { walk("plain", false); }

    @Test public void underABlendedPicture() throws Exception { walk("blended", true); }

    private static void walk(String name, boolean blend) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-effect-" + name)) {
            h.open(project(false, blend));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project(true, blend));
            Bitmap[] with = h.previews("1-unmasked", AT);
            h.look.step("the-film-before-the-mask", () -> h.filmIsThePreview(h.export(), "1-film", AT, with));
            h.playhead(500);
            h.effectDrawer(h.project().getTimeline().getAdjustmentLayers().get(0).getId());
            h.tab("Mask");
            h.addMask(60, 50, 40, 40);
            h.look.shot("mask-set");
            Bitmap[] masked = h.previews("2-masked", AT);
            RectF mask = StateWalkMaskHand.mask(60, 50, 40, 40);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("the-effect-in-the-preview-" + AT[i], () -> h.masked("2-masked-" + AT[k], masked[k], with[k], without[k], mask, false));
            }
            h.look.step("the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "3-film", AT, masked));
            h.end();
        }
    }
}
