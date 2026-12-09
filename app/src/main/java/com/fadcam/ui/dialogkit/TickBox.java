package com.fadcam.ui.dialogkit;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The house tick box drawn at the end of a menu row (owner rule 11-21, the same look as {@code SheetKit.tickBox}):
 * ON is a solid cyan box with the tick knocked out in the ground ink, never an outline; OFF is a faint outline.
 * A plain drawable so a {@link KitList} row stays one TextView (one tap target, one hover label).
 */
final class TickBox extends Drawable {

    static final float SIZE_DP = 18f;

    final boolean on;
    private final int fill, cut, outline;
    private final float d;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path tick = new Path();

    TickBox(boolean on, int fill, int cut, int outline, float density) {
        this.on = on;
        this.fill = fill;
        this.cut = cut;
        this.outline = outline;
        this.d = density;
    }

    @Override
    public void draw(@NonNull Canvas c) {
        Rect b = getBounds();
        float stroke = 2f * d, radius = 4f * d;
        box.set(b.left + stroke / 2f, b.top + stroke / 2f, b.right - stroke / 2f, b.bottom - stroke / 2f);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        if (!on) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(outline);
            c.drawRoundRect(box, radius, radius, paint);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        c.drawRoundRect(box, radius, radius, paint);
        float w = b.width(), h = b.height();
        tick.reset();
        tick.moveTo(b.left + w * 0.24f, b.top + h * 0.52f);
        tick.lineTo(b.left + w * 0.43f, b.top + h * 0.70f);
        tick.lineTo(b.left + w * 0.77f, b.top + h * 0.32f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f * d);
        paint.setColor(cut);
        c.drawPath(tick, paint);
    }

    @Override public int getIntrinsicWidth() { return Math.round(SIZE_DP * d); }
    @Override public int getIntrinsicHeight() { return Math.round(SIZE_DP * d); }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(@Nullable ColorFilter cf) { paint.setColorFilter(cf); }
    @SuppressWarnings("deprecation")
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
