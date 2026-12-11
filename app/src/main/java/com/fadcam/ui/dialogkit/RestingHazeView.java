package com.fadcam.ui.dialogkit;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

/**
 * Draws {@link RestingHaze} behind Joybot in a pop-up: three faint wavering strands of heat rising from his seat.
 * Plain canvas strokes (no shader, blur or texture), only while he is in his seat and the pop-up is on screen, and
 * on the same frames his own view already draws (he redraws every frame), so it costs a few line strokes a frame.
 * The Note 9 cost check (frame times and a temperature log) is owed; {@link #ON} turns it off in one place if it
 * shows up there.
 */
final class RestingHazeView extends View {

    /**
     * DLG-b: keep only if cheap. One switch, so the Note 9 verdict is a one-line change. Not final only so the
     * debug dialog bench can turn it off for the A/B cost run ({@code --es haze 0}); nothing else sets it.
     */
    static boolean ON = true;

    /** The haze box inside his view: from his seat up around his rings and cone (above that his body hides it; run 48724136995). */
    private static final float TOP = 0.62f, SEAT = 0.99f;

    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] x = new float[RestingHaze.POINTS];
    private final float[] y = new float[RestingHaze.POINTS];
    private final float[] a = new float[RestingHaze.POINTS];
    private final int rgb;
    /** When he landed (uptime ms), or -1 while he is still arriving. */
    private long landedAt = -1L;

    RestingHazeView(@NonNull Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        rgb = ContextCompat.getColor(c, R.color.s_hot_core) & 0x00FFFFFF;
        core.setStyle(Paint.Style.STROKE);
        core.setStrokeCap(Paint.Cap.ROUND);
        core.setStrokeWidth(1.4f * d);
        soft.setStyle(Paint.Style.STROKE);
        soft.setStrokeCap(Paint.Cap.ROUND);
        soft.setStrokeWidth(5f * d);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** He is in his seat: the shimmer comes up from now. */
    void landed() {
        if (!ON) return;
        landedAt = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        landedAt = -1L;
        super.onDetachedFromWindow();
    }

    /** Home = his wrapper is where it rests (not mid-pop, mid-hop or flying). */
    private boolean home() {
        View host = (View) getParent();
        return host != null && Math.abs(host.getTranslationX()) < 1f && Math.abs(host.getTranslationY()) < 1f
                && Math.abs(host.getScaleX() - 1f) < .02f && Math.abs(host.getRotation()) < .5f;
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (!ON || landedAt < 0L || getWidth() == 0 || !isShown()) return;
        long now = SystemClock.uptimeMillis();
        float level = home() ? RestingHaze.level(now - landedAt) : 0f;
        if (level > 0f) {
            float w = getWidth(), h = getHeight(), top = h * TOP, span = h * (SEAT - TOP);
            for (int i = 0; i < RestingHaze.STRANDS; i++) {
                RestingHaze.strand(i, now, x, y, a);
                // one stroke per segment pair so the alpha can follow the strand (11 short lines a strand)
                for (int k = 1; k < RestingHaze.POINTS; k++) {
                    float al = (a[k - 1] + a[k]) * .5f * level;
                    if (al < .004f) continue;
                    float x0 = x[k - 1] * w, y0 = top + span * (1f - y[k - 1]);
                    float x1 = x[k] * w, y1 = top + span * (1f - y[k]);
                    soft.setColor(rgb | (Math.round(255 * al * .35f) << 24));
                    c.drawLine(x0, y0, x1, y1, soft);
                    core.setColor(rgb | (Math.round(255 * al) << 24));
                    c.drawLine(x0, y0, x1, y1, core);
                }
            }
        }
        postInvalidateOnAnimation();
    }
}
