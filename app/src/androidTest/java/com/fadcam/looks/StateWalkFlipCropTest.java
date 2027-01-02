package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.looks.StateWalkShapeHand.View4;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, flip on a cropped clip: the crop keeps a piece that is in the middle neither across nor down, and the clip is then
 * mirrored left to right, top to bottom, and both ways while it lies on its side; over it a picture that stands and one that moves
 * mixed in with Multiply, after it a clip that stays as it was filmed. What was kept stays kept and is what is mirrored. Undo takes
 * one tap back, the crop's frame opens where the kept part is now, and it lives through a cut, leaving and opening, and the film.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFlipCropTest {
    private static final long[] AT = {1600, 2200, 2800}, EARLIER = {600, 1200, 1800};
    private static final long NEXT = 4700;

    private StateWalkMaskHand h;
    private StateWalkShapeHand s;

    private void flip(String way) {
        s.choose(0);
        s.tool(R.id.tool_flip);
        h.press(h.look.want(way, 6000));
        Look.sleep(1200);
    }

    private static void same(float[] is, float... due) {
        for (int i = 0; i < 4; i++) {
            if (Math.abs(is[i] - due[i]) > 0.01f) {
                throw new AssertionError("the frame keeps " + java.util.Arrays.toString(is) + ", should be " + java.util.Arrays.toString(due));
            }
        }
    }

    @Test public void theKeptPartIsMirrored() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-flip-crop")) {
            h = hand;
            s = new StateWalkShapeHand(h);
            FaditorProject p = StateWalkShapeHand.films("flip crop", "B4000 A2000");
            StateWalkShapeHand.layers(p, 1500, 5500);
            s.ownFilms();
            h.open(p);
            Bitmap[] whole = s.previews("0-whole", 1.5, AT);
            Bitmap next = h.preview(NEXT, "0-next");
            View4[] was = new View4[AT.length];
            for (int i = 0; i < AT.length; i++) was[i] = new View4(StateWalkShapeHand.blue(whole[i]), 16, 9);
            int before = h.steps();

            s.choose(0);
            h.playhead(AT[1]);
            s.openCrop();
            s.chip("1:1");
            s.dragCrop(0.28f, 0.5f, 0.68f, 0.5f);
            float[] square = s.kept();
            s.chip("Free");
            float middle = (square[0] + square[2]) / 2;
            s.dragCrop(middle, 0.99f, middle, 0.5f);
            float[] k = s.kept();
            s.underTheFrame("what-is-kept");
            h.look.step("1-the-kept-part-is-in-no-middle", () -> {
                if (Math.abs(k[0] + k[2] - 1) < 0.1f || Math.abs(k[1] + k[3] - 1) < 0.3f) throw new AssertionError(java.util.Arrays.toString(k));
            });
            s.cropButton(R.id.crop_btn_done);
            Bitmap[] cut = s.lie("1-cropped", AT, was, v -> v.cut(k));
            int cropped = h.steps();

            flip("Flip horizontal");
            Bitmap[] mirrored = s.lie("2-flip-horizontal", AT, was, v -> v.cut(k).leftRight());
            h.look.step("2-the-next-clip-is-as-filmed", () -> h.same("the next clip", h.preview(NEXT, "2-next"), next));
            h.look.step("3-one-step", () -> {
                if (h.steps() != cropped + 1) throw new AssertionError((h.steps() - cropped) + " steps");
                h.undoTo(cropped);
                h.same("Undo gives the kept part back", h.preview(AT[1], "3-undone"), cut[1]);
                h.redoTo(cropped + 1);
                h.same("Redo its mirror", h.preview(AT[1], "3-redone"), mirrored[1]);
            });
            flip("Flip vertical");
            s.lie("4-flip-both", AT, was, v -> v.cut(k).leftRight().upsideDown());
            flip("Flip horizontal");
            s.lie("4-flip-vertical", AT, was, v -> v.cut(k).upsideDown());
            h.undoTo(cropped);

            s.choose(0);
            s.tool(R.id.tool_rotate);
            s.lie("5-turned", AT, was, v -> v.cut(k).turned());
            flip("Flip horizontal");
            s.lie("5-on-its-side-flip-horizontal", AT, was, v -> v.cut(k).turned().leftRight());
            h.undoTo(cropped + 1);
            flip("Flip vertical");
            s.lie("5-on-its-side-flip-vertical", AT, was, v -> v.cut(k).turned().upsideDown());
            h.undoTo(cropped);

            // Mirrored left to right: this one is opened in the crop tool, shortened, left and opened, and made into a film.
            flip("Flip horizontal");
            s.choose(0);
            h.playhead(AT[1]);
            s.openCrop();
            h.look.step("6-the-frame-is-on-the-kept-part", () -> same(s.kept(), 1 - k[2], k[1], 1 - k[0], k[3]));
            s.underTheFrame("the-frame-on-a-mirrored-clip");
            s.cropButton(R.id.crop_btn_cancel);
            Bitmap[] full = s.lie("6-after-the-crop-tool", AT, was, v -> v.cut(k).leftRight());

            s.cutOffTheStart(1000);
            Bitmap[] shorter = new Bitmap[AT.length];
            for (int i = 0; i < AT.length; i++) shorter[i] = s.like(EARLIER[i], "7-shorter", full[i]);
            for (int i = 0; i < AT.length; i++) {
                int n = i;
                h.look.step("7-shorter-" + EARLIER[i], () -> h.same("7-shorter-" + EARLIER[n], shorter[n], full[n]));
            }
            int after = h.steps();
            h.look.step("8-all-undone", () -> {
                h.undoTo(before);
                h.same("everything undone", s.like(AT[2], "8-undone", whole[2]), whole[2]);
            });
            h.redoTo(after);
            h.look.step("8-done-again", () -> h.same("and done again", s.like(EARLIER[2], "8-redone", shorter[2]), shorter[2]));
            h.leaveAndReopen();
            h.look.step("9-reopened", () -> h.same("reopened", s.like(EARLIER[1], "9-reopened", shorter[1]), shorter[1]));
            h.look.step("10-the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "10-film", EARLIER, shorter));
            h.end();
        }
    }
}
