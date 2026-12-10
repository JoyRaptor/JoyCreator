package com.fadcam.gadgets;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

/**
 * The capture gadgets' shared pen (P090), drawn the VisLab way: every mark is a soft wide glow
 * under a thin bright core, in the app's own palette (studio_tokens), faint enough to sit on the
 * picture without fighting it. Greys fade, colour guides: scale ticks and numbers are pale ink,
 * only the thing that matters (the index, the bubble, the level) carries colour.
 *
 * <p>No blur filters and no bitmaps: two strokes per mark, a few updates a second.</p>
 */
final class GadgetPainter {

    /** Whole-gadget strength: faint on purpose (ambient extras stay subtle). */
    static final float STRENGTH = 0.85f;

    final int armed, live, go, careful, danger, ink, inkDim, guide;
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Line width unit in bitmap pixels, set per frame from the slot height. */
    float u = 2f;

    GadgetPainter(@NonNull Context c) {
        armed = ContextCompat.getColor(c, R.color.s_armed);
        live = ContextCompat.getColor(c, R.color.s_live);
        go = ContextCompat.getColor(c, R.color.s_go);
        careful = ContextCompat.getColor(c, R.color.s_careful);
        danger = ContextCompat.getColor(c, R.color.s_danger);
        ink = ContextCompat.getColor(c, R.color.s_ink);
        inkDim = ContextCompat.getColor(c, R.color.s_ink_dim);
        guide = ContextCompat.getColor(c, R.color.s_guide);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
        core.setStyle(Paint.Style.STROKE);
        core.setStrokeCap(Paint.Cap.ROUND);
        fill.setStyle(Paint.Style.FILL);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
    }

    /** Sets the line unit from a slot's height (about 1/60 of it). */
    void scaleTo(float slotHeight) {
        u = Math.max(1f, slotHeight / 60f);
    }

    static int alpha(int color, float a) {
        int al = Math.round(Color.alpha(color) * Math.max(0f, Math.min(1f, a)) * STRENGTH);
        return (color & 0x00FFFFFF) | (al << 24);
    }

    /** A glowing line: wide soft halo, thin bright core. {@code a} fades the whole mark. */
    void line(Canvas c, float x0, float y0, float x1, float y1, int color, float width, float a) {
        glow.setColor(alpha(color, 0.22f * a));
        glow.setStrokeWidth(width * u * 3.2f);
        c.drawLine(x0, y0, x1, y1, glow);
        core.setColor(alpha(color, a));
        core.setStrokeWidth(width * u);
        c.drawLine(x0, y0, x1, y1, core);
    }

    /** A glowing outline of a rounded box. */
    void box(Canvas c, RectF r, float radius, int color, float width, float a) {
        glow.setColor(alpha(color, 0.18f * a));
        glow.setStrokeWidth(width * u * 3.2f);
        c.drawRoundRect(r, radius, radius, glow);
        core.setColor(alpha(color, a));
        core.setStrokeWidth(width * u);
        c.drawRoundRect(r, radius, radius, core);
    }

    /** A glowing filled box (a meter's fill). */
    void bar(Canvas c, RectF r, float radius, int color, float a) {
        fill.setColor(alpha(color, 0.25f * a));
        float g = u * 2.2f;
        c.drawRoundRect(r.left - g, r.top - g, r.right + g, r.bottom + g, radius + g, radius + g, fill);
        fill.setColor(alpha(color, 0.9f * a));
        c.drawRoundRect(r, radius, radius, fill);
    }

    /** A glowing dot (the level's bubble). */
    void dot(Canvas c, float x, float y, float radius, int color, float a) {
        fill.setColor(alpha(color, 0.16f * a));
        c.drawCircle(x, y, radius * 2.0f, fill);
        fill.setColor(alpha(color, 0.3f * a));
        c.drawCircle(x, y, radius * 1.4f, fill);
        fill.setColor(alpha(color, a));
        c.drawCircle(x, y, radius, fill);
    }

    /** A small filled triangle pointing down at (x, tipY): the compass's index. */
    void index(Canvas c, float x, float tipY, float size, int color, float a) {
        android.graphics.Path p = new android.graphics.Path();
        p.moveTo(x, tipY);
        p.lineTo(x - size, tipY - size * 1.3f);
        p.lineTo(x + size, tipY - size * 1.3f);
        p.close();
        fill.setColor(alpha(color, 0.3f * a));
        c.drawCircle(x, tipY - size * 0.6f, size * 1.6f, fill);
        fill.setColor(alpha(color, a));
        c.drawPath(p, fill);
    }

    /** Glowing text with a soft dark under-shadow so it reads over a bright picture. */
    void text(Canvas c, String s, float x, float baseline, float size, int color, float a, Paint.Align align) {
        text.setTextAlign(align);
        text.setTextSize(size);
        text.setShadowLayer(size * 0.18f, 0f, 0f, alpha(Color.BLACK, 0.7f * a));
        text.setColor(alpha(color, a));
        c.drawText(s, x, baseline, text);
    }
}
