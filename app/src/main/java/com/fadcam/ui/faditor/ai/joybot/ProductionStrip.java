package com.fadcam.ui.faditor.ai.joybot;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.Studio;

/**
 * What Joybot is at while a {@link Production} runs, in whichever room is in front: "2 of 4 · Make it a puppet" and Stop. It goes
 * along from room to room and can be pushed up or down out of the way. Main thread.
 */
final class ProductionStrip {
    private ProductionStrip() { }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    @Nullable private static Production of;
    @Nullable private static View strip;
    @Nullable private static TextView words;
    private static float lower;

    static void show(@NonNull Production p) {
        of = p;
        MAIN.removeCallbacks(FOLLOW);
        FOLLOW.run();
    }

    static void hide() {
        of = null;
        MAIN.removeCallbacks(FOLLOW);
        drop();
    }

    private static final Runnable FOLLOW = new Runnable() {
        @Override public void run() {
            if (of == null) return;
            Activity a = JoyToast.resumedActivity();
            ViewGroup host = a == null ? null : a.findViewById(android.R.id.content);
            if (host != null && (strip == null || strip.getParent() != host)) {
                drop();
                build(a, host);
            }
            if (words != null && !of.finished()) {
                String now = (of.done() + 1) + " of " + of.parts.size() + "  ·  " + of.parts.get(of.done()).words;
                if (!TextUtils.equals(words.getText(), now)) words.setText(now);
            }
            MAIN.postDelayed(this, 400);
        }
    };

    private static void drop() {
        View old = strip;
        strip = null;
        words = null;
        if (old != null && old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
    }

    private static void build(@NonNull Activity a, @NonNull ViewGroup host) {
        final float dp = a.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(a);
        row.setId(R.id.joybot_production_strip);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Math.round(14 * dp), Math.round(4 * dp), Math.round(4 * dp), Math.round(4 * dp));
        row.setBackground(pill(0xD9101013, 0x33FFFFFF, dp));
        row.setElevation(48 * dp);

        TextView t = new TextView(a);
        t.setTextColor(Studio.INK);
        t.setTextSize(13);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMaxWidth(Math.round(Math.min(260 * dp, host.getWidth() * 0.6f)));
        row.addView(t);

        TextView stop = new TextView(a);
        stop.setText(R.string.joybot_production_stop);
        stop.setTextColor(Studio.INK);
        stop.setTextSize(13);
        stop.setGravity(Gravity.CENTER);
        stop.setMinHeight(Math.round(40 * dp));
        stop.setPadding(Math.round(14 * dp), 0, Math.round(14 * dp), 0);
        stop.setBackground(pill(Color.BLACK, 0x66FFFFFF, dp));
        stop.setContentDescription(a.getString(R.string.joybot_production_stop_tip));
        TooltipCompat.setTooltipText(stop, a.getString(R.string.joybot_production_stop_tip));
        stop.setOnClickListener(v -> { if (of != null) of.stop(v.getContext()); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(Math.round(10 * dp));
        row.addView(stop, lp);

        final int slop = ViewConfiguration.get(a).getScaledTouchSlop();
        row.setOnTouchListener(new View.OnTouchListener() {
            private float from, was;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    from = e.getRawY();
                    was = v.getTranslationY();
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.abs(e.getRawY() - from) > slop) {
                    lower = Math.max(-v.getTop(), Math.min(((View) v.getParent()).getHeight() - v.getBottom(), was + e.getRawY() - from));
                    v.setTranslationY(lower);
                }
                return true;
            }
        });

        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        at.topMargin = Math.round(84 * dp);                                   // under the room's top bar
        row.setTranslationY(lower);
        host.addView(row, at);
        strip = row;
        words = t;
    }

    @NonNull
    private static GradientDrawable pill(int fill, int line, float dp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(40 * dp);
        g.setStroke(Math.max(1, Math.round(dp)), line);
        return g;
    }
}
