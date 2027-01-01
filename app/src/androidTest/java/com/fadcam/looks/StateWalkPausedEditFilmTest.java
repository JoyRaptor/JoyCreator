package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE walk, an edit made while paused shows at once: every slider in the drawer of a video over the film and of the film's own clip. See {@link StateWalkPausedHand}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPausedEditFilmTest {
    @Test public void onAVideoOverTheFilm() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paused-video")) {
            FaditorProject p = StateWalkMaskHand.film("paused video", 4000);
            Clip c = StateWalkShapeHand.clip('A', 4000);
            c.setAudioMuted(true);
            c.setLayerId("video");
            c.setOverlayStartMs(0);
            KeyframeSet place = new KeyframeSet();
            place.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
            place.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
            place.getOrCreate(KeyframeSet.SCALE).put(0, 0.4f, Easing.LINEAR);
            c.setOverlayTransform(place);
            p.getTimeline().addOverlayClip(c);
            p.getTimeline().getOrCreateTrackFlags("video").zIndex = 3;
            h.open(p);
            h.playhead(StateWalkPausedHand.AT);
            h.maskTab(c.getId(), 0.5f, 0.5f, true);
            StateWalkPausedHand hand = new StateWalkPausedHand(h);
            hand.theEyeIsRight();
            hand.everySlider();
            h.end();
        }
    }

    @Test public void onTheFilmsOwnClip() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paused-clip")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            h.open(StateWalkShapeHand.films("paused clip", "A4000"));
            e.effects(0, StateWalkPausedHand.AT);
            StateWalkPausedHand hand = new StateWalkPausedHand(h);
            hand.theEyeIsRight();
            hand.everySlider();
            h.end();
        }
    }
}