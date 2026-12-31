package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, a video over the film: carried with a finger, pulled larger by a corner, turned by the handle above it. The picture stands
 * where its handles stood, each pull is one Undo, it plays on in its new place, the film is the preview, it is so after leaving.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipTest {
    private static final long[] AT = {600, 1900, 3300};

    private static FaditorProject project() throws Exception {
        FaditorProject p = StateWalkMaskHand.film("video over the film", 4000);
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
        return p;
    }

    @Test public void itGoesWhereTheFingerPutsIt() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-pip")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            h.open(project());
            String id = h.project().getTimeline().getOverlayClips().get(0).getId();
            Bitmap[] first = e.sees("0-first", AT);
            int before = h.steps();

            h.playhead(AT[1]);
            h.choose(id, 0.5f, 0.5f);
            Look.sleep(1500);
            float[] was = e.corners();
            h.look.shot("chosen");
            h.look.step("0-it-stands-in-its-handles", () -> e.standsWhereItsHandlesWere("0-first", first[1], was));

            h.dragPicture(0.5f, 0.5f, 0.42f, 0.64f);
            float[] moved = e.corners(), m = StateWalkEditHand.middle(moved);
            h.look.shot("moved");
            h.look.info("carried to " + m[0] + ", " + m[1] + ", wide " + StateWalkEditHand.wide(moved) + ", was " + StateWalkEditHand.wide(was));
            h.look.step("1-it-went-with-the-finger", () -> {
                if (Math.abs(m[0] - 0.42f) > 0.04f || Math.abs(m[1] - 0.64f) > 0.06f) throw new AssertionError("its middle is at " + m[0] + ", " + m[1]);
                if (Math.abs(StateWalkEditHand.wide(moved) - StateWalkEditHand.wide(was)) > 0.01f) throw new AssertionError("its size changed: " + StateWalkEditHand.wide(moved));
            });
            h.look.step("1-one-step", () -> e.oneStep(before));

            int two = h.steps();
            h.dragPicture(moved[4], moved[5], m[0] + (moved[4] - m[0]) * 1.35f, m[1] + (moved[5] - m[1]) * 1.35f);
            float[] large = e.corners();
            h.look.shot("larger");
            h.look.info("pulled to " + StateWalkEditHand.wide(large) + " wide, middle " + java.util.Arrays.toString(StateWalkEditHand.middle(large)));
            h.look.step("2-the-corner-makes-it-larger", () -> {
                float by = StateWalkEditHand.wide(large) / StateWalkEditHand.wide(moved);
                if (by < 1.1f || by > 1.6f) throw new AssertionError("it is " + by + " times as wide");
            });
            h.look.step("2-one-step", () -> e.oneStep(two));

            int three = h.steps();
            float[] c = StateWalkEditHand.middle(large), knob = e.turnHandle();
            double a = Math.toRadians(30), dx = (knob[0] - c[0]) * 16, dy = (knob[1] - c[1]) * 9;
            h.dragPicture(knob[0], knob[1], (float) (c[0] + (dx * Math.cos(a) - dy * Math.sin(a)) / 16), (float) (c[1] + (dx * Math.sin(a) + dy * Math.cos(a)) / 9));
            float[] turned = e.corners();
            h.look.shot("turned");
            h.look.info("turned to " + StateWalkEditHand.turned(turned) + " degrees");
            h.look.step("3-the-handle-turns-it", () -> {
                if (Math.abs(StateWalkEditHand.turned(turned) - 30) > 7) throw new AssertionError("it is turned " + StateWalkEditHand.turned(turned) + " degrees");
            });
            h.look.step("3-one-step", () -> e.oneStep(three));

            int all = h.steps();
            Bitmap[] put = e.sees("4-put", AT);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("4-it-stands-there-" + AT[i], () -> e.standsWhereItsHandlesWere("4-put-" + AT[k], put[k], turned));
            }
            h.look.step("4-it-plays-on", () -> e.changed("the video a second later", put[1], put[0], 0.01));
            h.look.step("5-undo-and-redo-show-at-once", () -> {
                h.letGo();
                h.playhead(AT[1]);
                h.undoTo(before);
                e.becomes("5-undone", first[1]);
                h.redoTo(all);
                e.becomes("5-redone", put[1]);
            });
            h.redoTo(all);
            h.look.step("6-the-film-is-the-preview", () -> {
                Bitmap[] frames = e.film(h.export(), "6-film", AT, put, 0, 1, StateWalkMaskHand.SAME);
                for (int i = 0; i < AT.length; i++) e.standsWhereItsHandlesWere("6-film-" + AT[i], frames[i], turned);
            });
            h.leaveAndReopen();
            e.same("7-reopened", AT, e.sees("7-reopened", AT), put);
            h.end();
        }
    }
}
