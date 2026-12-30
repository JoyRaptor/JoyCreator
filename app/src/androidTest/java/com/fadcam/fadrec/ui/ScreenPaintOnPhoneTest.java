package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.firstOf;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.HoverRig.C;
import com.fadcam.fadrec.ui.fan.FanLook;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * FLD-f step 3: is JoyBrush's canvas worth having in the recorder's window? Measures it beside today's surface in the same run: the app
 * shows through, the first mark, how smoothly the screen and the film go on, memory given back, JoyBrush itself open below, and
 * (by name only) one take of 20 minutes. On a phone it is asked for by name, {@code -e phonePaint compare} or {@code long}; the person
 * must have allowed floating and filming beforehand. The numbers are lines "MEASURED ..." in the log; the script finds the films.
 */
@RunWith(AndroidJUnit4.class)
public class ScreenPaintOnPhoneTest {
    private static final String TAG = "ScreenPaint";
    private static final int RED = 0xFFF44336;
    private HoverRig rig;
    private SharedPreferencesManager state;
    private Boolean fanWas;
    private boolean emulator;
    private String want;
    private int marks;                       // strokes that went into today's own drawing, to be taken back
    // the pretend app below: a new colour on every refresh, so every refresh is a new picture for the film
    private boolean moving;
    private int strokes;                     // each stroke at its own height, nine of them, then round again
    private volatile int refreshes;
    private volatile long longest, last;
    private final Choreographer.FrameCallback colours = new Choreographer.FrameCallback() {
        @Override public void doFrame(long at) {
            if (!moving) return;
            if (last != 0) longest = Math.max(longest, at - last);
            last = at;
            refreshes++;
            rig.floorColour(Color.HSVToColor(new float[]{100 + refreshes % 120, 0.35f, 0.55f}));
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    @Before public void ready() {
        emulator = Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");
        String asked = InstrumentationRegistry.getArguments().getString("phonePaint");
        assumeTrue("SKIPPED: emulators, or a phone asked with phonePaint", emulator || asked != null);
        want = asked == null ? "compare" : asked;
        HoverRig r = new HoverRig();
        if (emulator) {
            shell("appops set " + r.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
            shell("appops set " + r.app.getPackageName() + " PROJECT_MEDIA allow");
            shell("pm grant " + r.app.getPackageName() + " android.permission.RECORD_AUDIO");
            sleep(2000);
        }
        assertTrue("SETUP: display over other apps is not allowed", OverlayLauncher.canDraw(r.app));
        assertTrue("SETUP: recording the screen is not allowed beforehand",
                shell("appops get " + r.app.getPackageName() + " PROJECT_MEDIA").contains("allow"));
        state = SharedPreferencesManager.getInstance(r.app);
        rig = r;
        SharedPreferences p = FanLook.prefs(rig.app);
        fanWas = p.contains(FanLook.FAN) ? p.getBoolean(FanLook.FAN, true) : null;
        p.edit().putBoolean(FanLook.FAN, true).commit();
        rig.fan = true;
        shell("input keyevent 3");
        rig.layFloor();
    }

    @After public void back() {
        ScreenCanvas.other = null;
        if (rig == null) return;
        main(() -> { moving = false; return null; });
        rig.app.stopService(new Intent(rig.app, ScreenRecordingService.class));
        try { takeBack(); } catch (Throwable t) { Log.w(TAG, "could not take the marks back", t); }
        OverlayLauncher.stop(rig.app);
        rig.liftFloor();
        SharedPreferences.Editor e = FanLook.prefs(rig.app).edit();
        if (fanWas == null) e.remove(FanLook.FAN); else e.putBoolean(FanLook.FAN, fanWas);
        e.commit();
        sleep(1500);
    }

    @Test public void besideTodays() {
        assumeTrue("SKIPPED: only when phonePaint is compare, or not given on an emulator", "compare".equals(want));
        round("today", false);
        round("joybrush", true);
        joyBrushBelow();
    }

    @Test public void twentyMinutes() {
        assumeTrue("SKIPPED: only when phonePaint is long", "long".equals(want));
        begin(true);
        rig.drawingOn();
        waitReady();
        colour();
        move(true);
        long from = startTake("long");
        long minutes = 20;
        for (int m = 1; m <= minutes; m++) {
            long until = from + m * 60_000L;
            int was = refreshes;
            longest = 0;
            long began = System.currentTimeMillis();
            for (int i = 0; System.currentTimeMillis() < until - 3000; i++) { stroke(i + m); sleep(1500); }
            // drawing put away and taken up again every fifth minute, as a person does
            if (m % 5 == 0) { putAway(); rig.drawingOn(); waitReady(); }
            sleep(Math.max(0, until - System.currentTimeMillis()));
            Log.i(TAG, "MEASURED long minute " + m + " refreshes " + (refreshes - was) * 1000 / Math.max(1, System.currentTimeMillis() - began)
                    + " a second, longest " + longest / 1_000_000 + " ms, " + memory() + ", " + heat());
            assertTrue("the take goes on", recording());
        }
        stopTake("long", from);
        assertNull(canvas().problem);
        putAway();
    }

    /** One surface, start to end. */
    private void round(String name, boolean joy) {
        begin(joy);
        String before = memory();
        rig.closeMenu();
        // the first mark after drawing is switched on, by the fastest hand there is
        rig.press(C.ANNOTATE);
        rig.closeMenu();
        Log.i(TAG, "MEASURED " + name + " first mark " + mark(0.30f) + " ms");
        if (joy) {
            waitReady();
            Log.i(TAG, "MEASURED " + name + " ready after " + canvas().readyAfterMs + " ms");
        }
        Log.i(TAG, "MEASURED " + name + " next mark " + mark(0.36f) + " ms");
        Log.i(TAG, "MEASURED " + name + " third mark " + mark(0.42f) + " ms");
        assertTrue(name + ": the app below shows between the marks", rig.colourAt(HoverRig.FLOOR, 0.5f, 0.6f));
        rig.shot("paint_" + name + "_1_marks");
        // the screen alone, then the film
        move(true);
        busy(name + " drawing", emulator ? 8000 : 20_000, true);
        long from = startTake(name);
        busy(name + " filming", emulator ? 8000 : 30_000, true);
        stopTake(name, from);
        move(false);
        main(() -> { rig.floorColour(HoverRig.FLOOR); return null; });
        String with = memory();
        sleep(500);
        Bitmap drawn = HoverRig.screen();
        rig.shot("paint_" + name + "_2_drawn");
        if (joy) putAway(); else rig.press(C.ANNOTATE);
        rig.closeMenu();
        sleep(4000);
        Log.i(TAG, "MEASURED " + name + " memory before " + before + "; drawing " + with + "; put away " + memory());
        rig.shot("paint_" + name + "_3_put_away");
        if (joy) {
            same(name + ": put away, the drawing looks the same", drawn, HoverRig.screen());
            assertNull(canvas().problem);
            rig.drawingOn();
            waitReady();
            rig.closeMenu();
            sleep(600);
            same(name + ": taken up again, the drawing looks the same", drawn, HoverRig.screen());
            // one stroke of its own: Undo takes it away, and the next Undo should reach what was drawn before drawing was put away
            HoverRig.drag(0.2f * rig.w, 0.78f * rig.h, 0.75f * rig.w, 0.78f * rig.h);
            sleep(600);
            assertTrue(name + ": a new stroke shows", rig.colourAt(RED, 0.5f, 0.78f));
            rig.press(C.UNDO);
            rig.closeMenu();
            sleep(600);
            same(name + ": Undo takes only the new stroke", drawn, HoverRig.screen());
            rig.press(C.UNDO);
            rig.closeMenu();
            sleep(600);
            Log.i(TAG, "MEASURED " + name + " Undo reaches back past putting away: " + (differ(drawn, HoverRig.screen()) > 0));
            rig.shot("paint_" + name + "_4_undone");
            putAway();
        } else takeBack();
        OverlayLauncher.stop(rig.app);
        until("the widget is gone", 10_000, () -> !AnnotationService.isRunning);
        sleep(1000);
    }

    /** JoyBrush's own room open, with its canvas also in the recorder's window over it. */
    private void joyBrushBelow() {
        rig.floorAside(true);
        rig.app.startActivity(new Intent().setClassName(rig.app, "cc.joycreator.joybrush.android.JoyBrushActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        sleep(emulator ? 25_000 : 9000);
        begin(true);
        rig.shot("paint_room_1_before");
        rig.drawingOn();
        waitReady();
        colour();
        rig.closeMenu();
        for (int i = 0; i < 4; i++) stroke(i);
        rig.shot("paint_room_2_over_it");
        putAway();
        rig.closeMenu();
        rig.shot("paint_room_3_put_away");
        assertNull(canvas().problem);
        OverlayLauncher.stop(rig.app);
        sleep(2500);
        rig.shot("paint_room_4_after");
        Log.i(TAG, "MEASURED room " + memory());
        shell("input keyevent 3");
        sleep(1000);
        rig.floorAside(false);
    }

    // ---- the steps

    private void begin(boolean joy) {
        strokes = 0;
        ScreenCanvas.other = joy ? JoyScreenCanvas::new : null;
        rig.start();
        assertEquals("the surface asked for", joy, firstOf(AnnotationView.class) instanceof JoyScreenCanvas);
    }

    private JoyScreenCanvas canvas() { return (JoyScreenCanvas) firstOf(AnnotationView.class); }

    private void waitReady() {
        until("JoyBrush is ready", emulator ? 90_000 : 20_000, () -> canvas().readyAfterMs >= 0 && main(() -> canvas().paint.getReady()));
        sleep(500);
    }

    private void putAway() {
        rig.press(C.ANNOTATE);
        until("JoyBrush lets its graphics go", 20_000, () -> main(() -> !canvas().paintUp()));
    }

    private void colour() {
        rig.press(C.RED);
        rig.closeMenu();
    }

    /** From a finger going down to its red on the screen: a short stroke in the middle, looked at until it is there. */
    private long mark(float y) {
        boolean own = !(firstOf(AnnotationView.class) instanceof JoyScreenCanvas) || !main(() -> canvas().paint.getReady());
        float x0 = 0.3f * rig.w, x1 = 0.7f * rig.w, at = y * rig.h;
        long t = SystemClock.uptimeMillis();
        HoverRig.event(t, android.view.MotionEvent.ACTION_DOWN, x0, at);
        for (int i = 1; i <= 8; i++) HoverRig.event(t, android.view.MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 10, at);
        long seen = -1;
        while (seen < 0 && SystemClock.uptimeMillis() - t < 8000) {
            Bitmap b = HoverRig.ui().takeScreenshot();
            if (b != null && HoverRig.near(b.copy(Bitmap.Config.ARGB_8888, false).getPixel((int) (0.4f * rig.w), (int) at), RED)) seen = SystemClock.uptimeMillis() - t;
        }
        HoverRig.event(t, android.view.MotionEvent.ACTION_UP, x1, at);
        if (own) marks++;
        sleep(500);
        assertTrue("a mark shows", seen >= 0);
        return seen;
    }

    private void stroke(int i) {
        boolean own = !(firstOf(AnnotationView.class) instanceof JoyScreenCanvas);
        float y = 0.46f + 0.03f * (i % 9);
        HoverRig.drag(0.2f * rig.w, y * rig.h, 0.75f * rig.w, (y + 0.05f) * rig.h);
        if (own) marks++;
    }

    private void busy(String name, long ms, boolean draw) {
        int was = refreshes;
        longest = 0;
        long t = SystemClock.uptimeMillis();
        for (int i = 0; SystemClock.uptimeMillis() - t < ms; i++) if (draw) stroke(strokes++); else sleep(500);
        Log.i(TAG, "MEASURED " + name + " refreshes " + Math.round((refreshes - was) * 10000f / (SystemClock.uptimeMillis() - t)) / 10f
                + " a second, longest " + longest / 1_000_000 + " ms, " + heat());
    }

    private void move(boolean on) {
        main(() -> {
            moving = on;
            last = 0;
            if (on) Choreographer.getInstance().postFrameCallback(colours);
            return null;
        });
        sleep(300);
    }

    private long startTake(String name) {
        long asked = System.currentTimeMillis();
        rig.press(C.RECORD);
        until("the take starts, or Android asks", 25_000, () -> recording() || questionUp());
        if (questionUp()) {
            shell("input keyevent 4");                  // closes the question; it is never answered here
            throw new AssertionError("Android asked to record the screen");
        }
        Log.i(TAG, "take " + name + " started");
        rig.closeMenu();
        return asked;
    }

    private void stopTake(String name, long asked) {
        rig.press(C.STOP);
        until("the take ends", 30_000, () -> "NONE".equals(state.getScreenRecordingState()));
        sleep(4000);
        rig.closeMenu();
        Log.i(TAG, "FILMED " + asked + " " + System.currentTimeMillis() + " " + name);     // the script takes away only what was made in here
    }

    private boolean recording() { return "IN_PROGRESS".equals(state.getScreenRecordingState()); }

    private static boolean questionUp() {
        for (String line : shell("dumpsys window windows").split("\n")) if (line.contains("Window{") && line.contains("MediaProjectionPermission")) return true;
        return false;
    }

    /** Today's surface keeps its strokes in the person's own drawing: what this test drew there is undone. */
    private void takeBack() {
        AnnotationView v = firstOf(AnnotationView.class);
        if (v == null || marks == 0) return;
        for (; marks > 0; marks--) main(() -> { if (v.getUndoCount() > 0) v.undo(); return null; });
        sleep(1000);
    }

    private static int differ(Bitmap a, Bitmap b) {
        int off = 0;
        for (int y = a.getHeight() / 5; y < a.getHeight() * 4 / 5; y += 3) for (int x = a.getWidth() / 8; x < a.getWidth() * 3 / 4; x += 3)
            if (!HoverRig.near(a.getPixel(x, y), b.getPixel(x, y))) off++;
        return off;
    }

    private static void same(String what, Bitmap a, Bitmap b) {
        int off = 0, seen = 0;
        for (int y = a.getHeight() / 5; y < a.getHeight() * 4 / 5; y += 3) for (int x = a.getWidth() / 8; x < a.getWidth() * 3 / 4; x += 3) {
            seen++;
            if (!HoverRig.near(a.getPixel(x, y), b.getPixel(x, y))) off++;
        }
        Log.i(TAG, "MEASURED " + what + ": " + off + " of " + seen + " points differ");
        assertTrue(what + ": " + off + " of " + seen, off * 1000L < seen);
    }

    private String memory() {
        ActivityManager am = (ActivityManager) rig.app.getSystemService(Context.ACTIVITY_SERVICE);
        Debug.MemoryInfo m = am.getProcessMemoryInfo(new int[]{Process.myPid()})[0];
        return "total " + kb(m, "summary.total-pss") + " MB, graphics " + kb(m, "summary.graphics") + " MB, native " + kb(m, "summary.native-heap") + " MB";
    }

    private static int kb(Debug.MemoryInfo m, String what) {
        try { return Integer.parseInt(m.getMemoryStat(what)) / 1024; } catch (Exception e) { return -1; }
    }

    private String heat() {
        Intent i = rig.app.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return (i == null ? -1 : i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -10) / 10f) + " degrees";
    }
}
