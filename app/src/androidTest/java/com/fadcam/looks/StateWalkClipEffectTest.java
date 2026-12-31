package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, effects on a filmed clip: Adjust on the strip, "Add effect", its picture, its slider, a second effect over the first. Each
 * shows at once while the film is paused, on its clip alone; each press is one Undo; the film is the preview; it is there after leaving.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkClipEffectTest {
    private static final long[] AT = {1000, 3000};
    private static final double SEEN = 0.2;

    @Test public void theEffectShowsPausedAndIsInTheFilm() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-clip-effect")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            FaditorProject p = StateWalkShapeHand.films("clip effect", "A2000 B2000");
            StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.5f, 0.88f, 0.16f, 1, 500, 3500);
            e.s.ownFilms();
            h.open(p);
            Bitmap[] plain = e.sees("0-plain", AT);
            int before = h.steps();

            e.effects(0, AT[0]);
            Bitmap bare = e.underTheDrawer("0-drawer");
            e.addEffect("Invert");
            h.look.shot("invert");
            h.look.step("1-one-step", () -> e.oneStep(before));
            Bitmap whole = e.underTheDrawer("1-invert-paused");
            h.look.step("1-it-shows-at-once", () -> e.changed("the paused picture", whole, bare, SEEN));
            int added = h.steps();
            e.pullInDrawer("Amount", 0.25f);
            h.look.shot("a-quarter");
            h.look.step("2-one-pull-is-one-step", () -> e.oneStep(added));
            h.look.step("2-the-slider-shows-at-once", () -> e.changed("the paused picture", e.underTheDrawer("2-quarter-paused"), whole, SEEN));
            h.closeDrawer();
            Bitmap[] quarter = e.sees("2-quarter", AT);
            h.look.step("2-the-next-clip-is-as-it-was", () -> h.same("the next clip", quarter[1], plain[1]));

            e.effects(0, AT[0]);
            int one = h.steps();
            e.addEffect("Duotone");
            h.look.shot("two-effects");
            h.look.step("3-one-step", () -> e.oneStep(one));
            Bitmap[] two = e.sees("3-two", AT);
            h.look.step("3-the-second-shows-over-the-first", () -> e.changed("the first clip", two[0], quarter[0], SEEN));
            h.look.step("3-the-next-clip-is-as-it-was", () -> h.same("the next clip", two[1], plain[1]));
            h.look.step("3-the-picture-over-it-is-as-it-was", () -> h.stands("the yellow picture", two[0], StateWalkMaskHand.YELLOW, 0.42f, 0.8f, 0.58f, 0.96f));
            int all = h.steps();

            h.look.step("4-undo-and-redo-show-at-once", () -> {
                h.letGo();
                h.playhead(AT[0]);
                h.undoTo(one);
                e.becomes("4-one-undone", quarter[0]);
                h.undoTo(before);
                e.becomes("4-all-undone", plain[0]);
                h.redoTo(all);
                e.becomes("4-redone", two[0]);
            });
            h.redoTo(all);
            h.look.step("5-the-film-is-the-preview", () -> e.film(h.export(), "5-film", AT, two));
            h.leaveAndReopen();
            e.same("6-reopened", AT, e.sees("6-reopened", AT), two);

            h.look.step("7-deleted-it-is-gone", () -> {
                int now = h.steps();
                e.effects(0, AT[0]);
                h.pressInDrawer(Look.app().getString(R.string.faditor_lc_fx_delete));
                Look.sleep(1200);
                e.oneStep(now);
                h.pressInDrawer(Look.app().getString(R.string.faditor_lc_fx_delete));
                Look.sleep(1200);
                e.oneStep(now + 1);
                h.same("both effects deleted", e.see(AT[0], "7-deleted"), plain[0]);
            });
            h.end();
        }
    }
}
