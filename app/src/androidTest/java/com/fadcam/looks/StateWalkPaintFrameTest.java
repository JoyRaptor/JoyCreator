package com.fadcam.looks;

import static org.junit.Assume.assumeTrue;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.UiAutomation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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

import java.io.File;

import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.joybrush.android.library.DrawingLibrary;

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

    private static Activity studio(StateWalkMaskHand h, String how) throws Exception {
        Activity in = null;
        for (int i = 0; i < 180 && !(in instanceof FaditorEditorActivity); i++) { Look.sleep(500); in = Look.resumed(); }
        h.look.shot("after-" + how.replace(' ', '-'));
        return in;
    }

    private static void inStudio(StateWalkMaskHand h, String how) throws Exception {
        Activity in = studio(h, how);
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

    private static JoyBrushActivity front(String when) {
        Activity in = null;
        for (int i = 0; i < 80; i++) { Look.sleep(500); in = Look.resumed(); if (in instanceof JoyBrushActivity && Look.call(Look.get(in, "canvas"), "getBoardDocument") != null) break; }
        if (!(in instanceof JoyBrushActivity)) throw new AssertionError(when + ": " + in + " is in front, not JoyBrush");
        Look.sleep(4000);
        return (JoyBrushActivity) in;
    }

    /** What the drawing's own file holds on the layer that was painted on. */
    private static boolean keptAsDrawing(File drawing) throws Exception {
        Class<?> files = Class.forName("cc.joycreator.joybrush.androidkit.io.JbArchive");   // the app's own classes cannot name JoyBrush's inner ones
        Object read = null;
        for (java.lang.reflect.Method m : files.getMethods()) {
            if (m.getName().equals("open") && m.getParameterCount() == 2) read = m.invoke(files.getField("INSTANCE").get(null), drawing, null);
        }
        Object on = ((java.util.List<?>) Look.call(Look.call(read, "getDoc"), "getLayers")).get(1), cel = ((java.util.List<?>) Look.call(on, "getCels")).get(0);
        for (String part : new String[]{"getTiles", "getSlabs", "getLooks"}) {
            Object of = Look.call(cel, part);
            if (of instanceof java.util.Map ? !((java.util.Map<?, ?>) of).isEmpty() : !((java.util.Collection<?>) of).isEmpty()) return true;
        }
        return false;
    }

    /**
     * Painted, and not sent yet: the phone is turned, the screen is built anew from what Android keeps (as after the app was ended),
     * Android's Home is pressed and the app fetched back. Nothing is lost, and Back still takes the paint to Studio. The painting also
     * stays a drawing of its own in JoyBrush.
     */
    @Test public void turnedRebuiltAndHomeLoseNothing() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paintframe-home")) {
            h.open(slidingRed("paint frame home"));
            JoyBrushActivity jb = toJoyBrush(h);
            File drawing = DrawingLibrary.fileToOpen(Look.app(), jb.getIntent());
            paint(h, jb);
            try {
                Look.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_90);
                Look.sleep(5000);
                h.look.shot("turned");
                Look.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_0);
                Look.sleep(5000);
            } finally { Look.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_UNFREEZE); }
            JoyBrushActivity turned = front("after the turn");
            Look.main(turned::recreate);
            Look.sleep(3000);
            JoyBrushActivity anew = front("built anew");
            if (anew == turned) throw new AssertionError("the screen was not built anew, so nothing can be said");
            h.look.shot("built-anew");
            Look.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            Look.sleep(8000);
            h.look.step("home-keeps-the-drawing", () -> { if (!keptAsDrawing(drawing)) throw new AssertionError("the strokes are not in the drawing's file after Home"); });
            ((ActivityManager) Look.app().getSystemService(Context.ACTIVITY_SERVICE)).getAppTasks().get(0).moveToFront();
            front("fetched back");
            h.look.shot("fetched-back");
            Look.back();
            Activity in = studio(h, "Back after all that");
            if (!(in instanceof FaditorEditorActivity)) throw new AssertionError("Back leads to " + in);
            int n = 0;
            for (int i = 0; i < 60 && n < 2; i++) {
                Look.sleep(500);
                n = 0;
                for (TextOverlayItem o : ((FaditorProject) Look.get(in, "project")).getTimeline().getTextOverlays()) if (o.isImage()) n++;
            }
            h.look.shot("in-studio");
            if (n != 2) throw new AssertionError("the painting did not come back: " + n + " pictures over the film, not 2");
            if (!keptAsDrawing(drawing)) throw new AssertionError("the painting is no drawing in JoyBrush any more");
            h.end();
        }
    }

    /** Who wants the whole frame as a picture still gets it by JoyBrush's ordinary ways out: here Share. */
    @Test public void anOrdinaryExportHasTheWholeFrame() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paintframe-whole")) {
            h.open(slidingRed("paint frame whole"));
            JoyBrushActivity jb = toJoyBrush(h);
            paint(h, jb);
            long since = System.currentTimeMillis() - 1000;
            Look.main(() -> Look.call(jb, "startSharePicture"));
            File[] png = {null};
            for (int i = 0; i < 60 && png[0] == null; i++) { Look.sleep(1000); png[0] = newest(Look.app().getCacheDir(), since); }
            if (png[0] == null) throw new AssertionError("no picture was made");
            Look.sleep(3000);
            Bitmap b = BitmapFactory.decodeFile(png[0].getPath());
            h.look.shot("shared");
            h.save(b, "the-whole-frame");
            int corner = b.getPixel(b.getWidth() / 20, b.getHeight() * 19 / 20), middle = b.getPixel(b.getWidth() / 2, b.getHeight() / 2);
            h.look.info("the picture is " + b.getWidth() + " x " + b.getHeight() + ", its corner " + Integer.toHexString(corner) + ", its middle " + Integer.toHexString(middle));
            if (Color.alpha(corner) != 255 || Color.blue(corner) < 90) throw new AssertionError("the film's blue is not in the corner: " + Integer.toHexString(corner));
            if (middle == corner) throw new AssertionError("the strokes are not in it");
            h.end();
        }
    }

    private static File newest(File in, long since) {
        File best = null;
        File[] all = in.listFiles();
        if (all != null) for (File f : all) {
            File g = f.isDirectory() ? newest(f, since) : f.getName().endsWith(".png") && f.lastModified() >= since && f.length() > 0 ? f : null;
            if (g != null && (best == null || g.lastModified() > best.lastModified())) best = g;
        }
        return best;
    }
}
