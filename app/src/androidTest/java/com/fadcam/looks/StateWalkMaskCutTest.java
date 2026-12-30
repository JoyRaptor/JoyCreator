package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import com.fadcam.ui.faditor.keyframe.KeyframeSet;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: a masked picture lives through the rest of an evening's work. The picture itself is cut in two, the film under it is cut,
 * the film's first second is thrown away so that everything after it comes a second earlier, all of it is undone and done again, Studio
 * is left and opened again, and the film is made. A yellow picture under it and a green one over it move by keys all the while.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskCutTest {
    private static final long[] AT = {1800, 2300, 3200}, EARLIER = {800, 1300, 2200};

    private static FaditorProject project(boolean red) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask cut " + red, 4000);
        StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.25f, 0.5f, 0.3f, 1, 1500, 3500), StateWalkMaskHand.X, 0.25f, 0.55f);
        if (red) StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.5f, 0.5f, 0.6f, 3, 1500, 3500);
        StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "over", StateWalkMaskHand.GREEN, 0.68f, 0.3f, 0.2f, 9, 1500, 3500), KeyframeSet.Y, 0.3f, 0.7f);
        return p;
    }

    private static void same(StateWalkMaskHand h, String what, Bitmap[] seen, Bitmap[] want, long[] at) {
        for (int i = 0; i < at.length; i++) {
            int k = i;
            h.look.step(what + "-" + at[i], () -> h.same(what + " at " + at[k], seen[k], want[k]));
        }
    }

    @Test public void cutShortenedUndoneReopenedExported() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-cut")) {
            h.open(project(false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project(true));
            Bitmap[] with = h.previews("1-unmasked", AT);
            h.playhead(2500);
            String red = h.item("red").getId();
            h.maskTab(red, 0.42f, 0.62f, false);
            h.addMask(50, 50, 40, 40);
            Bitmap[] masked = h.previews("2-masked", AT);
            RectF mask = StateWalkMaskHand.mask(50, 50, 40, 40);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("2-masked-" + AT[i], () -> h.masked("2-masked-" + AT[k], masked[k], with[k], without[k], mask, false));
            }
            int before = h.steps();

            h.playhead(2500);
            h.choose(red, 0.42f, 0.62f);
            int pictures = h.project().getTimeline().getTextOverlays().size();
            h.tool("Split");
            h.look.shot("picture-cut");
            if (h.project().getTimeline().getTextOverlays().size() != pictures + 1) throw new AssertionError("the picture was not cut in two");
            same(h, "3-picture-cut", h.previews("3-picture-cut", AT), masked, AT);

            h.playhead(1000);
            h.film(0);
            h.tool("Split");
            if (h.project().getTimeline().getClipCount() != 2) throw new AssertionError("the film was not cut: " + h.project().getTimeline().getClipCount() + " clips");
            same(h, "4-film-cut", h.previews("4-film-cut", AT), masked, AT);

            h.playhead(500);
            h.film(0);
            h.tool("Delete");
            h.look.shot("first-second-gone");
            h.look.step("a-second-shorter", () -> {
                long is = h.project().getTimeline().getTotalDurationMs();
                if (h.project().getTimeline().getClipCount() != 1 || Math.abs(is - 3000) > 40) {
                    throw new AssertionError(h.project().getTimeline().getClipCount() + " clips, " + is + " ms");
                }
            });
            Bitmap[] shorter = h.previews("5-shorter", EARLIER);
            same(h, "5-shorter", shorter, masked, EARLIER);
            int after = h.steps();

            h.look.step("6-undone", () -> {
                h.undoTo(before);
                h.same("everything undone but the mask", h.preview(2300, "6-undone"), masked[1]);
                h.redoTo(after);
                h.same("and done again", h.preview(1300, "6-redone"), shorter[1]);
            });
            h.leaveAndReopen();
            same(h, "7-reopened", h.previews("7-reopened", EARLIER), shorter, EARLIER);
            h.look.step("8-the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "8-film", EARLIER, shorter));
            h.end();
        }
    }
}
