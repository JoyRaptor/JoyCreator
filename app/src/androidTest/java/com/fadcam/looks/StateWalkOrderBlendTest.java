package com.fadcam.looks;

import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: six pictures each mixed in its own way, three under an effect layer and three over it, and a half see-through title under them
 * all, which must be there once (see {@link StateWalkPictureOrder}). Multiply is {@link StateWalkMaskEffectBlendTest}'s.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkOrderBlendTest {
    @Test public void blendsUnderAndOverAnEffectLayer() throws Exception {
        StateWalkPictureOrder w = new StateWalkPictureOrder("blend");
        int blue = StateWalkMaskHand.BLUE, film = StateWalkPictureOrder.inverted(blue), colour = StateWalkMaskHand.GREEN;
        String[] under = {BlendModes.SCREEN, BlendModes.OVERLAY, BlendModes.DIFFERENCE};
        String[] over = {BlendModes.ADD, BlendModes.SOFT_LIGHT, BlendModes.LUMINOSITY};
        for (int i = 0; i < 3; i++) {
            float x = 0.2f + 0.3f * i;
            StateWalkMaskHand.picture(w.project, "under" + i, colour, x, 0.2f, 0.25f, 3, 0, StateWalkPictureOrder.MS).setOverlayBlendMode(under[i]);
            StateWalkMaskHand.picture(w.project, "over" + i, colour, x, 0.8f, 0.25f, 9, 0, StateWalkPictureOrder.MS).setOverlayBlendMode(over[i]);
            w.shows(under[i] + " under the layer", x, 0.2f, StateWalkPictureOrder.inverted(StateWalkPictureOrder.mixed(blue, colour, under[i])));
            w.shows(over[i] + " over the layer", x, 0.8f, StateWalkPictureOrder.mixed(film, colour, over[i]));
        }
        TextOverlayItem title = new TextOverlayItem("\u2588\u2588\u2588", Color.WHITE, 0.5f, 0.5f, 0.15f, 0f);
        title.setLayerId("title");
        title.setTimeRange(0, StateWalkPictureOrder.MS);
        title.setOpacity(0.5f);
        title.setShadowColorInt(0);   // its own shadow would darken the colour worked out below
        w.project.getTimeline().addTextOverlay(title);
        w.project.getTimeline().getOrCreateTrackFlags("title").zIndex = 4;
        w.shows("the title, once", 0.5f, 0.5f, StateWalkPictureOrder.inverted(
                Color.rgb((Color.red(blue) + 255) / 2, (Color.green(blue) + 255) / 2, (Color.blue(blue) + 255) / 2)));
        w.walk("blend");
    }
}
