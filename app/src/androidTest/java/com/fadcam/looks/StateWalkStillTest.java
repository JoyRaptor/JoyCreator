package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, a still: a two second clip holds its last frame for three seconds more by the Loop tool, at twice its speed as well, and
 * then holds its first frame for a second before it. A green picture moves over the clip and on over the held frame. The film under it
 * stands, the green picture does not: on the paused preview it is where it was at that moment before anything was held, and so in the film.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkStillTest {
    private static final long[] AT = {500, 2300, 3200, 4500, 5500};

    /** The green picture is where {@code was} has it, within two hundredths of the film; null is nowhere. */
    private static void greenIs(StateWalkShapeHand s, String what, Bitmap seen, RectF was) {
        RectF g = StateWalkMaskHand.where(seen, StateWalkMaskHand.GREEN);
        String line = what + ": the moving picture " + StateWalkShapeHand.said(g) + ", should be " + StateWalkShapeHand.said(was);
        s.h.look.info(line);
        if ((g == null) != (was == null) || g != null && (Math.abs(g.left - was.left) > 0.02f || Math.abs(g.right - was.right) > 0.02f)) throw new AssertionError(line);
    }

    private static RectF green(Bitmap b) { return StateWalkMaskHand.where(b, StateWalkMaskHand.GREEN); }

    private static void holds(StateWalkShapeHand s, long before, long after) {
        Clip c = s.timeline().getClip(0);
        if (c.getLoopMode() != Clip.LOOP_MODE_STILL || c.getLoopBeforeMs() != before || c.getLoopAfterMs() != after) throw new AssertionError("the clip: " + s.told());
    }

    @Test public void aStillStaysAndTheRestGoesOn() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-still")) {
            StateWalkShapeHand s = new StateWalkShapeHand(h);
            FaditorProject p = StateWalkShapeHand.films("still", "A2000 B2000");
            StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.2f, 0.88f, 0.18f, 9, 200, 3800), StateWalkMaskHand.X, 0.2f, 0.8f);
            s.ownFilms();
            h.open(p);
            Bitmap[] once = s.previews("0-once", 1.5, 500, 2300, 3200);
            long start = h.item("moving").getStartMs();
            int before = h.steps();
            s.choose(0);
            s.loop(R.id.loop_mode_still, R.id.loop_extend_end, R.id.loop_extend_end);
            holds(s, 0, 3000);
            int held = h.steps();
            Bitmap[] seen = s.previews("1-still", 1.5, AT);
            if (h.item("moving").getStartMs() != start) throw new AssertionError("the moving picture begins at " + h.item("moving").getStartMs());
            for (int i = 0; i < once.length; i++) {
                int k = i;
                h.look.step("1-the-moving-one-goes-on-" + AT[i], () -> greenIs(s, "1-still at " + AT[k], seen[k], green(once[k])));
            }
            h.look.step("1-and-ends", () -> greenIs(s, "1-still at " + AT[3], seen[3], null));
            h.look.step("2-undone", () -> {
                h.undoTo(before);
                s.previews("2-undone", 1.5, 2300);
                h.redoTo(held);
                holds(s, 0, 3000);
                h.same("done again", h.preview(AT[2], "2-redone"), seen[2]);
            });
            h.redoTo(held);

            // twice as fast: its own pass is one second now, the three seconds more stay
            s.choose(0);
            s.speed(0, "2x", 2f);
            Look.sleep(3000);
            long[] fast = {250, 1500, 2300, 3200, 4500};
            h.leaveAndReopen();
            Bitmap[] quick = s.previews("3-fast-reopened", 2.5, fast);
            h.look.step("4-the-film", () -> {
                String film = h.export();
                s.filmIsDue(film, "4-film-shows", 2.5, fast);
                h.filmIsThePreview(film, "4-film", fast, quick);
            });

            // its first frame held before it as well
            s.choose(0);
            s.loop(R.id.loop_extend_start);
            holds(s, 1000, 3000);
            long[] first = {300, 700, 1250};
            Bitmap[] early = s.previews("5-before-too", 2.5, first);
            h.look.step("6-the-film", () -> {
                String film = h.export();
                s.filmIsDue(film, "6-film-shows", 2.5, first);
                h.filmIsThePreview(film, "6-film", first, early);
            });
            s.choose(0);
            s.loop(R.id.loop_mode_off);
            h.look.step("7-off", () -> s.previews("7-off", 2.5, 500));
            h.end();
        }
    }
}
