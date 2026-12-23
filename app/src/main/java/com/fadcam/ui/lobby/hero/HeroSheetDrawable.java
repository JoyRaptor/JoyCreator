package com.fadcam.ui.lobby.hero;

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
import androidx.annotation.Nullable;

/**
 * SpriteLab's hero (HERO-1): the real sprite sheet, played live at its own resolution with its own timing. No video:
 * the sheet itself is the sharpest thing there is.
 *
 * <p>Unlike the Library's {@code SheetDrawable} (which fills a chip), this one shows the whole frame inside the card,
 * centred, at a whole-number scale for pixel art (so every pixel stays square, nearest-neighbour, never smeared),
 * smooth scaling for painted sheets; each frame stays up for its own time; a sheet may hold fewer frames than its grid.
 * It plays only while shown and while {@link #setPlaying} allows.</p>
 */
public final class HeroSheetDrawable extends Drawable implements Animatable {

    private final Bitmap sheet;
    private final int cols, frames, fw, fh;
    private final long[] frameMs;
    private final boolean pixelArt;
    private final Paint paint = new Paint();
    private final Rect src = new Rect(), dst = new Rect();
    private int frame;
    private boolean running, playing = true;

    private final Runnable next = new Runnable() {
        @Override
        public void run() {
            frame = (frame + 1) % frames;
            invalidateSelf();
            if (running) scheduleSelf(this, SystemClock.uptimeMillis() + frameMs[frame]);
        }
    };

    /**
     * @param frames  how many frames are used (at most cols x rows), left to right, top to bottom
     * @param frameMs each frame's time on screen; one value for all, or one per frame
     * @param pixelArt nearest-neighbour at whole-number scales ({@link HeroPick#looksLikePixelArt})
     */
    public HeroSheetDrawable(@NonNull Bitmap sheet, int cols, int rows, int frames, @NonNull long[] frameMs,
                             boolean pixelArt) {
        this.sheet = sheet;
        this.cols = Math.max(1, cols);
        int r = Math.max(1, rows);
        this.frames = Math.max(1, Math.min(frames <= 0 ? this.cols * r : frames, this.cols * r));
        this.fw = Math.max(1, sheet.getWidth() / this.cols);
        this.fh = Math.max(1, sheet.getHeight() / r);
        this.frameMs = new long[this.frames];
        for (int i = 0; i < this.frames; i++) {
            long ms = frameMs.length == 0 ? 100 : frameMs[Math.min(i, frameMs.length - 1)];
            this.frameMs[i] = Math.max(16, ms);
        }
        this.pixelArt = pixelArt;
        paint.setFilterBitmap(!pixelArt);
        paint.setAntiAlias(false);
        paint.setDither(false);
    }

    private float corner;
    private android.graphics.Matrix place;

    /** Rounded corners, in pixels (for painted sheets: pixel art keeps its square pixels and its square card). */
    public void setCorner(float px) {
        corner = px;
        if (px > 0 && paint.getShader() == null) {
            place = new android.graphics.Matrix();
            paint.setAntiAlias(true);
            paint.setShader(new android.graphics.BitmapShader(sheet, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP));
        }
        invalidateSelf();
    }

    /** How many pictures it plays (1: a single picture, shown sharp and whole). */
    public int frameCount() {
        return frames;
    }

    public void setPlaying(boolean p) {
        if (p == playing) return;
        playing = p;
        if (!p) stop();
        else if (isVisible()) start();
    }

    @Override
    protected void onBoundsChange(@NonNull Rect b) {
        int[] r = HeroPick.fitWhole(fw, fh, b.width(), b.height(), pixelArt);
        dst.set(b.left + r[0], b.top + r[1], b.left + r[0] + r[2], b.top + r[1] + r[3]);
    }

    @Override
    public void draw(@NonNull Canvas c) {
        int x = (frame % cols) * fw, y = (frame / cols) * fh;
        src.set(x, y, x + fw, y + fh);
        if (corner > 0) {
            place.setScale(dst.width() / (float) fw, dst.height() / (float) fh);
            place.preTranslate(-x, -y);
            place.postTranslate(dst.left, dst.top);
            paint.getShader().setLocalMatrix(place);
            c.drawRoundRect(dst.left, dst.top, dst.right, dst.bottom, corner, corner, paint);
            return;
        }
        c.drawBitmap(sheet, src, dst, paint);
    }

    @Override
    public boolean setVisible(boolean visible, boolean restart) {
        boolean changed = super.setVisible(visible, restart);
        if (visible && playing) start();
        else stop();
        return changed;
    }

    @Override
    public void start() {
        if (running || !playing || frames < 2) return;
        running = true;
        scheduleSelf(next, SystemClock.uptimeMillis() + frameMs[frame]);
    }

    @Override
    public void stop() {
        if (!running) return;
        running = false;
        unscheduleSelf(next);
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter cf) {
        paint.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
