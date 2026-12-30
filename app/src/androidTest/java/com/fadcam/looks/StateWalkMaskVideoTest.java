package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;

import java.io.File;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: a mask on a video overlay, from its own drawer (a double tap, then Mask). The overlay is a film of moving blocks over a
 * yellow picture and a blue film: inside the mask it plays on, outside it what lies under it shows, the film is the preview, and all
 * of it is still there after leaving Studio and coming back.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskVideoTest {
    private static final long[] AT = {500, 2000, 3500};

    private static FaditorProject project(boolean video) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask video " + video, 4000);
        StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.3f, 0.5f, 0.3f, 1, 0, 4000);
        if (video) {
            File film = new File(Look.app().getCacheDir(), "TEST-walk-blocks.mp4");
            MotionFootageTransitionTest.film(film, 640, 360, 135);
            Clip c = new Clip(Uri.fromFile(film), 4500);
            c.setOutPointMs(4000);
            c.setAudioMuted(true);
            c.setLayerId("video");
            c.setOverlayStartMs(0);
            KeyframeSet place = new KeyframeSet();
            place.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
            place.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
            place.getOrCreate(KeyframeSet.SCALE).put(0, 0.6f, Easing.LINEAR);
            c.setOverlayTransform(place);
            p.getTimeline().addOverlayClip(c);
            p.getTimeline().getOrCreateTrackFlags("video").zIndex = 3;
        }
        return p;
    }

    @Test public void theVideoPlaysInsideItsMask() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-video")) {
            h.open(project(false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project(true));
            Bitmap[] with = h.previews("1-unmasked", AT);
            RectF mask = StateWalkMaskHand.mask(50, 50, 40, 40);
            int steps = h.steps();

            h.playhead(500);
            h.maskTab(h.project().getTimeline().getOverlayClips().get(0).getId(), 0.42f, 0.62f, true);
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
                h.same("Undo shows the whole video", h.preview(2000, "3-undone"), with[1]);
                h.redoTo(steps + 1);
                h.same("Redo masks it again", h.preview(2000, "4-redone"), masked[1]);
            });
            h.look.step("the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "5-film", AT, masked));
            h.look.step("still-masked-after-leaving", () -> {
                h.leaveAndReopen();
                h.same("the same after leaving and coming back", h.preview(2000, "6-reopened"), masked[1]);
            });
            h.end();
        }
    }
}
