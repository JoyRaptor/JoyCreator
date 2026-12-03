package com.fadcam.ui.library;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

/** A still preview for a supply file: palette bands, a paper with grain, or a brush's sample stroke. See {@link SupplySwatch}. */
public final class SupplyDrawable extends Drawable {

    private final LibraryPreviewPlan.Style style;
    private final int[] colours;
    private final int base, ink;
    private final float width;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public SupplyDrawable(@NonNull LibraryPreviewPlan.Style style, @NonNull int[] colours, int base, int ink, float width) {
        this.style = style;
        this.colours = colours;
        this.base = base;
        this.ink = ink;
        this.width = width;
    }

    @Override
    public void draw(@NonNull Canvas c) {
        float l = getBounds().left, t = getBounds().top, w = getBounds().width(), h = getBounds().height();
        p.setStyle(Paint.Style.FILL);
        if (style == LibraryPreviewPlan.Style.SWATCHES && colours.length > 0) {
            // Bands side by side; more than four colours wrap into a second row so each stays big enough to see.
            int n = colours.length, cols = Math.min(n, n > 4 ? (n + 1) / 2 : n), rows = (n + cols - 1) / cols;
            for (int i = 0; i < n; i++) {
                p.setColor(colours[i]);
                float x = l + w * (i % cols) / cols, y = t + h * (i / cols) / rows;
                c.drawRect(x, y, l + w * (i % cols + 1) / cols + 1, t + h * (i / cols + 1) / rows + 1, p);
            }
            return;
        }
        p.setColor(base);
        c.drawRect(getBounds(), p);
        if (style == LibraryPreviewPlan.Style.PAPER) {
            // Fixed grain (the same on every draw, so the tile never shimmers): darker and lighter flecks.
            int s = 0x2545F491;
            for (int i = 0; i < 90; i++) {
                s = s * 1103515245 + 12345;
                float x = l + w * ((s >>> 8 & 0xFFFF) / 65535f);
                s = s * 1103515245 + 12345;
                float y = t + h * ((s >>> 8 & 0xFFFF) / 65535f);
                p.setColor((s & 1) == 0 ? 0x16000000 : 0x30FFFFFF);
                c.drawCircle(x, y, Math.max(1f, w / 90f), p);
            }
            return;
        }
        // BRUSH_STROKE
        float[] y = SupplySwatch.stroke(24);
        path.rewind();
        for (int i = 0; i < y.length; i++) {
            float x = l + w * (0.1f + 0.8f * i / (y.length - 1));
            if (i == 0) path.moveTo(x, t + h * y[i]); else path.lineTo(x, t + h * y[i]);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(Math.max(2f, h * 0.28f * width));
        p.setColor(ink);
        c.drawPath(path, p);
    }

    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
