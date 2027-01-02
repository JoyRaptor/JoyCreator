package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

import java.lang.ref.WeakReference;

/**
 * The graffiti wall Capture's words and signs stand on, in the room's own pink to violet. While something records the
 * lines round the red button light up red, paused yellow: the page says what it does without a box or a bar.
 */
final class CaptureWall extends Drawable {
    private static final int GROUND = 0xFF040309, RED = 0xFFFF2D6A, YELLOW = 0xFFFFC21A;
    private static final float LINES = 0.20f, LIT = 0.36f, HAZE = 0.15f, LIGHT_MS = 500f, TILE_DP = 300f;
    private static WeakReference<Bitmap> shared = new WeakReference<>(null);

    private final Paint lines = new Paint(Paint.FILTER_BITMAP_FLAG), lit = new Paint(Paint.FILTER_BITMAP_FLAG), haze = new Paint();
    private final float d;
    @Nullable private Bitmap art;
    private int colour = RED;
    private float x, y, light, goal;
    private long last;
    private final java.util.List<android.view.View> covers = new java.util.ArrayList<>();
    private final Runnable next = this::again;
    /** The page and what lies round it, under the phone's own bars. */
    private final Rect all = new Rect(), round = new Rect();

    CaptureWall(@NonNull Context c) {
        d = c.getResources().getDisplayMetrics().density;
        art = shared.get();
        if (art != null) return;
        Context app = c.getApplicationContext();
        new Thread(() -> {
            Bitmap b = load(app);
            new Handler(Looper.getMainLooper()).post(() -> {
                art = b;
                build();
                again();
            });
        }, "capture-wall").start();
    }

    /** The app's graffiti as white lines on nothing, half its size: light and dark of any colour are made from it. */
    @Nullable
    private static synchronized Bitmap load(@NonNull Context c) {
        Bitmap have = shared.get();
        if (have != null) return have;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            o.inScaled = false;
            Bitmap dark = BitmapFactory.decodeResource(c.getResources(), R.drawable.studio_backdrop_graffiti, o);
            if (dark == null) return null;
            int w = dark.getWidth(), h = dark.getHeight();
            int[] px = new int[w * h];
            dark.getPixels(px, 0, w, 0, 0, w, h);
            for (int i = 0; i < px.length; i++) {
                int a = Math.min(255, Math.max(0, ((px[i] >> 8 & 255) - 6) * 7));      // the art's lines are 30 to 50 of 255
                px[i] = a << 24 | a << 16 | a << 8 | a;
            }
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            b.setPremultiplied(true);
            b.copyPixelsFromBuffer(java.nio.IntBuffer.wrap(px));
            dark.recycle();
            shared = new WeakReference<>(b);
            return b;
        } catch (OutOfMemoryError e) {
            return null;                                                // the ground alone; the room still works
        }
    }

    private void again() {
        invalidateSelf();
        for (android.view.View v : covers) if (v.isShown()) v.invalidate();
    }

    /** For something that covers part of {@code page}: the same piece of wall that is behind it, and nothing of what it covers. */
    @NonNull
    Drawable behind(@NonNull android.view.View v, @NonNull android.view.View page) {
        covers.add(v);
        int[] a = new int[2], b = new int[2];
        return new CaptureSigns.Plain() {
            @Override public void draw(@NonNull Canvas c) {
                v.getLocationInWindow(a);
                page.getLocationInWindow(b);
                c.save();
                c.clipRect(getBounds());
                c.translate(b[0] - a[0], b[1] - a[1]);
                CaptureWall.this.draw(c);
                c.restore();
            }
        };
    }

    /** For what holds the page and reaches under the phone's own bars: the wall goes on there, and only there. */
    @NonNull
    Drawable around(@NonNull android.view.View v, @NonNull android.view.View page) {
        covers.add(v);
        return new CaptureSigns.Plain() {
            @Override public void draw(@NonNull Canvas c) {
                float l = page.getLeft(), t = page.getTop(), r = l + page.getWidth(), b = t + page.getHeight();
                c.save();
                c.clipRect(getBounds());
                if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutRect(l, t, r, b);
                else c.clipRect(l, t, r, b, android.graphics.Region.Op.DIFFERENCE);
                c.translate(l, t);
                CaptureWall.this.draw(c);
                c.restore();
            }
        };
    }

    /** Where the light comes from: the red button's middle. */
    void from(float x, float y) {
        if (Math.abs(x - this.x) < 1f && Math.abs(y - this.y) < 1f) return;
        this.x = x;
        this.y = y;
        build();
        invalidateSelf();
    }

    /** How far the window goes on outside the page on each side: the wall does not end at the phone's bars. */
    void reach(int left, int top, int right, int bottom) {
        if (round.left == left && round.top == top && round.right == right && round.bottom == bottom) return;
        round.set(left, top, right, bottom);
        invalidateSelf();
    }

    void show(boolean live, boolean paused) {
        int c = paused ? YELLOW : RED;
        float to = !live ? 0f : paused ? 0.55f : 1f;
        if (to == goal && (c == colour || !live)) return;
        if (live && c != colour) {
            colour = c;
            build();
        }
        goal = to;
        last = SystemClock.uptimeMillis();
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(Rect b) { build(); }

    private void build() {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        Shader across = new LinearGradient(b.left, b.top, b.left + b.width() * 0.4f, b.bottom, new int[]{0xFFFF4F9A, 0xFFB14DFF, 0xFF7A5CFF},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        float far = Math.max(1f, Math.min(330f * d, Math.max(b.width(), b.height())));
        int c = colour & 0xFFFFFF;
        Shader glow = new RadialGradient(x, y, far, new int[]{c | 0xFF000000, c | 0x88000000, c}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        haze.setShader(new RadialGradient(x, y, far * 0.8f, c | 0xFF000000, c, Shader.TileMode.CLAMP));
        if (art == null) return;
        BitmapShader tile = new BitmapShader(art, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT), again = new BitmapShader(art, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        Matrix m = new Matrix();
        m.setScale(TILE_DP * d / art.getWidth(), TILE_DP * d / art.getHeight());
        tile.setLocalMatrix(m);
        again.setLocalMatrix(m);
        lines.setShader(new ComposeShader(tile, across, PorterDuff.Mode.MULTIPLY));
        lit.setShader(new ComposeShader(again, glow, PorterDuff.Mode.MULTIPLY));
    }

    @Override
    public void draw(@NonNull Canvas c) {
        Rect in = getBounds(), b = all;
        b.set(in.left - round.left, in.top - round.top, in.right + round.right, in.bottom + round.bottom);
        long now = SystemClock.uptimeMillis();
        if (light != goal) {
            float by = Math.min(100, now - last) / LIGHT_MS;
            light = light < goal ? Math.min(goal, light + by) : Math.max(goal, light - by);
            last = now;
            scheduleSelf(next, now + 16);
        }
        c.drawColor(GROUND);
        if (art != null) {
            lines.setAlpha(Math.round(255 * LINES));
            c.drawRect(b, lines);
        }
        if (light <= 0f) return;
        haze.setAlpha(Math.round(255 * HAZE * light));
        c.drawRect(b, haze);
        if (art == null) return;
        lit.setAlpha(Math.round(255 * LIT * light));
        c.drawRect(b, lit);
    }

    @Override public void setAlpha(int a) { }

    @Override public void setColorFilter(@Nullable ColorFilter f) { }

    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
