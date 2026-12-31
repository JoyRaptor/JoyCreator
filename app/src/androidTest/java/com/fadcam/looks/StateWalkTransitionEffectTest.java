package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, transitions (row 300), the shader ones: Heart Reveal from the bar's second row, made a second long. Over it a standing
 * picture and a moving one mixed in with Multiply. Part of both films shows early in it and only the new one after it. Then a cut and
 * the start thrown away, Undo and Redo, leaving and opening, and the film held against the paused preview inside the blend.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTransitionEffectTest {
    /** Film A is 4 s, so the blend lies from 3 s to 4 s; film B stands a second earlier than it did. */
    private static final long[] AT = {2500, 3200, 3300, 3800, 4500}, EARLIER = {2000, 2700, 2800, 3300, 4000};
    private static final float TOP = 0.7f;

    @Test public void heartReveal() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-transition-effect")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("transition effect", 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(p);
            Bitmap a = t.f.preview("0-film-a", 1, AT[1]), b = t.f.preview("0-film-b", 1, AT[1] + 1000), end = t.f.preview("0-film-b", 1, AT[4] + 1000);
            int before = h.steps();

            h.playhead(3900);
            t.s.tool(R.id.tool_transitions);
            h.press(h.look.wantPart("More effects", 6000));
            Look.sleep(1200);
            h.look.shot("more-effects");
            h.press(h.look.want("Heart Reveal", 6000));
            Look.sleep(1500);
            t.closeCard();
            h.look.info("put on: " + t.kinds());
            t.openCard(0);
            t.choose(R.id.transition_inspector_duration, "1 s");
            t.closeCard();
            h.look.info("a second long: " + t.kinds());
            Bitmap[] heart = t.sees("1-heart", AT);
            h.look.step("1-both-films-in-it", () -> {
                double fromA = StateWalkTitleHand.offAbove(heart[1], a, TOP), fromB = StateWalkTitleHand.offAbove(heart[1], b, TOP);
                h.look.info("at " + AT[1] + " ms it differs from film A on " + StateWalkTitleHand.pct(fromA) + ", from film B on " + StateWalkTitleHand.pct(fromB));
                if (fromA < 0.02 || fromB < 0.02) throw new AssertionError("only one film shows");
            });
            h.look.step("1-after-it-film-b", () -> {
                double off = StateWalkTitleHand.offAbove(heart[4], end, TOP);
                h.look.info("after it: differs from film B on " + StateWalkTitleHand.pct(off));
                if (off > StateWalkMaskHand.SAME) throw new AssertionError("differs on " + StateWalkTitleHand.pct(off));
            });

            t.s.cutOffTheStart(500);
            h.look.info("start gone: " + t.kinds());
            Bitmap[] done = t.sees("2-start-gone", EARLIER);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("2-as-before-" + EARLIER[i], () -> h.same("half a second earlier", done[k], heart[k]));
            }
            int after = h.steps();
            h.look.step("3-all-undone-and-done-again", () -> {
                h.undoTo(before);
                if (!t.transitions().isEmpty()) throw new AssertionError("left: " + t.kinds());
                h.same("undone", t.see(AT[1], "3-undone"), a);
                h.redoTo(after);
                h.same("done again", t.see(EARLIER[1], "3-redone"), done[1]);
            });
            h.redoTo(after);
            h.leaveAndReopen();
            h.look.info("reopened: " + t.kinds());
            t.same("4-reopened", EARLIER, t.sees("4-reopened", EARLIER), done);
            h.look.step("5-the-film-is-the-preview", () -> t.film(h.export(), "5-film", EARLIER, done));
            h.end();
        }
    }
}
