package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.looks.StateWalkShapeHand.View4;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, crop: a filmed clip cut to a square that is carried to the right, then a freer piece of that, over it a picture that
 * stands and one that moves mixed in with Multiply, after it a clip that stays whole. Only what the frame kept shows, as large as
 * fits. It stays so when the clip is turned, cut in two and shortened, undone and done again, left and opened, and in the film.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkCropTest {
    private static final long[] AT = {1600, 2200, 2800}, EARLIER = {600, 1200, 1800};
    private static final long NEXT = 4700;

    @Test public void onlyThePartKeptShows() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-crop")) {
            StateWalkShapeHand s = new StateWalkShapeHand(h);
            FaditorProject p = StateWalkShapeHand.films("crop", "B4000 A2000");
            StateWalkShapeHand.layers(p, 1500, 5500);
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
            View4 under = s.underTheFrame("square-under-the-frame");
            h.look.step("1-the-square-went-right", () -> {
                if (Math.abs(square[0] - 0.40f) > 0.04f || Math.abs((square[2] - square[0]) * 16 - (square[3] - square[1]) * 9) > 0.3f) {
                    throw new AssertionError(java.util.Arrays.toString(square));
                }
            });
            s.cropButton(R.id.crop_btn_done);
            Bitmap[] cut = h.previews("2-square", AT);
            h.look.step("2-what-was-in-the-frame", () -> s.lies("2-what-was-in-the-frame", cut[1], under.cut(square)));
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("2-square-" + AT[i], () -> s.lies("2-square-" + AT[k], cut[k], was[k].cut(square)));
            }
            h.look.step("2-the-next-clip-is-whole", () -> h.same("the next clip", h.preview(NEXT, "2-next"), next));
            h.look.step("3-one-step", () -> {
                if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps");
                h.undoTo(before);
                h.same("Undo gives the whole picture", h.preview(AT[1], "3-undone"), whole[1]);
                h.redoTo(before + 1);
                h.same("Redo the square", h.preview(AT[1], "3-redone"), cut[1]);
            });

            h.look.step("4-turned-it-keeps-its-part", () -> {
                s.choose(0);
                s.tool(R.id.tool_rotate);
                s.lies("4-turned", h.preview(AT[1], "4-turned"), was[1].cut(square).turned());
            });
            h.undoTo(before + 1);

            s.choose(0);
            h.playhead(AT[1]);
            s.openCrop();
            h.look.step("5-the-frame-is-where-it-was-left", () -> {
                float[] now = s.kept();
                for (int i = 0; i < 4; i++) if (Math.abs(now[i] - square[i]) > 0.01f) throw new AssertionError(java.util.Arrays.toString(now));
            });
            s.chip("Free");
            s.dragCrop((square[0] + square[2]) / 2, 0.99f, (square[0] + square[2]) / 2, 0.5f);
            float[] free = s.kept();
            s.underTheFrame("free-under-the-frame");
            s.cropButton(R.id.crop_btn_done);
            Bitmap[] low = h.previews("5-free", AT);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("5-free-" + AT[i], () -> s.lies("5-free-" + AT[k], low[k], was[k].cut(free)));
            }

            s.cutOffTheStart(1000);
            Bitmap[] shorter = h.previews("6-shorter", EARLIER);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("6-shorter-" + EARLIER[i], () -> h.same("6-shorter-" + EARLIER[k], shorter[k], low[k]));
            }
            int after = h.steps();
            h.look.step("7-all-undone", () -> {
                h.undoTo(before);
                h.same("everything undone", h.preview(AT[2], "7-undone"), whole[2]);
                h.redoTo(after);
                h.same("and done again", h.preview(EARLIER[2], "7-redone"), shorter[2]);
            });
            h.leaveAndReopen();
            Bitmap[] back = h.previews("8-reopened", EARLIER);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("8-reopened-" + EARLIER[i], () -> h.same("8-reopened-" + EARLIER[k], back[k], shorter[k]));
            }
            h.look.step("9-the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "9-film", EARLIER, shorter));
            h.end();
        }
    }
}