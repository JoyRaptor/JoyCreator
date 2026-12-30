package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: a masked picture in the middle of a stack. Under it a yellow picture on its way across by keys, over it a green one on
 * its way down by keys, mixed in with Multiply. The mask changes nothing about either: where the masked picture shows, the stack is as
 * it was before the mask, elsewhere as if the picture were not there. And an effect layer with a mask works only inside it.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskStackTest {
    private static final long[] AT = {500, 2000, 3500};

    private static FaditorProject project(String name, boolean red, boolean invert) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask stack " + name, 4000);
        StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.25f, 0.5f, 0.3f, 1, 0, 4000), StateWalkMaskHand.X, 0.25f, 0.55f);
        if (red) StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.5f, 0.5f, 0.6f, 3, 0, 4000);
        if (invert) {
            AdjustmentLayer l = new AdjustmentLayer();
            l.setLayerId("effect");
            l.setStartMs(0);
            l.setDurationMs(4000);
            l.getFx().add("invert");
            p.getTimeline().addAdjustmentLayer(l);
            p.getTimeline().getOrCreateTrackFlags("effect").zIndex = 5;
        }
        TextOverlayItem over = StateWalkMaskHand.picture(p, "over", StateWalkMaskHand.GREEN, 0.68f, 0.3f, 0.25f, 9, 0, 4000);
        over.setOverlayBlendMode(BlendModes.MULTIPLY);
        StateWalkMaskHand.slides(over, KeyframeSet.Y, 0.3f, 0.7f);
        return p;
    }

    @Test public void whatLiesOverAndUnderStaysAsItWas() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-stack")) {
            h.open(project("without", false, false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project("with", true, false));
            Bitmap[] with = h.previews("1-unmasked", AT);
            h.playhead(500);
            h.maskTab(h.item("red").getId(), 0.5f, 0.74f, false);
            h.addMask(50, 50, 40, 40);
            Bitmap[] masked = h.previews("2-masked", AT);
            RectF mask = StateWalkMaskHand.mask(50, 50, 40, 40);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("the-stack-in-the-preview-" + AT[i], () -> h.masked("2-masked-" + AT[k], masked[k], with[k], without[k], mask, false));
            }
            h.look.step("the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "3-film", AT, masked));
            h.end();
        }
    }

    @Test public void anEffectLayerWorksOnlyInItsMask() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-effect")) {
            h.open(project("plain", true, false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project("effect", true, true));
            Bitmap[] with = h.previews("1-unmasked", AT);
            h.playhead(500);
            String effect = h.project().getTimeline().getAdjustmentLayers().get(0).getId();
            h.effectDrawer(effect);
            h.tab("Mask");
            h.addMask(50, 50, 40, 40);
            h.look.shot("mask-set");
            Bitmap[] masked = h.previews("2-masked", AT);
            RectF mask = StateWalkMaskHand.mask(50, 50, 40, 40);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("the-effect-in-the-preview-" + AT[i], () -> h.masked("2-masked-" + AT[k], masked[k], with[k], without[k], mask, false));
            }
            h.look.step("the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "3-film", AT, masked));
            h.end();
        }
    }
}
