package com.fadcam.ui.theme;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A theme's preview in the picker (P094, owner rule "part previews everywhere"): a small circle in three slices, the
 * theme's page colour on top, its text colour and its accent below, with a faint ring in the text colour so a black
 * page still shows on a black sheet. Drawn from the same {@link ThemeColors} the theme applies, so it cannot lie.
 */
public final class ThemeSwatchDrawable extends Drawable {

    private final int[] colours;   // ground, ink, accent
    private final float ring;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    /** {@code colours}: page, text, accent (see {@link #of}). */
    public ThemeSwatchDrawable(@NonNull int[] colours, float density) {
        this.colours = colours.clone();
        this.ring = Math.max(1f, density);
        fill.setStyle(Paint.Style.FILL);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(ring);
        edge.setColor((colours[1] & 0x00FFFFFF) | 0x66000000);
    }

    /** The swatch colours of a theme. */
    @NonNull
    public static int[] of(@NonNull ThemeColors c) {
        return new int[]{c.ground(), c.ink(), c.accent()};
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        float size = Math.min(b.width(), b.height());
        float l = b.left + (b.width() - size) / 2f, t = b.top + (b.height() - size) / 2f;
        box.set(l + ring / 2f, t + ring / 2f, l + size - ring / 2f, t + size - ring / 2f);
        // page: the top half; text: bottom left; accent: bottom right
        slice(canvas, colours[0], 180f, 180f);
        slice(canvas, colours[1], 90f, 90f);
        slice(canvas, colours[2], 0f, 90f);
        canvas.drawOval(box, edge);
    }

    private int alpha = 255;

    private void slice(Canvas canvas, int colour, float start, float sweep) {
        fill.setColor(colour);
        fill.setAlpha(alpha);
        canvas.drawArc(box, start, sweep, true, fill);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        edge.setAlpha(alpha * 0x66 / 255);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter cf) {
        fill.setColorFilter(cf);
        edge.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
