package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: a red picture gets a mask while an effect layer (Invert) lies over it. Inside the mask the inverted red shows, outside it
 * the inverted blue film; the film is the preview.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskUnderEffectTest {
    private static final long[] AT = {500, 1500};

    private static FaditorProject project(boolean red) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask under effect " + red, 2000);
        if (red) StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.5f, 0.5f, 0.6f, 3, 0, 2000);
        AdjustmentLayer l = new AdjustmentLayer();
        l.setLayerId("effect");
        l.setStartMs(0);
        l.setDurationMs(2000);
        l.getFx().add("invert");
        p.getTimeline().addAdjustmentLayer(l);
        p.getTimeline().getOrCreateTrackFlags("effect").zIndex = 5;
        return p;
    }

    @Test public void theEffectReachesTheMaskedPicture() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-under-effect")) {
            h.open(project(false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project(true));
            Bitmap[] with = h.previews("1-unmasked", AT);
            h.playhead(500);
            h.maskTab(h.item("red").getId(), 0.42f, 0.62f, false);
            h.addMask(50, 50, 30, 40);
            h.look.shot("mask-set");
            Bitmap[] masked = h.previews("2-masked", AT);
            RectF mask = StateWalkMaskHand.mask(50, 50, 30, 40);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("the-preview-" + AT[i], () -> h.masked("2-masked-" + AT[k], masked[k], with[k], without[k], mask, false));
            }
            h.look.step("the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "3-film", AT, masked));
            h.end();
        }
    }
}