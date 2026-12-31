package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: a mask on a main-track clip (the owner, 12-30: go, black where the clip is cut away). The film is one blue
 * clip. Its drawer is opened as a person opens it (the clip chosen, then Adjust on the strip), the mask added with the
 * Mask tab's own buttons: inside the mask the clip, outside it black, in the paused preview and in the film; while the
 * tab is open the outline and the faint hidden part; one Undo step for the visit.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskMainTest {

    private static final long[] AT = {500, 2000, 3500};

    @Test public void aMainClipIsCutToItsMask() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-main")) {
            h.open(StateWalkMaskHand.film("mask main", 4000));
            Bitmap[] with = h.previews("0-unmasked", AT);
            Bitmap black = Bitmap.createBitmap(StateWalkMaskHand.W, StateWalkMaskHand.H, Bitmap.Config.ARGB_8888);
            black.eraseColor(0xFF000000);
            RectF mask = StateWalkMaskHand.mask(50, 50, 40, 40);
            int steps = h.steps();

            h.playhead(2000);
            h.film(0);
            h.tool(Look.app().getString(R.string.studio_tool_adjust));
            h.look.shot("clip-drawer");
            h.look.step("the-clip's-drawer-has-a-mask-tab", () -> h.tab("Mask"));
            h.addShape(50, 50, 40, 40);
            h.look.shot("mask-set");
            h.look.step("a-new-mask-shows-only-the-inside", () -> {
                if (!h.ticked(StateWalkMaskHand.INSIDE)) throw new AssertionError("\"" + StateWalkMaskHand.INSIDE + "\" is not ticked on a new mask");
            });
            h.look.step("tab-open-the-hidden-part-is-faint-and-the-rim-has-a-line", () -> {
                h.aided("1-tab-open", h.pictureNow("1-tab-open"), with[1], black, mask, 1 / 3f, false);
                double line = h.rim("1-tab-open", mask);
                if (line < 0.8) throw new AssertionError("no outline: a line on only " + Math.round(line * 100) + "% of the rim");
            });
            Bitmap[] masked = h.previews("2-masked", AT);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("masked-in-the-preview-" + AT[i], () -> h.masked("2-masked-" + AT[k], masked[k], with[k], black, mask, false));
            }
            h.look.step("one-visit-is-one-step", () -> {
                if (h.steps() != steps + 1) throw new AssertionError((h.steps() - steps) + " steps");
                h.undoTo(steps);
                h.same("Undo shows the whole clip", h.preview(2000, "3-undone"), with[1]);
                h.redoTo(steps + 1);
                h.same("Redo masks it again", h.preview(2000, "4-redone"), masked[1]);
            });
            h.look.step("the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "5-film", AT, masked));
            h.end();
        }
    }
}
