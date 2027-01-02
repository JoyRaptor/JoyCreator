package cc.joycreator.tape;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;

/** Where a sound's tape is not read yet the bar is hatched, so that nobody takes it for silence. */
public final class UnreadStretch {
    private final float step;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

    public UnreadStretch(float density) {
        step = 9 * density;
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(density);
        ink.setColor(Studio.alpha(Studio.INK, 0x2E));
    }

    /** Over a tape drawn with the same {@code rect} and times, between {@code left} and {@code right} only. */
    public void draw(@NonNull Canvas c, @NonNull RectF rect, @NonNull TapeGrowth g, long fromMs, long spanMs, float left, float right) {
        float l = Math.max(rect.left, left), r = Math.min(rect.right, right), h = rect.height();
        if (r <= l || spanMs <= 0 || g.whole()) return;
        double px = rect.width() / (double) spanMs;
        while (l < r) {
            long ms = fromMs + Math.round((l - rect.left) / px), end = g.until(ms);
            float to = end == Long.MAX_VALUE ? r : Math.min(r, Math.max(l + 1, (float) (rect.left + (end - fromMs) * px)));
            if (!g.has(ms)) {
                c.save();
                c.clipRect(l, rect.top, to, rect.bottom);
                // The lines stand still on the bar while it scrolls: they are counted from its left edge.
                for (float x = rect.left + (float) Math.floor((l - h - rect.left) / step) * step; x < to; x += step) c.drawLine(x, rect.bottom, x + h, rect.top, ink);
                c.restore();
            }
            l = to;
        }
    }
}
