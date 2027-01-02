package com.fadcam.ui.joybot;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.fadcam.R;
import com.fadcam.ui.capture.Running;
import com.fadcam.ui.lobby.arrival.JoybotOpen;
import com.fadcam.ui.motion.Motion;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;

/**
 * While something is being recorded, Joybot's button says so, in every room: he is red on a black disc with a thin red
 * line round it, and he swells while the recording runs (owner, 2027-01-02: no pill, no words, no clock). Paused or
 * waiting, he is yellow and blinks. Both are the floating button's own colours and pace (FanTab, owner, 2026-12-23). It comes before anything else his disc can show, his idea's glow and the plug of a
 * connected computer, for a recording uses up the phone. A tap opens his chat as ever, where Stop stands first.
 */
public final class JoybotRecords {
    private JoybotRecords() { }

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View, Sign> ORBS = new WeakHashMap<>();
    private static final Runnable LOOK = JoybotRecords::look;
    private static boolean looking, on, runs;

    /** JoyBrush's button is built where the app's classes are not known: it wears his tag, and is found by it. */
    public static void install(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(@NonNull Activity a) {
                View all = a.getWindow() == null ? null : a.getWindow().getDecorView();
                if (all != null) all.post(() -> { find(all); wake(); });
            }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityPaused(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    private static void find(View v) {
        if (JoybotOpen.BUTTON_TAG.equals(v.getTag())) attach(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) find(((ViewGroup) v).getChildAt(i));
    }

    /** {@code orb} is Joybot's button. Main thread; safe to call again. */
    public static void attach(@Nullable View orb) {
        if (orb == null || ORBS.containsKey(orb)) return;
        Sign s = new Sign(orb);
        ORBS.put(orb, s);
        orb.getOverlay().add(s);
        orb.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) { wake(); }
            @Override public void onViewDetachedFromWindow(@NonNull View v) { }
        });
        s.tell();
        wake();
    }

    /** Whether {@code v} wears it now, and so shows nothing else. */
    public static boolean covers(@NonNull View v) { return on && ORBS.containsKey(v); }

    /** Something began or ended here just now: no need to wait for the next look. */
    public static void soon() { UI.post(() -> { UI.removeCallbacks(LOOK); looking = true; look(); }); }

    private static void wake() {
        if (looking) return;
        looking = true;
        UI.post(LOOK);
    }

    /** Once a second while one of his buttons can be seen; a resumed screen starts it again. */
    private static void look() {
        Context c = null;
        for (View v : new ArrayList<>(ORBS.keySet())) if (v != null && v.isAttachedToWindow() && v.getWindowVisibility() == View.VISIBLE) { c = v.getContext(); break; }
        if (c == null) { looking = false; return; }
        Running r = Running.now(c.getApplicationContext());
        boolean now = r != null, goes = now && !r.paused;
        if (now != on || goes != runs) {
            on = now;
            runs = goes;
            for (Sign s : new ArrayList<>(ORBS.values())) s.tell();
        }
        UI.removeCallbacks(LOOK);
        UI.postDelayed(LOOK, 1000L);
    }

    /** What one button wears. It holds the button weakly: the map's value must not keep its key alive. */
    private static final class Sign extends Drawable {
        /** The floating button's clock, so that the two go together where both are seen; ten steps a second, as there. */
        private static final long SWELL_MS = 2800L, BLINK_MS = 1000L, STEP_MS = 100L;
        /** His body on the 360x564 canvas of his line art (JoybotView), and how much of the disc he fills. */
        private static final float TOP = .2074f, FOOT = .9663f, LEFT = .0417f, RIGHT = .9611f, FILL = .76f;

        private final WeakReference<View> orb;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int tint;
        @Nullable private Drawable joy;

        Sign(@NonNull View v) {
            orb = new WeakReference<>(v);
            d = v.getResources().getDisplayMetrics().density;
            setBounds(0, 0, v.getWidth(), v.getHeight());
            v.addOnLayoutChangeListener((x, l, t, r, b, ol, ot, or, ob) -> setBounds(0, 0, r - l, b - t));
        }

        void tell() {
            View v = orb.get();
            if (v == null) return;
            if (on && joy == null) {
                joy = ContextCompat.getDrawable(v.getContext(), R.drawable.joybot_neutral);
                if (joy != null) joy = joy.mutate();
            }
            tint = ContextCompat.getColor(v.getContext(), runs ? R.color.s_danger : R.color.s_careful);
            if (joy != null) joy.setTint(tint);
            ViewCompat.setStateDescription(v, !on ? null : v.getContext().getString(runs ? R.string.joybot_records : R.string.joybot_records_rests));
            v.invalidate();
            invalidateSelf();
        }

        @Override public void draw(@NonNull Canvas c) {
            View v = orb.get();
            if (!on || v == null) return;
            float w = getBounds().width(), h = getBounds().height(), r = Math.min(w, h) / 2f, x = w / 2f, y = h / 2f;
            if (v.getBackground() == null && !(v instanceof ViewGroup)) r = Math.min(r, 20 * d);      // a bare icon in a larger field for the finger
            if (r <= 0) return;
            boolean moves = !Motion.reduced(v.getContext());
            long now = SystemClock.uptimeMillis();
            float swell = !moves || !runs ? 1 : .5f - .5f * (float) Math.cos(2 * Math.PI * (now % SWELL_MS) / SWELL_MS);
            boolean lit = runs || !moves || now % BLINK_MS < BLINK_MS * 6 / 10;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            c.drawCircle(x, y, r, paint);
            float line = 1.5f * d;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(line);
            paint.setColor(tint);
            paint.setAlpha(Math.round(255 * (.45f + .55f * swell)));
            c.drawCircle(x, y, r - line / 2, paint);
            if (joy != null && joy.getIntrinsicWidth() > 0) {
                float iw = joy.getIntrinsicWidth(), ih = joy.getIntrinsicHeight(), bw = iw * (RIGHT - LEFT), bh = ih * (FOOT - TOP);
                float s = Math.min(2 * r * FILL / bw, 2 * r * FILL / bh);
                float l = x - bw * s / 2 - iw * LEFT * s, t = y - bh * s / 2 - ih * TOP * s;
                joy.setBounds(Math.round(l), Math.round(t), Math.round(l + iw * s), Math.round(t + ih * s));
                joy.setAlpha(Math.round(255 * (lit ? .45f + .55f * swell : .25f)));
                joy.draw(c);
            }
            if (moves) v.postInvalidateDelayed(STEP_MS);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(@Nullable ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
