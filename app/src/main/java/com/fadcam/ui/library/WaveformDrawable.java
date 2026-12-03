package com.fadcam.ui.library;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import androidx.annotation.NonNull;

/**
 * An audio tile: rounded bars of the file's loudness with a soft light sweeping across them. It animates only
 * while visible (an ImageView reports that through {@link #setVisible}); with reduced motion it sweeps slower.
 */
public final class WaveformDrawable extends Drawable implements Animatable {

    private final float[] bars;
    private final int bg, fg, hi;
    private final long delay;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int tick;
    private boolean running;

    private final Runnable step = new Runnable() {
        @Override public void run() {
            tick++;
            invalidateSelf();
            if (running) scheduleSelf(this, SystemClock.uptimeMillis() + delay);
        }
    };

    public WaveformDrawable(@NonNull float[] bars, int bg, int fg, int hi, boolean slow) {
        this.bars = bars;
        this.bg = bg;
        this.fg = fg;
        this.hi = hi;
        this.delay = LibraryPreviewPlan.frameDelayMs(12, slow, false);
    }

    @Override
    public void draw(@NonNull Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        c.drawRect(getBounds(), p);
        int n = bars.length;
        float w = getBounds().width() / (float) n, mid = getBounds().exactCenterY();
        float maxH = getBounds().height() * 0.7f;
        int lit = tick % (n + 6) - 3;
        for (int i = 0; i < n; i++) {
            float h = Math.max(w * 0.8f, bars[i] * maxH);
            int d = Math.abs(i - lit);
            p.setColor(d <= 1 ? hi : fg);
            float x = getBounds().left + i * w;
            r.set(x + w * 0.2f, mid - h / 2, x + w * 0.8f, mid + h / 2);
            c.drawRoundRect(r, w * 0.3f, w * 0.3f, p);
        }
    }

    @Override public void start() {
        if (running) return;
        running = true;
        scheduleSelf(step, SystemClock.uptimeMillis() + delay);
    }

    @Override public void stop() {
        running = false;
        unscheduleSelf(step);
    }

    @Override public boolean isRunning() { return running; }

    @Override
    public boolean setVisible(boolean visible, boolean restart) {
        boolean changed = super.setVisible(visible, restart);
        if (visible) start(); else stop();
        return changed;
    }

    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
