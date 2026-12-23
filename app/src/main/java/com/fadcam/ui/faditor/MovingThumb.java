package com.fadcam.ui.faditor;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A row's small picture that moves: it loops while its row is on screen and stops asking for frames once the row is
 * gone. The painter is told how far round the loop it is (0 to 1).
 */
public final class MovingThumb extends Drawable implements Runnable {

    /** Draw the picture {@code at} (0 to 1) into a {@code w} by {@code h} box at the origin. */
    public interface Painter {
        void paint(@NonNull Canvas c, int w, int h, float at);
    }

    private static final long TICK_MS = 50L;

    private final Painter painter;
    private final long loopMs;

    public MovingThumb(long loopMs, @NonNull Painter painter) {
        this.loopMs = Math.max(TICK_MS, loopMs);
        this.painter = painter;
    }

    @Override
    public void draw(@NonNull Canvas c) {
        android.graphics.Rect b = getBounds();
        if (b.isEmpty()) return;
        int save = c.save();
        c.translate(b.left, b.top);
        painter.paint(c, b.width(), b.height(), (SystemClock.uptimeMillis() % loopMs) / (float) loopMs);
        c.restoreToCount(save);
        unscheduleSelf(this);
        scheduleSelf(this, SystemClock.uptimeMillis() + TICK_MS);
    }

    @Override public void run() { invalidateSelf(); }

    @Override public void setAlpha(int alpha) { }

    @Override public void setColorFilter(@Nullable ColorFilter filter) { }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
