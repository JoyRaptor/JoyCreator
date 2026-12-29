package com.fadcam.looks;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.Random;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * JoyBrush used for long on a real phone: a lecture (page after page of pen writing, the page moved and zoomed, Undo,
 * leaving and coming back) and a big photo collage. Every leave is followed by a look that the drawing is the same.
 * The lecture can be split over several entries: -e lecture-minutes N draws for N minutes onto the one TEST drawing
 * "TEST lecture jbchecks", and -e last true deletes it at the end.
 */
@RunWith(AndroidJUnit4.class)
public class JbLongLooksTest {

    private static final String LECTURE = "TEST lecture jbchecks";

    private final Look look = new Look("long");
    private Activity room;
    private View canvas;
    private Rect r;
    private final Random random = new Random(7);

    @Test
    public void lecture() throws Exception {
        look.step("lecture", () -> {
            Bundle args = InstrumentationRegistry.getArguments();
            long minutes = Long.parseLong(args.getString("lecture-minutes", "8"));
            boolean last = "true".equals(args.getString("last"));
            String before = DrawingLibrary.lastOpened(Look.app());
            String file = null;
            for (DrawingLibrary.Drawing d : DrawingLibrary.list(Look.app())) if (d.name.equals(LECTURE)) file = d.file;
            if (file == null) {
                file = DrawingLibrary.create(Look.app());
                if (file == null || !DrawingLibrary.rename(Look.app(), file, LECTURE)) throw new AssertionError("no TEST drawing");
            }
            try {
                open(file);
                look.shot("lecture-start");
                long end = SystemClock.uptimeMillis() + minutes * 60_000;
                int page = 0;
                while (SystemClock.uptimeMillis() < end) {
                    page++;
                    writePage();
                    if (page % 3 == 0) {
                        undoAndRedo(page);
                        zoomOutAndBack(page);
                        leaveAndComeBack(file, "page-" + page);
                    }
                    // the next page is beside this one: two fingers carry the page along
                    pan(-r.width() * .8f, 0);
                    if (page % 4 == 0) pan(r.width() * .8f * 4, -r.height() * .7f);
                    look.info("page " + page + " done");
                }
                look.info("wrote " + page + " pages in " + minutes + " min");
                Look.pinch(r.exactCenterX(), r.exactCenterY(), r.width() * .7f, r.width() * .12f);
                Look.sleep(3000);
                look.shot("lecture-whole");
                leaveAndComeBack(file, "end");
            } finally {
                close();
                if (last) {
                    String why = DrawingLibrary.delete(Look.app(), file);
                    if (why != null) look.info("TEST drawing left in the list: " + why);
                }
                if (before != null) DrawingLibrary.fileToOpen(Look.app(), DrawingLibrary.openIntent(Look.app(), before));
            }
        });
    }

    @Test
    public void collage() throws Exception {
        look.step("collage", () -> {
            String before = DrawingLibrary.lastOpened(Look.app());
            String file = DrawingLibrary.create(Look.app());
            if (file == null) throw new AssertionError("no new drawing");
            File[] photos = new File[10];
            try {
                if (!DrawingLibrary.rename(Look.app(), file, "TEST collage " + System.currentTimeMillis()))
                    throw new AssertionError("could not name it TEST");
                open(file);
                for (int i = 0; i < photos.length; i++) {
                    photos[i] = photo(i);
                    long began = SystemClock.uptimeMillis();
                    Look.call(room, "importPictures", Collections.singletonList(Uri.fromFile(photos[i])), 0, null);
                    View tick = look.wantPart("Done: let go of the selection", 60_000);
                    look.info("photo " + (i + 1) + " on the page after " + (SystemClock.uptimeMillis() - began) + " ms");
                    // carried to its own corner of the page by the body of the box
                    float tx = r.left + r.width() * (.28f + .44f * (i % 2)), ty = r.top + r.height() * (.2f + .12f * (i % 5));
                    penLine(r.exactCenterX(), r.exactCenterY(), tx, ty, false);
                    Look.sleep(1500);
                    if (i == 0) look.shot("collage-1-carried");   // where Done sits before it is tapped
                    look.tap(tick);
                    Look.sleep(2500);
                    if (i == 0 || i == 4 || i == 9) look.shot("collage-" + (i + 1) + "-photos");
                }
                // the brush is back: a pen line over the pictures paints
                Bitmap was = page();
                penLine(r.left + r.width() * .15f, r.top + r.height() * .75f, r.left + r.width() * .85f,
                        r.top + r.height() * .8f, true);
                Look.sleep(2500);
                if (differs(was, page()) < 500) throw new AssertionError("the pen line after the photos did not show");
                look.shot("collage-painted-over");
                zoomOutAndBack(0);
                undoAndRedo(0);
                leaveAndComeBack(file, "collage");
                look.shot("collage-reopened");
                memory();
            } finally {
                close();
                for (File f : photos) if (f != null) f.delete();
                String why = DrawingLibrary.delete(Look.app(), file);
                if (why != null) look.info("TEST drawing left in the list: " + why);
                if (before != null) DrawingLibrary.fileToOpen(Look.app(), DrawingLibrary.openIntent(Look.app(), before));
            }
        });
    }

    /** A photo's size (4000 x 3000), its own colour and number so the pictures can be told apart. */
    private File photo(int i) throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST_collage_" + i + ".jpg");
        Bitmap b = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.HSVToColor(new float[] {i * 36f, .65f, .75f}));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Random noise = new Random(i);
        for (int k = 0; k < 4000; k++) {
            p.setColor(Color.HSVToColor(new float[] {noise.nextFloat() * 360, .5f, 1}));
            c.drawCircle(noise.nextInt(4000), noise.nextInt(3000), 8 + noise.nextInt(40), p);
        }
        p.setColor(Color.WHITE);
        p.setTextSize(1400);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(String.valueOf(i + 1), 2000, 2000, p);
        try (OutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.JPEG, 92, o);
        }
        b.recycle();
        return f;
    }

    private void open(String file) throws Exception {
        long began = SystemClock.uptimeMillis();
        Look.app().startActivity(DrawingLibrary.openIntent(Look.app(), file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        look.wantPart("Joybot — ask it", 60_000);
        Look.sleep(5000);
        room = Look.resumed();
        if (room == null || !room.getClass().getName().endsWith("JoyBrushActivity")) throw new AssertionError("not in JoyBrush");
        canvas = (View) Look.get(room, "canvas");
        r = Look.placeNow(canvas);
        look.info("opened in " + (SystemClock.uptimeMillis() - began - 5000) + " ms");
    }

    private void close() {
        Activity a = Look.resumed();
        if (a != null && a.getClass().getName().endsWith("JoyBrushActivity")) {
            Look.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            Look.sleep(3000);
            Look.main(a::finish);
            Look.sleep(3000);
        }
    }

    /** Home, reopen, and the page put where it was looked at: the same picture, or the step fails. */
    private void leaveAndComeBack(String file, String name) throws Exception {
        float[] at = where();
        lookAt(at);
        Bitmap was = page();
        close();
        open(file);
        lookAt(at);
        Bitmap now = page();
        int changed = differs(was, now);
        look.info("after coming back (" + name + "): " + changed + " of " + (was.getWidth() * was.getHeight() / 16) + " looked-at points differ");
        look.shot("came-back-" + name);
        if (changed > was.getWidth() * was.getHeight() / 16 / 200) throw new AssertionError(name + ": the drawing is not as it was left");
    }

    private float[] where() throws Exception {
        Object view = Look.call(canvas, "getView");
        return new float[] {(float) Look.call(view, "getZoom"), (float) Look.call(view, "getRotation"),
                (float) Look.call(view, "getPanX"), (float) Look.call(view, "getPanY")};
    }

    private void lookAt(float[] at) throws Exception {
        Object view = Look.call(canvas, "getView");
        Look.call(view, "setZoom", at[0]);
        Look.call(view, "setRotation", at[1]);
        Look.call(view, "setPanX", at[2]);
        Look.call(view, "setPanY", at[3]);
        Look.call(canvas, "requestRender");
        Look.sleep(2500);
    }

    /** The middle of the page, clear of the bars round it. */
    private Bitmap page() {
        Bitmap all = Look.ins().getUiAutomation().takeScreenshot();
        return Bitmap.createBitmap(all, r.width() / 5, r.height() / 8, r.width() * 3 / 5, r.height() * 5 / 8);
    }

    /** Points (every 4th each way) that differ by more than a little. */
    private static int differs(Bitmap a, Bitmap b) {
        int n = 0;
        for (int y = 0; y < a.getHeight(); y += 4) {
            for (int x = 0; x < a.getWidth(); x += 4) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                if (Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q))
                        + Math.abs(Color.blue(p) - Color.blue(q)) > 60) n++;
            }
        }
        return n;
    }

    /** Twelve rows of small writing, a heading underline and a box round something. */
    private void writePage() {
        for (int row = 0; row < 8; row++) {
            float y = r.top + r.height() * (.17f + row * .065f), x = r.left + r.width() * .2f;
            while (x < r.left + r.width() * .8f) {
                float w = r.width() * (.04f + random.nextFloat() * .07f);
                word(x, y, w);
                x += w + r.width() * .03f;
            }
        }
        penLine(r.left + r.width() * .2f, r.top + r.height() * .72f, r.left + r.width() * .7f, r.top + r.height() * .73f, true);
        Look.sleep(500);
    }

    private void word(float x, float y, float w) {
        long t = SystemClock.uptimeMillis();
        pen(t, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= 16; i++) {
            Look.sleep(8);
            pen(t, MotionEvent.ACTION_MOVE, x + w * i / 16, y + (float) Math.sin(i * 1.7) * r.height() * .008f);
        }
        pen(t, MotionEvent.ACTION_UP, x + w, y);
        Look.sleep(60);
    }

    private void penLine(float x0, float y0, float x1, float y1, boolean settle) {
        long t = SystemClock.uptimeMillis();
        pen(t, MotionEvent.ACTION_DOWN, x0, y0);
        for (int i = 1; i <= 30; i++) {
            Look.sleep(10);
            pen(t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 30, y0 + (y1 - y0) * i / 30);
        }
        pen(t, MotionEvent.ACTION_UP, x1, y1);
        if (settle) Look.sleep(500);
    }

    /** A pen event handed to the canvas itself (an injected stylus never reaches the screen on the Note 9). */
    private void pen(long downAt, int action, float screenX, float screenY) {
        int[] at = new int[2];
        Look.main(() -> canvas.getLocationOnScreen(at));
        MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
        p.id = 0;
        p.toolType = MotionEvent.TOOL_TYPE_STYLUS;
        MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
        c.x = screenX - at[0];
        c.y = screenY - at[1];
        c.pressure = .7f;
        c.size = .1f;
        MotionEvent e = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, 1,
                new MotionEvent.PointerProperties[] {p}, new MotionEvent.PointerCoords[] {c}, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_STYLUS | InputDevice.SOURCE_TOUCHSCREEN, 0);
        Look.main(() -> canvas.dispatchTouchEvent(e));
        e.recycle();
    }

    /** Two fingers together, the page follows. */
    private void pan(float dx, float dy) {
        int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(dx) / (r.width() * .5f), Math.abs(dy) / (r.height() * .3f))));
        for (int s = 0; s < steps; s++) {
            float cx = r.exactCenterX() - dx / steps / 2, cy = r.exactCenterY() - dy / steps / 2;
            MotionEvent.PointerProperties[] p = {new MotionEvent.PointerProperties(), new MotionEvent.PointerProperties()};
            MotionEvent.PointerCoords[] c = {new MotionEvent.PointerCoords(), new MotionEvent.PointerCoords()};
            for (int i = 0; i < 2; i++) {
                p[i].id = i;
                p[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
                c[i].pressure = 1;
                c[i].size = 1;
            }
            long t = SystemClock.uptimeMillis();
            place(c, cx, cy);
            two(t, MotionEvent.ACTION_DOWN, 1, p, c);
            two(t, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, p, c);
            for (int i = 1; i <= 24; i++) {
                place(c, cx + dx / steps * i / 24, cy + dy / steps * i / 24);
                Look.sleep(16);
                two(t, MotionEvent.ACTION_MOVE, 2, p, c);
            }
            two(t, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, p, c);
            two(t, MotionEvent.ACTION_UP, 1, p, c);
            Look.sleep(500);
        }
    }

    private static void place(MotionEvent.PointerCoords[] c, float x, float y) {
        c[0].x = x - 150;
        c[1].x = x + 150;
        c[0].y = c[1].y = y;
    }

    private static void two(long t, int action, int n, MotionEvent.PointerProperties[] p, MotionEvent.PointerCoords[] c) {
        MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), action, n, p, c, 0, 0, 1, 1, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0);
        Look.ins().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    private void zoomOutAndBack(int page) throws Exception {
        float[] at = where();
        Look.pinch(r.exactCenterX(), r.exactCenterY(), r.width() * .6f, r.width() * .15f);
        Look.sleep(2000);
        look.shot("zoomed-out-" + page);
        Look.pinch(r.exactCenterX(), r.exactCenterY(), r.width() * .15f, r.width() * .75f);
        Look.sleep(2000);
        look.shot("zoomed-in-" + page);
        lookAt(at);
    }

    /** Three presses of Undo take three marks back; three of Redo put exactly them back. */
    private void undoAndRedo(int page) throws Exception {
        lookAt(where());
        Bitmap all = page();
        for (int i = 0; i < 3; i++) {
            look.tap(look.wantPart("Undo (", 10_000));
            Look.sleep(1200);
        }
        Bitmap less = page();
        if (differs(all, less) == 0) throw new AssertionError("page " + page + ": Undo changed nothing on screen");
        for (int i = 0; i < 3; i++) {
            look.tap(look.wantPart("Redo", 10_000));
            Look.sleep(1200);
        }
        Look.sleep(1500);
        int left = differs(all, page());
        look.info("page " + page + ": Undo x3 then Redo x3 leaves " + left + " points different");
        if (left > 40) throw new AssertionError("page " + page + ": Redo did not put it all back");
    }

    private void memory() throws Exception {
        android.os.Debug.MemoryInfo m = new android.os.Debug.MemoryInfo();
        android.os.Debug.getMemoryInfo(m);
        look.info("memory after the collage: " + m.getTotalPss() / 1024 + " MB");
    }

    /** Android ending the app behind another and bringing it back runs the same save and restore as recreate(). */
    @Test
    public void thePlaceOnThePageComesBack() {
        look.step("place-kept", () -> {
            String before = DrawingLibrary.lastOpened(Look.app());
            String file = DrawingLibrary.create(Look.app());
            if (file == null || !DrawingLibrary.rename(Look.app(), file, "TEST place jbchecks " + System.currentTimeMillis()))
                throw new AssertionError("no TEST drawing");
            try {
                Look.app().startActivity(DrawingLibrary.openIntent(Look.app(), file).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                android.app.Activity room = loaded(null);
                Object canvas = Look.get(room, "canvas");
                Object view = Look.call(canvas, "getView");
                Look.main(() -> {
                    try {
                        Look.call(view, "setZoom", 2.5f);
                        Look.call(view, "setPanX", -340f);
                        Look.call(view, "setPanY", -910f);
                    } catch (Exception e) {
                        throw new AssertionError(e);
                    }
                });
                Look.sleep(1000);
                android.app.Activity old = room;
                Look.main(old::recreate);
                android.app.Activity again = loaded(old);
                Object after = Look.call(Look.get(again, "canvas"), "getView");
                String place = Look.call(after, "getZoom") + " at " + Look.call(after, "getPanX") + "," + Look.call(after, "getPanY");
                look.info("came back at " + place);
                if (!place.equals("2.5 at -340.0,-910.0")) throw new AssertionError("the place was lost: " + place);
            } finally {
                android.app.Activity a = Look.resumed();
                if (a != null) Look.main(a::finish);
                Look.sleep(5000);
                DrawingLibrary.delete(Look.app(), file);
                if (before != null) DrawingLibrary.fileToOpen(Look.app(), DrawingLibrary.openIntent(Look.app(), before));
            }
        });
    }

    private android.app.Activity loaded(android.app.Activity not) throws Exception {
        long end = android.os.SystemClock.uptimeMillis() + 60_000;
        while (android.os.SystemClock.uptimeMillis() < end) {
            android.app.Activity a = Look.resumed();
            if (a != null && a != not && a.getClass().getName().endsWith("JoyBrushActivity")
                    && Boolean.FALSE.equals(Look.get(a, "loadingDrawing"))) {
                Look.sleep(2500);
                return a;
            }
            Look.sleep(100);
        }
        throw new AssertionError("the drawing did not open");
    }
}
