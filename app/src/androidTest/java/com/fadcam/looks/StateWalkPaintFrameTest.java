package com.fadcam.looks;

import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.joybrush.android.JoyBrushActivity;

/**
 * STU-w-paintframe: Add, Add image, "Paint on this frame in JoyBrush". A red picture slides over a blue film. A few strokes across the
 * middle of the frame, then home: by Android's Back, or by the button at the top left, which says where it leads. Only the strokes
 * come back: the red picture goes on moving under them, in the preview and in the film. One Undo takes them away. Where nothing was
 * painted, nothing comes back.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPaintFrameTest {
    /** The strokes lie in this part of the film's height; the red picture slides above it. */
    private static final float TOP = 0.38f, BOTTOM = 0.66f;
    private static final long FRAME = 500, LATER = 3000;

    @Before public void onlyWhereNobodyDraws() {
        assumeTrue("SKIPPED: it makes drawings in JoyBrush, so it runs on the emulator only",
                android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish"));
    }

    private static FaditorProject slidingRed(String name) throws Exception {
        FaditorProject p = StateWalkMaskHand.film(name, 6000);
        TextOverlayItem red = StateWalkMaskHand.picture(p, "red", StateWalkMaskHand.RED, 0.2f, 0.18f, 0.2f, 1, 0, 6000);
        StateWalkMaskHand.slides(red, StateWalkMaskHand.X, 0.2f, 0.8f);
        return p;
    }

    private static int pictures(StateWalkMaskHand h) {
        int n = 0;
        for (TextOverlayItem o : h.project().getTimeline().getTextOverlays()) if (o.isImage()) n++;
        return n;
    }

    /** From Studio's own Add to the frame lying open in JoyBrush. */
    private static JoyBrushActivity toJoyBrush(StateWalkMaskHand h) throws Exception {
        h.letGo();
        h.playhead(FRAME);
        h.tool("Add");
        h.press(h.look.want("Add image", 6000));
        Look.sleep(1200);
        h.press(h.look.want("Paint on this frame in JoyBrush", 6000));
        Activity in = null;
        for (int i = 0; i < 240 && !(in instanceof JoyBrushActivity); i++) { Look.sleep(500); in = Look.resumed(); }
        if (!(in instanceof JoyBrushActivity)) throw new AssertionError("JoyBrush did not open, " + in + " is in front");
        View page = (View) Look.get(in, "canvas");
        for (int i = 0; i < 120 && Look.call(page, "getBoardDocument") == null; i++) Look.sleep(500);
        if (Look.call(page, "getBoardDocument") == null) throw new AssertionError("JoyBrush did not open the frame");
        Look.sleep(6000);
        h.look.shot("in-joybrush");
        return (JoyBrushActivity) in;
    }

    /** Five strokes across the middle of the page, close under one another. */
    private static void paint(StateWalkMaskHand h, JoyBrushActivity jb) throws Exception {
        Rect at = Look.placeNow((View) Look.get(jb, "canvas"));
        for (int i = -2; i <= 2; i++) {
            float y = at.exactCenterY() + i * at.width() * 0.012f;
            Look.swipe(at.left + at.width() * 0.3f, y, at.left + at.width() * 0.7f, y + 6, 500);
            Look.sleep(1500);
        }
        Look.sleep(4000);
        h.look.shot("painted");
    }

    private static void inStudio(StateWalkMaskHand h, String how) throws Exception {
        Activity in = null;
        for (int i = 0; i < 180 && !(in instanceof FaditorEditorActivity); i++) { Look.sleep(500); in = Look.resumed(); }
        h.look.shot("after-" + how.replace(' ', '-'));
        if (in != h.a) throw new AssertionError(how + " leads to " + in + ", not to the Studio screen it came from");
        Look.sleep(4000);
    }

    /** Against the same moment without the painting: changed where the strokes are, and nowhere else. */
    private static void onlyPaint(StateWalkMaskHand h, String name, Bitmap without, Bitmap with) {
        int in = 0, out = 0;
        for (int y = 0; y < StateWalkMaskHand.H; y++) for (int x = 0; x < StateWalkMaskHand.W; x++) {
            int a = without.getPixel(x, y), b = with.getPixel(x, y);
            int d = Math.max(Math.abs(Color.red(a) - Color.red(b)), Math.max(Math.abs(Color.green(a) - Color.green(b)), Math.abs(Color.blue(a) - Color.blue(b))));
            if (d <= StateWalkMaskHand.LEVELS) continue;
            float fx = x / (float) StateWalkMaskHand.W, fy = y / (float) StateWalkMaskHand.H;
            if (fy > TOP && fy < BOTTOM && fx > 0.2f && fx < 0.8f) in++; else out++;
        }
        String line = name + ": " + in + " points changed where the strokes are, " + out + " elsewhere";
        h.look.info(line);
        if (in < 60) throw new AssertionError("the strokes are not seen. " + line);
        if (out > 40) throw new AssertionError("more than the paint came back. " + line);
    }

    /** The painting is back: one picture more, one step; seen alone over the moving film, here and in the film. */
    private static void paintAlone(StateWalkMaskHand h, int steps, Bitmap[] before, boolean film) throws Exception {
        for (int i = 0; i < 60 && pictures(h) == 1; i++) Look.sleep(500);
        if (pictures(h) != 2) throw new AssertionError("the painting did not come back: " + pictures(h) + " pictures over the film, not 2");
        if (h.steps() != steps + 1) throw new AssertionError("it made " + (h.steps() - steps) + " Undo steps, not one");
        Bitmap[] with = h.previews("painted", FRAME, LATER);
        h.look.step("the-frame-it-was-painted-on", () -> onlyPaint(h, "at " + FRAME, before[0], with[0]));
        h.look.step("later-the-film-has-moved-on", () -> onlyPaint(h, "at " + LATER, before[1], with[1]));
        if (film) h.look.step("in-the-film", () -> h.filmIsThePreview(h.export(), "painted", new long[]{FRAME, LATER}, with));
        h.look.step("undo-and-redo", () -> {
            h.undoTo(steps);
            if (pictures(h) != 1) throw new AssertionError("Undo left the painting there");
            h.same("after Undo", h.preview(LATER, "undone"), before[1]);
            h.redoTo(steps + 1);
            if (pictures(h) != 2) throw new AssertionError("Redo did not bring the painting back");
        });
    }

    @Test public void backBringsThePaint() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paintframe-back")) {
            h.open(slidingRed("paint frame back"));
            Bitmap[] before = h.previews("before", FRAME, LATER);
            int steps = h.steps();
            paint(h, toJoyBrush(h));
            Look.back();
            inStudio(h, "Back");
            paintAlone(h, steps, before, true);
            h.end();
        }
    }

    @Test public void theButtonSaysWhereItLeads() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paintframe-button")) {
            h.open(slidingRed("paint frame button"));
            Bitmap[] before = h.previews("before", FRAME, LATER);
            int steps = h.steps();
            JoyBrushActivity jb = toJoyBrush(h);
            paint(h, jb);
            // the button itself, not the note that names it when the frame opens
            h.look.tap(h.look.waitFor("a button Back to Studio", v -> v.hasOnClickListeners() && Look.says(v, "Back to Studio", false), 6000));
            inStudio(h, "the button");
            paintAlone(h, steps, before, false);
            h.end();
        }
    }

    @Test public void nothingPaintedNothingComes() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paintframe-none")) {
            h.open(slidingRed("paint frame none"));
            int steps = h.steps();
            toJoyBrush(h);
            Look.back();
            inStudio(h, "Back");
            if (pictures(h) != 1 || h.steps() != steps) throw new AssertionError("nothing was painted, yet there are " + pictures(h) + " pictures and " + (h.steps() - steps) + " new steps");
            h.end();
        }
    }
}
