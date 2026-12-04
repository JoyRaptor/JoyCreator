package com.fadcam.ui.dialogkit;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

/**
 * One slanted dialog button (UI-DIALOGS §K): leaning forward ( / ), corners rounded over by 6.5 dp, filled with
 * its pair's gradient (chosen) or flat zinc (not chosen), and hatched when it is switched off for now.
 *
 * <p>The shape follows {@code ui/lobby/SlantDrawable} (same lean, same {@link CornerPathEffect} round-over, so
 * acute corners read tighter than obtuse ones), with what the dialogs add: a pill for a lone button, a square
 * end chosen by the row, and the hatch. The lobby and Library chips keep their own 3 dp / 10 dp drawable.</p>
 */
public final class SlantButtonDrawable extends Drawable {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hatch = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();

    private final int c1, c2;
    private final boolean gradient;
    private final float lean, roundOver, density;
    private boolean flatLeft, flatRight, pill, hatched;

    /**
     * @param c1        start colour (or the flat fill when {@code gradient} is false)
     * @param c2        end colour
     * @param leanPx    the slant's horizontal run, in pixels
     * @param roundPx   corner round-over, in pixels
     */
    public SlantButtonDrawable(int c1, int c2, boolean gradient, float leanPx, float roundPx, float density) {
        this.c1 = c1;
        this.c2 = c2;
        this.gradient = gradient;
        this.lean = leanPx;
        this.roundOver = roundPx;
        this.density = density;
        fill.setStyle(Paint.Style.FILL);
        hatch.setStyle(Paint.Style.STROKE);
        hatch.setColor(0x99000000);                       // rgba(0,0,0,.6), the page's hatch
        hatch.setStrokeWidth(3f * density);
    }

    /** Which ends are square; a lone button is a pill (full round-over). Set by {@link SlantRow}. */
    public void setShape(boolean flatLeft, boolean flatRight, boolean pill) {
        this.flatLeft = flatLeft;
        this.flatRight = flatRight;
        this.pill = pill;
        onBoundsChange(getBounds());
        invalidateSelf();
    }

    /** Switched off for now: diagonal dark lines (3 dp on, 4 dp off, 135°) between the fill and the words. */
    public void setHatched(boolean on) { hatched = on; invalidateSelf(); }

    @Override
    protected void onBoundsChange(@NonNull Rect b) {
        super.onBoundsChange(b);
        path.reset();
        if (b.width() <= 0 || b.height() <= 0) return;
        float l = b.left, t = b.top, r = b.right, btm = b.bottom;
        if (pill) {
            box.set(l, t, r, btm);
            float rad = b.height() / 2f;
            path.addRoundRect(box, rad, rad, Path.Direction.CW);
            fill.setPathEffect(null);
        } else {
            path.moveTo(flatLeft ? l : l + lean, t);
            path.lineTo(r, t);
            path.lineTo(flatRight ? r : r - lean, btm);
            path.lineTo(l, btm);
            path.close();
            fill.setPathEffect(new CornerPathEffect(roundOver));
        }
        if (gradient) fill.setShader(new LinearGradient(l, t, r, btm, c1, c2, Shader.TileMode.CLAMP));
        else { fill.setShader(null); fill.setColor(c1); }
    }

    @Override
    public void draw(@NonNull Canvas c) {
        Rect b = getBounds();
        if (b.width() <= 0) return;
        c.drawPath(path, fill);
        if (!hatched) return;
        int save = c.save();
        c.clipPath(path);
        float step = 7f * density;                         // 3 dp line + 4 dp space
        float h = b.height();
        for (float x = b.left - h; x < b.right + h; x += step) {
            c.drawLine(x, b.bottom, x + h, b.top, hatch);   // 135°: rising to the right
        }
        c.restoreToCount(save);
    }

    @Override public void setAlpha(int a) { fill.setAlpha(a); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter f) { fill.setColorFilter(f); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
