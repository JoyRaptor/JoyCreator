package com.fadcam.ui.library;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * A sprite clip (separate pictures) as a moving card picture: the frames in order, looping, each centre-cropped to
 * the card. Like {@link SheetDrawable} it plays only while shown, so a card scrolled away costs nothing.
 */
public final class ClipDrawable extends Drawable implements Animatable {

    private final Bitmap[] frames;
    private final long delayMs;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private int frame;
    private boolean running;

    private final Runnable next = new Runnable() {
        @Override
        public void run() {
            frame = (frame + 1) % frames.length;
            invalidateSelf();
            if (running) scheduleSelf(this, SystemClock.uptimeMillis() + delayMs);
        }
    };

    public ClipDrawable(@NonNull List<Bitmap> frames, long delayMs) {
        this.frames = frames.toArray(new Bitmap[0]);
        this.delayMs = Math.max(30L, delayMs);
    }

    @Override
    public void draw(@NonNull Canvas c) {
        Bitmap b = frames[frame];
        Rect to = getBounds();
        if (to.isEmpty() || b.getWidth() == 0 || b.getHeight() == 0) return;
        // Centre-crop: take the middle of the frame that has the card's shape.
        float scale = Math.max(to.width() / (float) b.getWidth(), to.height() / (float) b.getHeight());
        int sw = Math.min(b.getWidth(), Math.round(to.width() / scale));
        int sh = Math.min(b.getHeight(), Math.round(to.height() / scale));
        int x = (b.getWidth() - sw) / 2, y = (b.getHeight() - sh) / 2;
        src.set(x, y, x + sw, y + sh);
        c.drawBitmap(b, src, to, paint);
    }

    @Override
    public boolean setVisible(boolean visible, boolean restart) {
        boolean changed = super.setVisible(visible, restart);
        if (visible) start(); else stop();
        return changed;
    }

    @Override
    public void start() {
        if (running || frames.length < 2) return;
        running = true;
        scheduleSelf(next, SystemClock.uptimeMillis() + delayMs);
    }

    @Override
    public void stop() {
        running = false;
        unscheduleSelf(next);
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
