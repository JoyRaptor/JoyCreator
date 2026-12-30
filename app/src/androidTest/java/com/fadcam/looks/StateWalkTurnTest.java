package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.looks.StateWalkShapeHand.View4;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, flip and rotate: a filmed clip mirrored left to right and top to bottom, turned by a quarter and by a half, mirrored
 * while it lies on its side, and cropped so; over it a picture that stands and one that moves mixed in with Multiply, after it a clip
 * that stays as it was filmed. Each tap does to the picture what it says of the picture seen; Undo takes one tap back; it lives
 * through a cut and a shorter clip, leaving and opening, and the film is the preview.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTurnTest {
    private static final long[] AT = {1600, 2200, 2800}, EARLIER = {600, 1200, 1800};
    private static final long NEXT = 4700;

    private StateWalkMaskHand h;
    private StateWalkShapeHand s;
    private View4[] was;

    private void flip(String way) {
        s.choose(0);
        s.tool(R.id.tool_flip);
        h.press(h.look.want(way, 6000));
        Look.sleep(1200);
    }

    private void turn() {
        s.choose(0);
        s.tool(R.id.tool_rotate);
    }

    private Bitmap[] lie(String name, java.util.function.UnaryOperator<View4> how) throws Exception {
        Bitmap[] b = h.previews(name, AT);
        for (int i = 0; i < AT.length; i++) {
            int k = i;
            h.look.step(name + "-" + AT[i], () -> s.lies(name + "-" + AT[k], b[k], how.apply(was[k])));
        }
        return b;
    }

    @Test public void mirroredAndTurned() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-turn")) {
            h = hand;
            s = new StateWalkShapeHand(h);
            FaditorProject p = StateWalkShapeHand.films("turn", "B4000 A2000");
            StateWalkShapeHand.layers(p, 1500, 5500);
            h.open(p);
            Bitmap[] whole = s.previews("0-filmed", 1.5, AT);
            Bitmap next = h.preview(NEXT, "0-next");
            was = new View4[AT.length];
            for (int i = 0; i < AT.length; i++) was[i] = new View4(StateWalkShapeHand.blue(whole[i]), 16, 9);
            int before = h.steps();

            flip("Flip horizontal");
            Bitmap[] mirrored = lie("1-flip-horizontal", View4::leftRight);
            flip("Flip vertical");
            lie("2-flip-both", v -> v.leftRight().upsideDown());
            h.look.step("3-undo-takes-one-tap-back", () -> {
                if (h.steps() != before + 2) throw new AssertionError((h.steps() - before) + " steps");
                h.undoTo(before + 1);
                h.same("one flip undone", h.preview(AT[1], "3-one-undone"), mirrored[1]);
                h.undoTo(before);
                h.same("both undone", h.preview(AT[1], "3-both-undone"), whole[1]);
            });
            h.undoTo(before);

            turn();
            Bitmap[] side = lie("4-quarter", View4::turned);
            h.look.step("4-the-next-clip-is-as-filmed", () -> h.same("the next clip", h.preview(NEXT, "4-next"), next));
            flip("Flip horizontal");
            lie("5-on-its-side-flip-horizontal", v -> v.turned().leftRight());
            h.undoTo(before + 1);
            flip("Flip vertical");
            lie("5-on-its-side-flip-vertical", v -> v.turned().upsideDown());
            h.undoTo(before + 1);
            h.look.step("5-the-flips-undone", () -> h.same("on its side again", h.preview(AT[1], "5-undone"), side[1]));
            turn();
            lie("6-half", v -> v.turned().turned());
            h.undoTo(before);

            // Mirrored, then turned, then cut to a square: this one is shortened, left, opened and made into a film.
            flip("Flip horizontal");
            turn();
            lie("7-mirrored-then-turned", v -> v.leftRight().turned());
            s.choose(0);
            h.playhead(AT[1]);
            s.openCrop();
            View4 whole2 = s.underTheFrame("the-frame-on-a-turned-clip");
            h.look.step("7-the-frame-lies-on-the-picture", () -> {
                android.graphics.RectF is = whole2.block, want = was[1].leftRight().turned().block;
                String line = "in the frame the block is at " + StateWalkShapeHand.said(is) + ", should be " + StateWalkShapeHand.said(want);
                h.look.info(line);
                if (Math.abs(is.left - want.left) > 0.04f || Math.abs(is.top - want.top) > 0.04f) throw new AssertionError(line);
            });
            s.chip("1:1");
            float[] first = s.kept();
            float middle = whole2.block.centerY();
            s.dragCrop(0.5f, (first[1] + first[3]) / 2, 0.5f, middle);
            float[] kept = s.kept();
            s.underTheFrame("the-square-on-a-turned-clip");
            s.cropButton(R.id.crop_btn_done);
            Bitmap[] cut = h.previews("8-cropped", AT);
            h.look.step("8-what-was-in-the-frame", () -> s.lies("8-what-was-in-the-frame", cut[1], whole2.cut(kept)));

            s.cutOffTheStart(1000);
            Bitmap[] shorter = h.previews("9-shorter", EARLIER);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("9-shorter-" + EARLIER[i], () -> h.same("9-shorter-" + EARLIER[k], shorter[k], cut[k]));
            }
            int after = h.steps();
            h.look.step("10-all-undone", () -> {
                h.undoTo(before);
                h.same("everything undone", h.preview(AT[2], "10-undone"), whole[2]);
                h.redoTo(after);
                h.same("and done again", h.preview(EARLIER[2], "10-redone"), shorter[2]);
            });
            h.leaveAndReopen();
            h.look.step("11-reopened", () -> h.same("reopened", h.preview(EARLIER[1], "11-reopened"), shorter[1]));
            h.look.step("12-the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "12-film", EARLIER, shorter));
            h.end();
        }
    }
}