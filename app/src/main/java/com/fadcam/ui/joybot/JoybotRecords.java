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

import cc.joycreator.joybrush.android.JoyBrushEvents;
import cc.joycreator.textlab.LookQuiet;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;

/**
 * While something is being recorded, Joybot's button says so, in every room: he is red on a black disc with a thin red
 * line round it (owner, 2027-01-02: no pill, no words, no clock). While it runs he laughs as on the record button, swells,
 * and the three lines over his head blink; paused or waiting he looks about, yellow, and blinks himself. Both are the
 * floating button's own colours and pace (FanTab, owner, 2026-12-23). It comes before anything else his disc can show, his
 * idea's glow and the plug of a connected computer, for a recording uses up the phone. A tap opens his chat as ever, where
 * Stop stands first. He moves also where Android's animations are off (owner, 2026-11-14: Joybot always animates), and rests
 * while a finger or pen is at work in JoyBrush or Studio, so a stroke never shares a frame with him. While the SCREEN is
 * recorded he stays his normal self, or he would blink in the person's film (owner, 2027-01-02); a screen reader is told,
 * and his chat offers the same.
 */
public final class JoybotRecords {
    private JoybotRecords() { }

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View, Sign> ORBS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> LEFT = new WeakHashMap<>();
    private static final Runnable LOOK = JoybotRecords::look;
    private static boolean looking, on, runs, rested;
    /** What a screen reader says of him; 0 while nothing is recorded. */
    private static int says;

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
        JoyBrushEvents.setRecording(() -> Running.now(app) == null ? null : () -> {
            Running r = Running.now(app);
            if (r != null) r.stop(app);
            soon();
        });
    }

    /** Somebody draws, or drags a film to and fro. */
    private static boolean busy() { return JoyBrushEvents.getTouching() || LookQuiet.finger(); }

    private static void find(View v) {
        if (JoybotOpen.BUTTON_TAG.equals(v.getTag())) attach(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) find(((ViewGroup) v).getChildAt(i));
    }

    /** On a page whose own record button already says it, he stays himself. Before the page is shown. */
    public static void leave(@NonNull View orb) { LEFT.put(orb, true); }

    /** {@code orb} is Joybot's button. Main thread; safe to call again. */
    public static void attach(@Nullable View orb) {
        if (orb == null || ORBS.containsKey(orb) || LEFT.containsKey(orb)) return;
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
        boolean now = r != null && r.what != Running.What.SCREEN, goes = r != null && !r.paused;
        int words = r == null ? 0 : goes ? R.string.joybot_records : R.string.joybot_records_rests;
        if (now != on || goes != runs || words != says) {
            on = now;
            runs = goes;
            says = words;
            for (Sign s : new ArrayList<>(ORBS.values())) s.tell();
        } else if (on && rested && !busy()) {              // the finger lifted: on he goes
            rested = false;
            for (Sign s : new ArrayList<>(ORBS.values())) s.goOn();
        }
        UI.removeCallbacks(LOOK);
        UI.postDelayed(LOOK, 1000L);
    }

    /** What one button wears. It holds the button weakly: the map's value must not keep its key alive. */
    private static final class Sign extends Drawable {
        /** The floating button's clock, so that the two go together where both are seen; ten steps a second, as there. */
        private static final long SWELL_MS = 2800L, BLINK_MS = 1000L, STEP_MS = 100L;
        /** Where he stands on the 360x564 canvas of his line art (JoybotView), and how much of the disc he fills: with open
         *  eyes his body, laughing also the lines over his head, which end at LINES. */
        private static final float TOP = .2074f, FOOT = .9663f, LEFT = .0417f, RIGHT = .9611f, FILL = .76f;
        private static final float LAUGH_TOP = .0691f, LAUGH_FOOT = .9433f, LINES = .195f, LAUGH_FILL = .84f;

        private final WeakReference<View> orb;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int tint;
        @Nullable private Drawable joy, laughs;

        Sign(@NonNull View v) {
            orb = new WeakReference<>(v);
            d = v.getResources().getDisplayMetrics().density;
            setBounds(0, 0, v.getWidth(), v.getHeight());
            v.addOnLayoutChangeListener((x, l, t, r, b, ol, ot, or, ob) -> setBounds(0, 0, r - l, b - t));
        }

        void goOn() {
            View v = orb.get();
            if (v != null) v.invalidate();
        }

        void tell() {
            View v = orb.get();
            if (v == null) return;
            if (on && joy == null) joy = art(v, R.drawable.joybot_neutral);
            if (on && laughs == null) laughs = art(v, R.drawable.joybot_smile);
            tint = ContextCompat.getColor(v.getContext(), runs ? R.color.s_danger : R.color.s_careful);
            if (joy != null) joy.setTint(tint);
            if (laughs != null) laughs.setTint(tint);
            ViewCompat.setStateDescription(v, says == 0 ? null : v.getContext().getString(says));
            v.invalidate();
            invalidateSelf();
        }

        @Nullable private static Drawable art(@NonNull View v, int id) {
            Drawable a = ContextCompat.getDrawable(v.getContext(), id);
            return a == null ? null : a.mutate();
        }

        @Override public void draw(@NonNull Canvas c) {
            View v = orb.get();
            if (!on || v == null) return;
            float w = getBounds().width(), h = getBounds().height(), r = Math.min(w, h) / 2f, x = w / 2f, y = h / 2f;
            if (v.getBackground() == null && !(v instanceof ViewGroup)) r = Math.min(r, 20 * d);      // a bare icon in a larger field for the finger
            if (r <= 0) return;
            boolean moves = !busy();
            long now = SystemClock.uptimeMillis();
            float swell = !moves || !runs ? 1 : .5f - .5f * (float) Math.cos(2 * Math.PI * (now % SWELL_MS) / SWELL_MS);
            boolean lit = !moves || now % BLINK_MS < BLINK_MS * 6 / 10;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            c.drawCircle(x, y, r, paint);
            float line = 1.5f * d;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(line);
            paint.setColor(tint);
            paint.setAlpha(Math.round(255 * (.45f + .55f * swell)));
            c.drawCircle(x, y, r - line / 2, paint);
            Drawable he = runs ? laughs : joy;
            if (he != null && he.getIntrinsicWidth() > 0) {
                float top = runs ? LAUGH_TOP : TOP, foot = runs ? LAUGH_FOOT : FOOT, fill = runs ? LAUGH_FILL : FILL;
                float iw = he.getIntrinsicWidth(), ih = he.getIntrinsicHeight(), bw = iw * (RIGHT - LEFT), bh = ih * (foot - top);
                float s = Math.min(2 * r * fill / bw, 2 * r * fill / bh);
                float l = x - bw * s / 2 - iw * LEFT * s, t = y - bh * s / 2 - ih * top * s;
                he.setBounds(Math.round(l), Math.round(t), Math.round(l + iw * s), Math.round(t + ih * s));
                int body = Math.round(255 * (.45f + .55f * swell)), blink = lit ? 255 : 40;
                if (runs) {
                    float neck = t + ih * LINES * s;
                    part(c, he, l, t, l + iw * s, neck, blink);
                    part(c, he, l, neck, l + iw * s, t + ih * s, body);
                } else {
                    he.setAlpha(lit ? 255 : 64);
                    he.draw(c);
                }
            }
            if (moves) v.postInvalidateDelayed(STEP_MS);
            else rested = true;
        }

        private static void part(Canvas c, Drawable a, float l, float t, float r, float b, int alpha) {
            int was = c.save();
            c.clipRect(l, t, r, b);
            a.setAlpha(alpha);
            a.draw(c);
            c.restoreToCount(was);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(@Nullable ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
