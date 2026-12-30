package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
/**
 * STATE walk: a tap exactly on a cut shows the later clip: the picture, the chosen clip and the film agree. On a cut inside one film (with
 * a piece taken out, so that the two sides differ) and on the cut to the next film, by a tap and by going to that moment.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkCutTapTest {
    @Test public void aTapOnTheCut() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-cut-tap")) {
            StateWalkFilmHand f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("cut tap"));
            int none = h.steps();
            f.split(2000, 0);
            f.pullEnd(0, true, -800);
            f.order("cut", "AAB");
            int all = h.steps();
            long[] cuts = {Math.round(f.startOf(1)), Math.round(f.startOf(2))};
            Bitmap[] shown = new Bitmap[2];
            for (int i = 0; i < 2; i++) {
                int k = i;
                h.look.step("1-gone-to-" + (i + 1), () -> {
                    shown[k] = f.preview("1-gone-to", 1, cuts[k]);
                    later(f, "gone to the cut", k + 1);
                    f.isDue("gone to the cut", shown[k], cuts[k], 1);
                });
                h.look.step("2-tapped-" + (i + 1), () -> {
                    tapCut(h, f, k + 1, cuts[k]);
                    later(f, "tapped on the cut", k + 1);
                    h.look.shot("tapped-" + (k + 1));
                    Bitmap now = here(h, f, "2-tapped-" + (k + 1));
                    f.isDue("tapped on the cut", now, playhead(f), 1);
                });
            }
            h.look.step("3-undone-and-done-again", () -> {
                h.undoTo(none);
                f.isDue("undone", f.preview("3-undone", 1, cuts[0]), cuts[0], 1);
                h.redoTo(all);
                f.isDue("done again", f.preview("3-redone", 1, cuts[0]), cuts[0], 1);
                later(f, "done again", 1);
            });
            h.leaveAndReopen();
            h.look.step("4-reopened", () -> {
                f.isDue("reopened", f.preview("4-reopened", 1, cuts[0]), cuts[0], 1);
                later(f, "reopened", 1);
            });
            h.look.step("5-the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "5-film", cuts, shown));
            h.end();
        }
    }

    private static long playhead(StateWalkFilmHand f) {
        long[] at = {0};
        Look.main(() -> at[0] = f.strip().getPlayheadPositionMs());
        return at[0];
    }

    private static void later(StateWalkFilmHand f, String what, int clip) {
        f.h.look.info(what + ": the playhead is at " + playhead(f) + " ms, clip " + f.picked() + " is chosen");
        if (f.picked() != clip) throw new AssertionError(what + ": clip " + f.picked() + " is chosen, not the later one, " + clip);
    }

    /** The preview as it stands, the playhead left alone. */
    private static Bitmap here(StateWalkMaskHand h, StateWalkFilmHand f, String name) throws Exception {
        return h.preview(playhead(f), name);
    }

    /** From half a second before it, a finger on the first point that is the later clip's. */
    private static void tapCut(StateWalkMaskHand h, StateWalkFilmHand f, int clip, long cut) {
        h.letGo();
        h.playhead(cut - 500);
        Look.call(h.a, "selectSegment", -1);
        Look.sleep(600);
        android.graphics.RectF r = f.bar(clip);
        Look.tapAt((float) Math.ceil(r.left) + 1, r.centerY());
        Look.sleep(1500);
        long at = playhead(f);
        f.h.look.info("a finger one point past the cut at " + cut + ": the playhead is at " + at + " ms, clip " + f.picked() + " is chosen");
        if (at < cut || at > cut + 40) throw new AssertionError("a tap on the cut at " + cut + " put the playhead at " + at);
    }
}