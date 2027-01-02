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

import java.lang.ref.SoftReference;

/**
 * The graffiti wall Capture's words and signs stand on, in the room's own pink to violet. While something records the
 * lines round the red button light up red, paused yellow: the page says what it does without a box or a bar.
 *
 * <p>It is painted on a thread of its own, once for each size and light, into a finished picture, and only that picture is
 * shown: the camera's picture, the pulsing button and the turning reels lie over it, and the phone draws all of it anew
 * for each of their frames. Painted live, its coats took so long that films lost half their pictures on a slow machine.
 * The wall without light is kept for both ways the phone can be held, so it is there at once when the phone is turned in
 * the middle of a recording; the light comes over it as soon as it is painted.
 */
final class CaptureWall extends Drawable {
    private static final int GROUND = 0xFF040309, RED = 0xFFFF2D6A, YELLOW = 0xFFFFC21A;
    private static final float LINES = 0.20f, LIT = 0.36f, HAZE = 0.15f, TILE_DP = 300f;
    /** How long the light takes to come or go, and the wall itself the first time. */
    private static final long LIGHT_MS = 500L, COME_MS = 220L;
    /** The picture's short side at most: the graffiti has no finer lines than that. */
    private static final float SHORT = 1100f;
    private static final java.util.concurrent.ExecutorService HAND = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "capture-wall");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    /** The art's lines, and the wall without light upright and on its side: kept until the phone needs the room. */
    private static SoftReference<Bitmap> shared = new SoftReference<>(null);
    private static final java.util.List<SoftReference<Done>> QUIET = new java.util.ArrayList<>();

    private final Context app;
    private final float d;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint plain = new Paint(Paint.FILTER_BITMAP_FLAG);
    private int colour = RED;
    private float x, y, goal;
    private final java.util.List<android.view.View> covers = new java.util.ArrayList<>();
    private final Runnable next = this::again, order = this::order;
    /** The page and what lies round it, under the phone's own bars. */
    private final Rect all = new Rect(), round = new Rect();
    /** What is shown, what it comes over, and since when; what is asked for next. */
    @Nullable private Done now, was;
    private long since;
    @Nullable private volatile Ask want;

    CaptureWall(@NonNull Context c) {
        d = c.getResources().getDisplayMetrics().density;
        app = c.getApplicationContext();
    }

    /** How the wall is to look: the size of the page with what lies round it, and the light. */
    private static final class Ask {
        final int w, h, colour;
        final float light, x, y;

        Ask(int w, int h, float light, int colour, float x, float y) {
            this.w = w;
            this.h = h;
            this.light = light;
            this.colour = light > 0 ? colour : 0;          // without light it does not matter where it would come from
            this.x = light > 0 ? x : 0;
            this.y = light > 0 ? y : 0;
        }

        boolean sameSize(Ask o) { return w == o.w && h == o.h; }

        boolean same(@Nullable Ask o) {
            return o != null && sameSize(o) && light == o.light && colour == o.colour && Math.abs(x - o.x) < 1f && Math.abs(y - o.y) < 1f;
        }
    }

    private static final class Done {
        final Ask ask;
        final Bitmap picture;

        Done(Ask ask, Bitmap picture) {
            this.ask = ask;
            this.picture = picture;
        }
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
            shared = new SoftReference<>(b);
            return b;
        } catch (OutOfMemoryError e) {
            return null;                                                // the ground alone; the room still works
        }
    }

    /** Asks for the wall as it should be now, unless that is what is shown or being painted. */
    private void ask() {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        Ask a = new Ask(b.width() + round.left + round.right, b.height() + round.top + round.bottom, goal, colour, x + round.left, y + round.top);
        if (a.same(want)) return;
        want = a;
        Done plain = kept(a.w, a.h);
        if (plain != null && (a.light <= 0 || now == null || !now.ask.sameSize(a))) shows(plain, now == null || !now.ask.sameSize(a));
        main.removeCallbacks(order);
        if (plain == null || a.light > 0) main.postDelayed(order, 20);       // size, place and light mostly change together
    }

    private void order() {
        Ask a = want;
        if (a == null) return;
        HAND.execute(() -> {
            if (want != a) return;                          // already asked for otherwise
            Done plain = quiet(a.w, a.h);
            if (plain == null) return;                      // the ground alone; the room still works
            if (a.light <= 0) {
                main.post(() -> { if (want == a) shows(plain, false); });
                quiet(a.h, a.w);                            // for when the phone is turned
                return;
            }
            main.post(() -> { if (want == a && (now == null || !now.ask.sameSize(a))) shows(plain, false); });
            Done made = lit(a, plain);
            if (made != null) main.post(() -> { if (want == a) shows(made, false); });
            quiet(a.h, a.w);
        });
    }

    private void shows(@NonNull Done d, boolean atOnce) {
        if (d == now) return;
        was = now != null && now.ask.sameSize(d.ask) ? now : null;
        now = d;
        since = atOnce ? 0 : SystemClock.uptimeMillis();
        again();
    }

    @Nullable
    private static Done kept(int w, int h) {
        synchronized (QUIET) {
            for (SoftReference<Done> r : QUIET) {
                Done d = r.get();
                if (d != null && d.ask.w == w && d.ask.h == h) return d;
            }
        }
        return null;
    }

    /** The wall without light, painted now if it is not kept. */
    @Nullable
    private Done quiet(int w, int h) {
        Done have = kept(w, h);
        if (have != null) return have;
        long from = SystemClock.uptimeMillis();
        Bitmap art = load(app);
        float k = Math.min(1f, SHORT / Math.min(w, h));
        Bitmap to = art == null ? null : sheet(Math.round(w * k), Math.round(h * k));
        if (to == null) return null;
        Canvas c = new Canvas(to);
        c.scale(to.getWidth() / (float) w, to.getHeight() / (float) h);
        c.drawColor(GROUND);
        Paint coat = new Paint(Paint.FILTER_BITMAP_FLAG);
        Shader across = new LinearGradient(0, 0, w * 0.4f, h, new int[]{0xFFFF4F9A, 0xFFB14DFF, 0xFF7A5CFF}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        coat.setShader(new ComposeShader(tile(art), across, PorterDuff.Mode.MULTIPLY));
        coat.setAlpha(Math.round(255 * LINES));
        c.drawRect(0, 0, w, h, coat);
        to.prepareToDraw();
        Done made = new Done(new Ask(w, h, 0, 0, 0, 0), to);
        synchronized (QUIET) {
            QUIET.add(new SoftReference<>(made));
            while (QUIET.size() > 2) QUIET.remove(0);
        }
        android.util.Log.i("CaptureWall", w + "x" + h + " painted in " + (SystemClock.uptimeMillis() - from) + " ms");
        return made;
    }

    /** The same wall with the light on it: a haze, and the lines near the button lit up. */
    @Nullable
    private Done lit(@NonNull Ask a, @NonNull Done plain) {
        long from = SystemClock.uptimeMillis();
        Bitmap art = load(app);
        Bitmap to = art == null ? null : sheet(plain.picture.getWidth(), plain.picture.getHeight());
        if (to == null) return null;
        Canvas c = new Canvas(to);
        c.drawBitmap(plain.picture, 0, 0, null);
        c.scale(to.getWidth() / (float) a.w, to.getHeight() / (float) a.h);
        float far = Math.max(1f, Math.min(330f * d, Math.max(a.w, a.h)));
        int of = a.colour & 0xFFFFFF;
        Paint coat = new Paint(Paint.FILTER_BITMAP_FLAG);
        coat.setShader(new RadialGradient(a.x, a.y, far * 0.8f, of | 0xFF000000, of, Shader.TileMode.CLAMP));
        coat.setAlpha(Math.round(255 * HAZE * a.light));
        c.drawRect(a.x - far, a.y - far, a.x + far, a.y + far, coat);
        Shader glow = new RadialGradient(a.x, a.y, far, new int[]{of | 0xFF000000, of | 0x88000000, of}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        coat.setShader(new ComposeShader(tile(art), glow, PorterDuff.Mode.MULTIPLY));
        coat.setAlpha(Math.round(255 * LIT * a.light));
        c.drawRect(a.x - far, a.y - far, a.x + far, a.y + far, coat);
        to.prepareToDraw();
        android.util.Log.i("CaptureWall", a.w + "x" + a.h + " lit in " + (SystemClock.uptimeMillis() - from) + " ms");
        return new Done(a, to);
    }

    @Nullable
    private static Bitmap sheet(int w, int h) {
        try {
            Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
            b.setHasAlpha(false);
            return b;
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    private Shader tile(Bitmap art) {
        Matrix m = new Matrix();
        m.setScale(TILE_DP * d / art.getWidth(), TILE_DP * d / art.getHeight());
        BitmapShader s = new BitmapShader(art, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        s.setLocalMatrix(m);
        return s;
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
                int l = page.getLeft(), t = page.getTop(), r = l + page.getWidth(), b = t + page.getHeight();
                Rect o = getBounds();
                // Four plain strips: with the page cut out of one big piece the phone works the whole piece out.
                strip(c, l, t, o.left, o.top, o.right, t);
                strip(c, l, t, o.left, b, o.right, o.bottom);
                strip(c, l, t, o.left, t, l, b);
                strip(c, l, t, r, t, o.right, b);
            }

            private void strip(Canvas c, int x, int y, int l, int t, int r, int b) {
                if (r <= l || b <= t) return;
                c.save();
                c.clipRect(l, t, r, b);
                c.translate(x, y);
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
        ask();
    }

    /** How far the window goes on outside the page on each side: the wall does not end at the phone's bars. */
    void reach(int left, int top, int right, int bottom) {
        if (round.left == left && round.top == top && round.right == right && round.bottom == bottom) return;
        round.set(left, top, right, bottom);
        invalidateSelf();
        ask();
    }

    void show(boolean live, boolean paused) {
        if (live) colour = paused ? YELLOW : RED;
        goal = !live ? 0f : paused ? 0.55f : 1f;
        ask();
    }

    @Override
    protected void onBoundsChange(Rect b) { ask(); }

    @Override
    public void draw(@NonNull Canvas c) {
        Rect in = getBounds();
        Done n = now;
        all.set(in.left - round.left, in.top - round.top, in.right + round.right, in.bottom + round.bottom);
        if (n == null || n.ask.w != all.width() || n.ask.h != all.height()) {      // the very first moment
            c.drawColor(GROUND);
            return;
        }
        float come = Math.min(1f, (SystemClock.uptimeMillis() - since) / (float) (was == null ? COME_MS : LIGHT_MS));
        if (come < 1f) {
            plain.setAlpha(255);
            if (was == null) c.drawColor(GROUND);
            else c.drawBitmap(was.picture, null, all, plain);
            unscheduleSelf(next);
            scheduleSelf(next, SystemClock.uptimeMillis() + 16);
        } else was = null;
        plain.setAlpha(Math.round(255 * come));
        c.drawBitmap(n.picture, null, all, plain);
    }

    @Override public void setAlpha(int a) { }

    @Override public void setColorFilter(@Nullable ColorFilter f) { }

    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
