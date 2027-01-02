package com.fadcam.looks;

import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Timeline;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/** Clean takes five short stretches out of a screen film with its webcam ({@link WebcamWalk}), and says so where nothing follows. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkWebcamCleanTest extends WebcamWalk {
    /** The test's film has no sound to listen to: Clean is told what it would have heard, and does the rest itself. */
    private void clean() {
        List<long[]> heard = new ArrayList<>();
        long from = 0;
        for (long[] c : CUTS) { heard.add(new long[]{from, c[0]}); from = c[1]; }
        heard.add(new long[]{from, 4000});
        Look.call(h.a, "cutFilmGaps", f.timeline().getClip(0), heard, 0.5f, CUTS.length, 1000L);
    }

    @Test public void cleanTakesFive() throws Exception {
        walk("walk-webcam-clean", true, this::clean);
    }

    private static final String NOT_CUT = "The webcam beside it was not cut, so it is out of step now. Undo brings both back.";

    /** What the notice on screen says. */
    private static String notice() {
        StringBuilder b = new StringBuilder();
        Look.main(() -> words(com.fadcam.ui.dialogkit.JoyBanner.showing(), b));
        return b.toString();
    }

    private static void words(View v, StringBuilder b) {
        if (v instanceof android.widget.TextView) b.append(((android.widget.TextView) v).getText()).append(' ');
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) words(((android.view.ViewGroup) v).getChildAt(i), b);
    }

    /** Where nothing follows a cut, the webcam stays as it is, and Clean says so, once; what it says of Undo is so. */
    @Test public void cleanWhereNothingFollows() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-webcam-clean-gap")) {
            h = hand;
            f = new StateWalkFilmHand(h);
            open();
            Look.sleep(4000);
            Look.main(() -> f.timeline().setRippleMode("gap"));
            for (long m : MOMENTS) inStep("as made at " + m, h.preview(m, "0-made-" + m));
            int before = h.steps();
            clean();
            Look.sleep(700);
            String said = notice();
            h.look.shot("1-cut");
            h.look.info("the notice: " + said);
            h.look.step("1-it-says-so-once", () -> {
                int at = said.indexOf(NOT_CUT);
                if (at < 0 || said.indexOf(NOT_CUT, at + 1) >= 0) throw new AssertionError("the notice: " + said);
            });
            h.look.step("2-and-it-is-so", () -> {
                if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps");
                // A second of the film is out before this moment and none of the webcam. Both decoders may still be at work: first the film's frame, then the webcam's.
                long off = 0;
                for (int i = 0; i < 4; i++) {
                    if (i > 0) Look.sleep(2000);
                    off = apart("after the cut", f.preview("2-cut-" + i, 3, MOMENTS[2] - 1000));
                    if (Math.abs(off + 1000) <= 100) return;
                }
                throw new AssertionError("the webcam should be 1000 ms behind the film and is " + off + " ms off");
            });
            h.look.step("3-one-undo-brings-both-back", () -> {
                h.undoTo(before);
                Timeline tl = f.timeline();
                if (tl.getOverlayClips().size() != 1 || tl.findLinkedClip(tl.getClip(0)) != tl.getOverlayClips().get(0) || tl.findLinkedClip(tl.getOverlayClips().get(0)) != tl.getClip(0)) throw new AssertionError("the webcam is not one with the film again; " + f.told());
                for (long m : MOMENTS) inStep("undone, at " + m, f.preview("3-undone-" + m, 3, m));
            });
            h.look.step("4-no-webcam-no-sentence", () -> {
                Look.main(() -> { f.timeline().getClip(0).setLinkedClipId(null); f.timeline().getOverlayClips().get(0).setLinkedClipId(null); });
                clean();
                Look.sleep(700);
                String plain = notice();
                if (plain.contains("webcam") || !plain.contains("Removed")) throw new AssertionError("the notice: " + plain);
            });
            h.end();
        }
    }
}
