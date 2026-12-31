package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk: the owner's rulings on masks of 12-30. A red picture lies over a yellow one and a blue film.
 * <ol>
 * <li>A new mask shows only what is inside it, without a tick from the person; a saved mask that cuts a hole stays a hole.</li>
 * <li>While the Mask tab is open a thin line runs along the mask's rim ("Outline", ticked from the start).</li>
 * <li>While the Mask tab is open what the mask hides is still seen faintly ("Hidden part, faint", ticked from the start).</li>
 * <li>Both are editing aids: gone when the drawer is closed, never in the film. Both ticks are remembered.</li>
 * </ol>
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMaskAidsTest {

    static final String OUTLINE = "Outline", FAINT = "Hidden part, faint";
    private static final long[] AT = {500, 2000, 3500};

    private static FaditorProject project(String name, boolean red, boolean hole) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("mask aids " + name, 4000);
        StateWalkMaskHand.picture(p, "under", StateWalkMaskHand.YELLOW, 0.3f, 0.5f, 0.3f, 1, 0, 4000);
        if (red) {
            TextOverlayItem o = StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.5f, 0.5f, 0.6f, 3, 0, 4000);
            if (hole) {
                CompositingSpec s = new CompositingSpec();
                CompositingSpec.MaskShape m = s.addShape();
                m.cx = 0.5f; m.cy = 0.5f; m.w = 0.4f; m.h = 0.4f;
                o.setCompositing(s);
            }
        }
        return p;
    }

    @Test public void aNewMaskShowsTheInsideAndTheAidsStayInTheEditor() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-aids")) {
            h.open(project("without", false, false));
            Bitmap[] without = h.previews("0-without", AT);
            h.open(project("with", true, false));
            Bitmap[] with = h.previews("1-unmasked", AT);
            RectF mask = StateWalkMaskHand.mask(50, 50, 40, 40);
            String red = h.item("red").getId();

            h.playhead(2000);
            h.maskTab(red, 0.42f, 0.62f, false);
            h.addShape(50, 50, 40, 40);
            h.look.shot("mask-set");
            h.look.step("a-new-mask-shows-only-the-inside", () -> {
                if (!h.ticked(StateWalkMaskHand.INSIDE)) throw new AssertionError("\"" + StateWalkMaskHand.INSIDE + "\" is not ticked on a new mask");
            });
            h.look.step("both-aids-are-offered-and-on", () -> {
                if (!h.ticked(OUTLINE)) throw new AssertionError("\"" + OUTLINE + "\" is not ticked");
                if (!h.ticked(FAINT)) throw new AssertionError("\"" + FAINT + "\" is not ticked");
            });
            h.look.step("tab-open-the-hidden-part-is-faint-and-the-rim-has-a-line", () -> {
                Bitmap open = h.sharpNow("2-tab-open");
                h.aided("2-tab-open", open, with[1], without[1], mask, 1 / 3f, false);
                double line = h.rim("2-tab-open", open, mask);
                if (line < 0.8) throw new AssertionError("no outline: a line on only " + Math.round(line * 100) + "% of the rim");
            });
            h.look.step("without-the-outline-tick-no-line", () -> {
                h.tick(OUTLINE, false);
                Bitmap open = h.sharpNow("3-no-outline");
                h.aided("3-no-outline", open, with[1], without[1], mask, 1 / 3f, false);
                double line = h.rim("3-no-outline", open, mask);
                if (line > 0.1) throw new AssertionError("the outline stayed: a line on " + Math.round(line * 100) + "% of the rim");
            });
            h.look.step("without-the-faint-tick-the-hidden-part-is-gone", () -> {
                h.tick(FAINT, false);
                h.aided("4-no-faint", h.sharpNow("4-no-faint"), with[1], without[1], mask, 0f, false);
            });
            h.look.step("both-ticks-are-remembered", () -> {
                h.closeDrawer();
                h.maskTab(red, 0.42f, 0.62f, false);
                if (h.ticked(OUTLINE) || h.ticked(FAINT)) throw new AssertionError("a tick came back by itself");
                h.tick(OUTLINE, true);
                h.tick(FAINT, true);
                Bitmap open = h.sharpNow("5-both-again");
                h.aided("5-both-again", open, with[1], without[1], mask, 1 / 3f, false);
                if (h.rim("5-both-again", open, mask) < 0.8) throw new AssertionError("the outline did not come back");
            });
            Bitmap[] masked = h.previews("6-drawer-closed", AT);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("drawer-closed-no-aids-" + AT[i], () -> h.masked("6-drawer-closed-" + AT[k], masked[k], with[k], without[k], mask, false));
            }
            h.look.step("the-film-has-no-aids", () -> h.filmIsThePreview(h.export(), "7-film", AT, masked));
            h.end();
        }
    }

    @Test public void aSavedHoleStaysAHole() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-mask-aids-hole")) {
            h.open(project("without", false, false));
            Bitmap without = h.preview(2000, "0-without");
            h.open(project("whole", true, false));
            Bitmap with = h.preview(2000, "1-unmasked");
            h.open(project("hole", true, true));
            RectF mask = StateWalkMaskHand.mask(50, 50, 40, 40);
            h.look.step("the-saved-hole-is-a-hole", () -> h.masked("2-hole", h.preview(2000, "2-hole"), with, without, mask, true));
            h.look.step("its-tab-says-so", () -> {
                h.maskTab(h.item("red").getId(), 0.26f, 0.38f, false);
                if (h.ticked(StateWalkMaskHand.INSIDE)) throw new AssertionError("a saved hole is shown as \"" + StateWalkMaskHand.INSIDE + "\"");
            });
            h.look.step("the-hole-shows-faintly-while-the-tab-is-open", () -> {
                Bitmap open = h.sharpNow("3-tab-open");
                h.aided("3-tab-open", open, with, without, mask, 1 / 3f, true);
            });
            h.look.step("closed-it-is-still-a-hole", () -> h.masked("4-closed", h.preview(2000, "4-closed"), with, without, mask, true));
            h.end();
        }
    }
}
