package com.fadcam.perf;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.BuildConfig;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * What a person waits for, written to the log (tag StartClock) so that a script can time it: each screen's first picture, when it
 * can be touched, and every stretch in which the main thread answered nobody. Debug builds only, and only while the file
 * {@code files/startclock} is there; put "stacks" in it to also learn what the main thread was doing in the long stretches.
 * The script is tools/cloud/emulator/start_clock.py.
 */
public final class StartClock implements Application.ActivityLifecycleCallbacks {

    private static final String TAG = "StartClock";
    /** A stretch shorter than this is not felt. */
    private static final long LONG_MS = 40;

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile long busySince;
    private volatile String busyWith = "";
    private boolean words;

    private StartClock() {}

    /** First thing in the app's onCreate. */
    public static void begin(@NonNull Application app) {
        if (!BuildConfig.DEBUG) return;
        File on = new File(app.getFilesDir(), "startclock");
        if (!on.exists()) return;
        StartClock c = new StartClock();
        // The first long stretch is the app's own start: it runs from before there is a queue to watch.
        c.busySince = SystemClock.uptimeMillis();
        c.busyWith = "Application.onCreate";
        say("process born " + (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()) + " ms ago");
        app.registerActivityLifecycleCallbacks(c);
        Looper.getMainLooper().setMessageLogging(c::onMessage);
        if (on.length() > 0) { c.words = true; c.watchStacks(); }
    }

    private static void say(String s) {
        Log.i(TAG, s);
    }

    private void onMessage(String line) {
        if (line.startsWith(">")) {
            busyWith = line;
            busySince = SystemClock.uptimeMillis();
            return;
        }
        long since = busySince;
        busySince = 0;
        if (since == 0) return;
        long took = SystemClock.uptimeMillis() - since;
        if (took >= LONG_MS) say("busy " + took + " ms " + shorten(busyWith));
    }

    private static String shorten(String what) {
        return what.replace(">>>>> Dispatching to ", "").replaceAll("@[0-9a-f]+", "").replaceAll("\\{[0-9a-f]+\\}", "");
    }

    /** Looks at the main thread every 10 ms; after each long stretch says which of our own lines it was seen in, most often first. */
    private void watchStacks() {
        Thread mainThread = Looper.getMainLooper().getThread();
        Thread t = new Thread(() -> {
            long stretch = 0;
            Map<String, Integer> seen = new HashMap<>();
            while (true) {
                long now = busySince;
                if (now != stretch) {
                    if (seen.size() > 0 && total(seen) >= 4) tell(seen);
                    seen.clear();
                    stretch = now;
                }
                if (now != 0) {
                    String where = ours(mainThread.getStackTrace());
                    Integer n = seen.get(where);
                    seen.put(where, n == null ? 1 : n + 1);
                }
                SystemClock.sleep(10);
            }
        }, "start-clock");
        t.setDaemon(true);
        t.start();
    }

    private static int total(Map<String, Integer> seen) {
        int n = 0;
        for (int v : seen.values()) n += v;
        return n;
    }

    private static void tell(Map<String, Integer> seen) {
        java.util.List<Map.Entry<String, Integer>> all = new java.util.ArrayList<>(seen.entrySet());
        all.sort((a, b) -> b.getValue() - a.getValue());
        for (int i = 0; i < Math.min(12, all.size()); i++) say("seen " + all.get(i).getValue() * 10 + " ms in " + all.get(i).getKey());
    }

    /** The innermost frame, then the four innermost of our own. */
    private static String ours(StackTraceElement[] s) {
        StringBuilder b = new StringBuilder(s.length > 0 ? s[0].getClassName() + "." + s[0].getMethodName() : "?");
        int n = 0;
        for (StackTraceElement e : s) {
            String c = e.getClassName();
            if (!c.startsWith("com.fadcam") && !c.startsWith("cc.joycreator")) continue;
            b.append(" < ").append(c.substring(c.lastIndexOf('.') + 1)).append('.').append(e.getMethodName()).append(':').append(e.getLineNumber());
            if (++n == 4) break;
        }
        return b.toString();
    }

    @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle state) {
        final String name = a.getClass().getSimpleName();
        say("created " + name + (state == null ? "" : " again"));
    }

    /** Says how long each lift of the finger waited before the app was handed it. */
    private void watchTouches(Activity a, String name) {
        final android.view.Window.Callback was = a.getWindow().getCallback();
        if (was == null) return;
        a.getWindow().setCallback((android.view.Window.Callback) java.lang.reflect.Proxy.newProxyInstance(
                StartClock.class.getClassLoader(), new Class<?>[]{android.view.Window.Callback.class}, (p, method, args) -> {
                    if ("dispatchTouchEvent".equals(method.getName()) && args[0] instanceof android.view.MotionEvent) {
                        android.view.MotionEvent e = (android.view.MotionEvent) args[0];
                        if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP)
                            say("touch " + name + " waited " + (SystemClock.uptimeMillis() - e.getEventTime()) + " ms");
                    }
                    try {
                        return method.invoke(was, args);
                    } catch (java.lang.reflect.InvocationTargetException thrown) {
                        throw thrown.getCause() == null ? thrown : thrown.getCause();
                    }
                }));
    }

    /** Every word on the screen with its top edge and how large it is drawn: a word that moves or changes size by itself is a jump. */
    private static void shows(String name, int ms, View decor) {
        StringBuilder b = new StringBuilder();
        gather(decor, 1f, b);
        say("shows " + name + " at " + ms + ": " + b);
    }

    private static void gather(View v, float scale, StringBuilder b) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0f) return;
        scale *= v.getScaleY();
        if (v instanceof android.widget.TextView && v.getWidth() > 0 && ((android.widget.TextView) v).getText().length() > 1) {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            String s = ((android.widget.TextView) v).getText().toString().replaceAll("[\\s|]+", " ");
            if (at[0] > -v.getWidth() && at[0] < v.getResources().getDisplayMetrics().widthPixels)
                b.append(s, 0, Math.min(28, s.length())).append('@').append(at[1]).append('x').append(Math.round(scale * 100)).append('|');
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) gather(g.getChildAt(i), scale, b);
        }
    }

    private final java.util.Set<Activity> started = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    @Override public void onActivityStarted(@NonNull Activity a) {   // not in onActivityCreated: that would make the window before the screen has chosen its theme
        if (!started.add(a)) return;
        final String name = a.getClass().getSimpleName();
        final View decor = a.getWindow().getDecorView();
        decor.getViewTreeObserver().addOnWindowFocusChangeListener(has -> say((has ? "touchable " : "covered ") + name));
        decor.getViewTreeObserver().addOnDrawListener(new ViewTreeObserver.OnDrawListener() {
            private boolean said;
            @Override public void onDraw() {
                if (said) return;
                said = true;
                if (words) for (int ms : new int[]{0, 300, 1000, 5000}) {      // what it says, and where, then and a little later
                    if (ms == 0) shows(name, ms, decor); else main.postDelayed(() -> shows(name, ms, decor), ms);
                }
                main.postAtFrontOfQueue(() -> say("drawn " + name));
                main.post(() -> {
                    if (decor.getViewTreeObserver().isAlive()) decor.getViewTreeObserver().removeOnDrawListener(this);
                });
            }
        });
    }
    private final java.util.Set<Activity> touched = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    @Override public void onActivityResumed(@NonNull Activity a) {
        String name = a.getClass().getSimpleName();
        say("resumed " + name);
        if (touched.add(a)) watchTouches(a, name);   // not in onActivityCreated: AppCompat puts its own callback in after that
    }
    @Override public void onActivityPaused(@NonNull Activity a) { say("paused " + a.getClass().getSimpleName()); }
    @Override public void onActivityStopped(@NonNull Activity a) {}
    @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) {}
    @Override public void onActivityDestroyed(@NonNull Activity a) {}
}
