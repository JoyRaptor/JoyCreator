package com.fadcam.forensics.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.function.IntConsumer;

/** The day as 24 bars under one big number. A finger sliding over them chooses an hour; that one is cyan, the others grey. */
final class HoursView extends View {
    private static final int MS = 260;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] shown = new float[24], from = new float[24];
    private int[] hours = new int[24];
    private String number = "", words = "";
    private int at = -1;
    private final IntConsumer chosen;
    private ValueAnimator grow;

    HoursView(@NonNull Context c, @NonNull IntConsumer chosen) {
        super(c);
        this.chosen = chosen;
        big.setTypeface(Type.display(c, Type.EXTRA));
        big.setTextSize(sp(40));
        big.setColor(Studio.INK);
        small.setTypeface(Type.body(c, Type.MEDIUM));
        small.setTextSize(sp(12));
        setFocusable(true);
    }

    private float sp(float v) {
        return v * getResources().getDisplayMetrics().scaledDensity;
    }

    private int dp(float v) {
        return SheetKit.dp(getContext(), v);
    }

    void show(@NonNull int[] now, @NonNull String number, @NonNull String words, int at) {
        hours = now;
        this.number = number;
        this.words = words;
        this.at = at;
        int most = 1;
        for (int n : now) most = Math.max(most, n);
        System.arraycopy(shown, 0, from, 0, 24);
        float top = most;
        if (grow != null) grow.cancel();
        grow = ValueAnimator.ofFloat(0, 1).setDuration(MS);
        grow.setInterpolator(new DecelerateInterpolator());
        grow.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            for (int h = 0; h < 24; h++) shown[h] = from[h] + (hours[h] / top - from[h]) * t;
            invalidate();
        });
        grow.start();
    }

    /** What the hour is called: "2 PM", or "14" on a 24-hour phone. */
    static String name(Context c, int hour) {
        Calendar k = Calendar.getInstance();
        k.set(2001, Calendar.JANUARY, 1, hour % 24, 0, 0);
        Locale l = Locale.getDefault();
        return new SimpleDateFormat(DateFormat.getBestDateTimePattern(l, DateFormat.is24HourFormat(c) ? "Hm" : "h"), l).format(k.getTime());
    }

    private float left() {
        return dp(16);
    }

    private float wide() {
        return getWidth() - 2 * left();
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        float x = left(), y = dp(14) - big.ascent();
        canvas.drawText(number, x, y, big);
        small.setTextAlign(Paint.Align.LEFT);
        small.setColor(Studio.INK_DIM);
        canvas.drawText(words, x + big.measureText(number) + dp(8), y, small);

        float foot = getHeight() - dp(12) + small.ascent() - dp(6), top = y + dp(30), one = wide() / 24, bar = one * 0.68f;
        small.setTextAlign(Paint.Align.CENTER);
        for (int h = 0; h < 24; h++) {
            float cx = x + one * (h + 0.5f), tall = Math.max(dp(3), shown[h] * (foot - top));
            paint.setColor(h == at ? Studio.ARMED : hours[h] > 0 ? Studio.INK_FAINT : Studio.LINE);
            canvas.drawRoundRect(cx - bar / 2, foot - tall, cx + bar / 2, foot, bar * 0.3f, bar * 0.3f, paint);
            if (h % 6 == 0 && Math.abs(h - at) > 2) {
                small.setColor(Studio.INK_FAINT);
                label(canvas, name(getContext(), h), cx, getHeight() - dp(12));
            }
        }
        if (at < 0) return;
        float cx = x + one * (at + 0.5f);
        small.setColor(Studio.ARMED);
        label(canvas, name(getContext(), at), cx, getHeight() - dp(12));
        if (hours[at] > 0) {
            small.setColor(Studio.INK);
            label(canvas, String.format(Locale.getDefault(), "%d", hours[at]), cx, foot - Math.max(dp(3), shown[at] * (foot - top)) - dp(6));
        }
    }

    /** Never cut off at an edge. */
    private void label(Canvas canvas, String s, float cx, float y) {
        float half = small.measureText(s) / 2;
        canvas.drawText(s, Math.max(dp(6) + half, Math.min(getWidth() - dp(6) - half, cx)), y, small);
    }

    private void choose(int hour) {
        int h = Math.max(0, Math.min(23, hour));
        if (h == at) return;
        at = h;
        invalidate();
        chosen.accept(h);
    }

    @Override public boolean onTouchEvent(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                choose((int) ((e.getX() - left()) / (wide() / 24)));
                return true;
            case MotionEvent.ACTION_MOVE:
                choose((int) ((e.getX() - left()) / (wide() / 24)));
                return true;
            case MotionEvent.ACTION_UP:
                performClick();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    // ── keys, and a screen reader: it steps hour by hour like a slider ───────────

    @Override public boolean onKeyDown(int key, KeyEvent e) {
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) choose(at - 1);
        else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) choose(at + 1);
        else return super.onKeyDown(key, e);
        return true;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i);
        i.setClassName("android.widget.SeekBar");
        i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, Bundle more) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) choose(at + 1);
        else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) choose(at - 1);
        else return super.performAccessibilityAction(action, more);
        return true;
    }
}
