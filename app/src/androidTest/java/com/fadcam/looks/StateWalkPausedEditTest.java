package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk, an edit made while paused shows at once: every slider in the drawer of a picture and of a title. See {@link StateWalkPausedHand}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPausedEditTest {
    @Test public void onAPicture() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paused-picture")) {
            FaditorProject p = StateWalkMaskHand.film("paused picture", 4000);
            String id = StateWalkPausedHand.picture(p).getId();
            h.open(p);
            h.playhead(StateWalkPausedHand.AT);
            h.maskTab(id, 0.5f, 0.5f, false);
            StateWalkPausedHand hand = new StateWalkPausedHand(h);
            hand.theEyeIsRight();
            hand.everySlider();
            h.end();
        }
    }

    @Test public void onATitle() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paused-title")) {
            FaditorProject p = StateWalkMaskHand.film("paused title", 4000);
            TextOverlayItem o = new TextOverlayItem("MMMMM", 0xFFFFFFFF, 0.5f, 0.5f, 0.3f, 0f);
            o.setBackgroundColorInt(StateWalkMaskHand.RED);
            o.setName("red");
            o.setLayerId("red");
            o.setTimeRange(0, 4000);
            p.getTimeline().addTextOverlay(o);
            p.getTimeline().getOrCreateTrackFlags("red").zIndex = 3;
            h.open(p);
            h.playhead(StateWalkPausedHand.AT);
            h.maskTab(o.getId(), 0.5f, 0.5f, true);
            StateWalkPausedHand hand = new StateWalkPausedHand(h);
            hand.theEyeIsRight();
            hand.everySlider();
            h.end();
        }
    }
}