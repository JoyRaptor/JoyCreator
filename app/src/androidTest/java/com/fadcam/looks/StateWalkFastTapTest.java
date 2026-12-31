package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, a tap on a sped-up clip: the film's first clip at twice and at half its speed, looped as well, is touched near its
 * start, in its middle, and in its second half, with a picture over it that stands and one that moves. The playhead goes where the
 * finger was, and the picture is the frame of that moment, as it is in the film.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFastTapTest {
    private final List<Long> touched = new ArrayList<>();
    private final List<Bitmap> shown = new ArrayList<>();

    /** Touched at these shares of its bar; once from before the place and once from after it. */
    private void taps(StateWalkShapeHand s, String name, int clip, double slack, double... shares) {
        for (double share : shares) for (int from = 1; from >= -1; from -= 2) tap(s, name, clip, slack, share, from);
    }

    private void tap(StateWalkShapeHand s, String name, int clip, double slack, double share, int side) {
        String what = name + "-" + Math.round(share * 100) + (side > 0 ? "" : "-from-after");
        s.h.look.step(what, () -> {
            double all = StateWalkShapeHand.length(s.timeline().getClip(clip)), at = s.tapBar(clip, share * all, side * 350);
            long head = s.head();
            s.h.look.info(what + ": touched " + Math.round(at) + " ms, the playhead is at " + head);
            Bitmap b = s.settled(s.now(what), what, head, slack);
            if (Math.abs(head - at) > 40) throw new AssertionError("touched " + Math.round(at) + " ms, the playhead went to " + head);
            s.isDue(what, b, head, slack);
            if (side > 0) { touched.add(head); shown.add(b); }
        });
    }

    /** No clip is chosen: a tap in the middle of a chosen one lets it go. */
    private static void putDown(StateWalkShapeHand s, int clip) {
        for (int go = 0; go < 2 && s.picked() >= 0; go++) s.tapBar(clip, StateWalkShapeHand.length(s.timeline().getClip(clip)) / 2, 300);
        if (s.picked() >= 0) throw new AssertionError("clip " + s.picked() + " stays chosen");
    }

    @Test public void thePictureIsWhereTheFingerWas() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-fast-tap")) {
            StateWalkShapeHand s = new StateWalkShapeHand(h);
            FaditorProject p = StateWalkShapeHand.films("fast tap", "A4000 B3000");
            StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.3f, 0.88f, 0.2f, 1, 0, 7000);
            StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.2f, 0.7f, 0.1f, 9, 0, 7000), StateWalkMaskHand.X, 0.2f, 0.8f);
            h.open(p);
            taps(s, "1-as-filmed", 0, 1.5, 0.3, 0.7);
            int before = h.steps();

            s.choose(0);
            s.speed(0, "2x", 2f);
            Look.sleep(3000);
            taps(s, "2-twice", 0, 2.5, 0.3, 0.5, 0.6, 0.75);
            // near its ends a chosen clip has its handles, so there it is touched while it is not chosen
            for (double share : new double[]{0.1, 0.2, 0.9}) {
                putDown(s, 0);
                tap(s, "2-twice-not-chosen", 0, 2.5, share, 1);
            }
            taps(s, "2-the-clip-after", 1, 1.5, 0.3, 0.8);
            s.choose(0);
            s.loop(R.id.loop_mode_normal, R.id.loop_extend_end, R.id.loop_extend_end);
            touched.clear();
            shown.clear();
            taps(s, "3-twice-and-looped", 0, 2.5, 0.15, 0.3, 0.5, 0.7, 0.9);
            int after = h.steps();

            h.look.step("4-undone", () -> {
                h.undoTo(before);
                taps(s, "4-undone", 0, 1.5, 0.7);
                h.redoTo(after);
            });
            h.redoTo(after);
            h.leaveAndReopen();
            touched.clear();
            shown.clear();
            taps(s, "5-reopened", 0, 2.5, 0.3, 0.7, 0.9);
            taps(s, "5-reopened-after", 1, 1.5, 0.5);
            h.letGo();
            h.look.step("6-the-film-is-what-was-touched", () -> {
                long[] at = new long[touched.size()];
                for (int i = 0; i < at.length; i++) at[i] = touched.get(i);
                h.filmIsThePreview(h.export(), "6-film", at, shown.toArray(new Bitmap[0]));
            });

            s.choose(0);
            s.loop(R.id.loop_mode_off);
            s.choose(0);
            s.speed(0, "0.5x", 0.5f);
            Look.sleep(3000);
            Clip c = s.timeline().getClip(0);
            h.look.info("slowed: " + s.told() + ", mode " + c.getLoopMode());
            taps(s, "7-half", 0, 1.5, 0.2, 0.5, 0.8);
            h.end();
        }
    }
}