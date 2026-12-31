package com.fadcam.looks;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import cc.joycreator.fingers.FingerTime;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * What the owed phone looks share (queue 1500, 12-24): pictures, verdict lines and real touches.
 *
 * <p>One instance per group. Every step runs on its own ({@link #step}): a failed one says so and the rest still run,
 * because a phone turn is scarce. Verdict lines go to logcat under {@code OwedLook} as "PASS  ...", "FAIL  ..." or
 * "LOOK  ...: file.png"; pictures and view trees go to {@code files/avatar-emu/owed-looks/<group>/} (where the cloud emulator run already fetches from). A PASS only says the step ran
 * and the thing was found; whether it looks right is judged from the picture.</p>
 */
final class Look {
    static final String TAG = "OwedLook";

    interface Body { void run() throws Exception; }

    final File dir;
    private final String group;
    private int shots;
    private final List<String> failed = new ArrayList<>();

    Look(String group) {
        this.group = group;
        dir = new File(new File(app().getFilesDir(), "avatar-emu/owed-looks"), group);
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();
    }

    static Instrumentation ins() { return InstrumentationRegistry.getInstrumentation(); }

    static Context app() { return ins().getTargetContext(); }

    static void sleep(long ms) { SystemClock.sleep(ms); }

    static void main(Runnable r) { ins().runOnMainSync(r); }

    void say(String line) { Log.i(TAG, line); }

    void info(String text) { say("INFO  " + group + ": " + text); }

    /** How many steps failed so far, for a class that must also fail its instrument run. */
    int failures() { return failed.size(); }

    /** The FAIL lines so far: in an instrument run's message they say which steps failed (tools/cloud/known-red.txt reads them). */
    String failedLines() { return String.join("\n", failed); }

    void fail(String what, String why) {
        String line = "FAIL  " + group + " " + what + ": " + why;
        failed.add(line);
        say(line);
    }

    void step(String name, Body body) {
        // -e only <step>: one step of a class, for a phone entry with little time
        String only = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("only");
        if (only != null && !java.util.Arrays.asList(only.split(",")).contains(name)) return;
        try {
            body.run();
            say("PASS  " + group + " " + name);
        } catch (Throwable t) {
            fail(name, String.valueOf(t));
            Log.w(TAG, name, t);
            String bad = "failed-" + name.replaceAll("[^A-Za-z0-9]+", "-");
            try { shot(bad); tree(bad); } catch (Throwable ignored) { }
        }
    }

    /** The whole screen as the person sees it, saved as NN-name.png and announced as something to look at. */
    Bitmap shot(String name) throws Exception {
        Bitmap b = ins().getUiAutomation().takeScreenshot();
        if (b == null) throw new AssertionError("no screenshot");
        String file = String.format(java.util.Locale.US, "%02d-%s.png", ++shots, name);
        try (FileOutputStream o = new FileOutputStream(new File(dir, file))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        say("LOOK  " + group + " " + name + ": " + file);
        return b;
    }

    /** Every window's words and places, beside the pictures (NN-name.txt). */
    void tree(String name) throws Exception {
        StringBuilder s = new StringBuilder();
        main(() -> { for (View r : roots()) dump(r, 0, s); });
        try (PrintWriter w = new PrintWriter(new File(dir, String.format(java.util.Locale.US, "%02d-%s.txt", shots, name)))) {
            w.print(s);
        }
    }

    private static void dump(View v, int depth, StringBuilder s) {
        if (v.getVisibility() != View.VISIBLE) return;
        CharSequence t = v instanceof TextView ? ((TextView) v).getText() : null;
        CharSequence d = v.getContentDescription();
        if ((t != null && t.length() > 0) || d != null) {
            Rect r = place(v);
            for (int i = 0; i < depth; i++) s.append(' ');
            s.append(v.getClass().getSimpleName()).append(" text=").append(t).append(" desc=").append(d)
                    .append(' ').append(r.toShortString()).append('\n');
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dump(g.getChildAt(i), depth + 1, s);
        }
    }

    // ── finding ─────────────────────────────────────────────────────────

    /** The app's windows, newest last. Main thread. */
    static List<View> roots() {
        List<View> out = new ArrayList<>();
        for (View r : WindowInspector.getGlobalWindowViews()) if (r.isAttachedToWindow() && r.getVisibility() == View.VISIBLE) out.add(r);
        return out;
    }

    /** The first shown view that matches, newest window first; null when none. Main thread. */
    static View first(Predicate<View> p) {
        List<View> r = roots();
        for (int i = r.size() - 1; i >= 0; i--) {
            View hit = firstIn(r.get(i), p);
            if (hit != null) return hit;
        }
        return null;
    }

    static View firstIn(View v, Predicate<View> p) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v.isShown() && p.test(v)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = firstIn(g.getChildAt(i), p);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** Shown words or hover label equal to {@code s}, any case; waits up to {@code ms}. Throws when nothing showed. */
    View want(String s, long ms) {
        return waitFor("'" + s + "'", v -> says(v, s, true), ms);
    }

    /** Shown words or hover label containing {@code s}, any case. */
    View wantPart(String s, long ms) {
        return waitFor("words with '" + s + "'", v -> says(v, s, false), ms);
    }

    View waitFor(String what, Predicate<View> p, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        View[] hit = new View[1];
        do {
            main(() -> hit[0] = first(p));
            if (hit[0] != null) return hit[0];
            sleep(250);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError("nothing on screen for " + what);
    }

    static boolean says(View v, String s, boolean whole) {
        String want = s.toLowerCase(java.util.Locale.ROOT);
        CharSequence[] c = { v.getContentDescription(), v instanceof TextView ? ((TextView) v).getText() : null };
        for (CharSequence x : c) {
            if (x == null) continue;
            String have = x.toString().trim().toLowerCase(java.util.Locale.ROOT);
            if (whole ? have.equals(want) : have.contains(want)) return true;
        }
        return false;
    }

    static View byId(Activity a, String idName) {
        int id = a.getResources().getIdentifier(idName, "id", a.getPackageName());
        return id == 0 ? null : a.findViewById(id);
    }

    static Rect place(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }

    // ── touching (through the input system, as a finger) ────────────────

    static void touch(long downAt, int action, float x, float y) {
        send(downAt, action, x, y, true);
    }

    private static void send(long downAt, int action, float x, float y, boolean wait) {
        send(downAt, SystemClock.uptimeMillis(), action, x, y, wait);
    }

    private static void send(long downAt, long at, int action, float x, float y, boolean wait) { send(downAt, at, action, x, y, wait, null); }

    private static void send(long downAt, long at, int action, float x, float y, boolean wait, FingerTime told) {
        MotionEvent e = MotionEvent.obtain(downAt, at, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        if (told != null) told.sending(e);
        ins().getUiAutomation().injectInputEvent(e, wait);
        e.recycle();
    }

    /** 50 ms of finger by the touches' own times, not waiting for the app between them: a busy app would make a hold of it. */
    static void tapAt(float x, float y) {
        long down = SystemClock.uptimeMillis();
        send(down, down, MotionEvent.ACTION_DOWN, x, y, false);
        until(down + 50);
        long sent = SystemClock.uptimeMillis();
        send(down, down + 50, MotionEvent.ACTION_UP, x, y, true);
        FingerTime.line("Look tap", down, down + 50, down, sent, SystemClock.uptimeMillis());
    }

    private static void until(long at) {
        long left = at - SystemClock.uptimeMillis();
        if (left > 0) sleep(left);
    }

    static Rect placeNow(View v) {
        Rect[] r = new Rect[1];
        main(() -> r[0] = place(v));
        return r[0];
    }

    void tap(View v) {
        Rect r = placeNow(v);
        tapAt(r.exactCenterX(), r.exactCenterY());
        sleep(700);
    }

    /** Finger down on the middle of the view and kept there; {@code whileDown} runs before the lift (take the picture there). */
    void hold(View v, long ms, Body whileDown) throws Exception {
        Rect r = placeNow(v);
        long t = SystemClock.uptimeMillis();
        touch(t, MotionEvent.ACTION_DOWN, r.exactCenterX(), r.exactCenterY());
        try {
            sleep(ms);
            if (whileDown != null) whileDown.run();
        } finally {
            touch(t, MotionEvent.ACTION_UP, r.exactCenterX(), r.exactCenterY());
        }
    }

    /**
     * Two taps whose lifts are 130 ms apart by the touches' own times, sent without waiting for the app: on a busy machine the test
     * itself gets round to the second lift so late that the two would be over 300 ms apart, which no finger does.
     */
    static void doubleTapAt(float x, float y) {
        FingerTime told = new FingerTime("Look double tap");
        long first = SystemClock.uptimeMillis();
        for (long t = first; t <= first + 130; t += 130) {
            until(t);
            send(t, t, MotionEvent.ACTION_DOWN, x, y, false, told);
            until(t + 50);
            send(t, t + 50, MotionEvent.ACTION_UP, x, y, false, told);
        }
        told.done();
        sleep(80);
    }

    static void swipe(float x0, float y0, float x1, float y1, long ms) {
        long t = SystemClock.uptimeMillis();
        touch(t, MotionEvent.ACTION_DOWN, x0, y0);
        int n = Math.max(2, (int) (ms / 16));
        for (int i = 1; i <= n; i++) {
            sleep(ms / n);
            touch(t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n);
        }
        touch(t, MotionEvent.ACTION_UP, x1, y1);
    }

    /** Two fingers on one row, moving from {@code fromGap} px apart to {@code toGap} px apart around (cx, cy). */
    static void pinch(float cx, float cy, float fromGap, float toGap) {
        long t = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties[] p = { new MotionEvent.PointerProperties(), new MotionEvent.PointerProperties() };
        MotionEvent.PointerCoords[] c = { new MotionEvent.PointerCoords(), new MotionEvent.PointerCoords() };
        for (int i = 0; i < 2; i++) {
            p[i].id = i;
            p[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            c[i].y = cy;
            c[i].pressure = 1;
            c[i].size = 1;
        }
        c[0].x = cx - fromGap / 2;
        c[1].x = cx + fromGap / 2;
        two(t, MotionEvent.ACTION_DOWN, 1, p, c);
        two(t, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, p, c);
        for (int i = 1; i <= 24; i++) {
            float gap = fromGap + (toGap - fromGap) * i / 24f;
            c[0].x = cx - gap / 2;
            c[1].x = cx + gap / 2;
            sleep(16);
            two(t, MotionEvent.ACTION_MOVE, 2, p, c);
        }
        two(t, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, p, c);
        two(t, MotionEvent.ACTION_UP, 1, p, c);
    }

    private static void two(long t, int action, int n, MotionEvent.PointerProperties[] p, MotionEvent.PointerCoords[] c) {
        MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), action, n, p, c, 0, 0, 1, 1, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0);
        ins().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    static void back() {
        ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
        sleep(900);
    }

    // ── the app's insides ───────────────────────────────────────────────

    static Activity resumed() {
        Activity[] a = new Activity[1];
        main(() -> {
            for (Activity x : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) a[0] = x;
        });
        return a[0];
    }

    static Object get(Object o, String name) {
        try {
            for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(o);
                } catch (NoSuchFieldException ignored) { }
            }
            throw new AssertionError("no field " + name);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    /** Calls a method by name and argument count, on the main thread. */
    static Object call(Object o, String name, Object... args) {
        Object[] out = new Object[1];
        Throwable[] err = new Throwable[1];
        main(() -> {
            try {
                for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
                    for (Method m : c.getDeclaredMethods()) {
                        if (!m.getName().equals(name) || m.getParameterTypes().length != args.length) continue;
                        m.setAccessible(true);
                        out[0] = m.invoke(o, args);
                        return;
                    }
                }
                err[0] = new AssertionError("no method " + name);
            } catch (Throwable t) {
                err[0] = t.getCause() != null ? t.getCause() : t;
            }
        });
        if (err[0] != null) throw new AssertionError(name + ": " + err[0], err[0]);
        return out[0];
    }
}
