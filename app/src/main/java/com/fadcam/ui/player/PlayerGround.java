package com.fadcam.ui.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.RoomWallpaper;

/**
 * What is around the film, never on it (PLAY-g4): the house graffiti or black, and when the person asks for it the
 * film's own light on that wall. The light is a very small copy of the picture, taken three times a second and
 * melted from one to the next, so it costs next to nothing and never flickers.
 */
public final class PlayerGround extends View {

    /** The film, as this needs it. */
    interface Film {
        @Nullable TextureView picture();
        boolean moving();
    }

    private static final int SIDE = 24;
    private static final long LOOK_MS = 330L, STEP_MS = 90L;

    private final Paint light = new Paint(Paint.FILTER_BITMAP_FLAG), shade = new Paint();
    private final int[] seen = new int[SIDE * SIDE], spare = new int[SIDE * SIDE], now = new int[SIDE * SIDE];
    private final float[] glow = new float[SIDE * SIDE * 3];
    private final RectF at = new RectF(), film = new RectF(), was = new RectF();
    private final int[] here = new int[2], there = new int[2];
    @Nullable private RoomWallpaper wall;
    @Nullable private Film source;
    private boolean graffiti, ambient, lit;
    @Nullable private Bitmap small, whole, spread;
    private long lookedAt;

    public PlayerGround(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void watch(@NonNull Film f) { source = f; }

    void dress(boolean graffiti, boolean ambient) {
        this.graffiti = graffiti;
        if (!graffiti) wall = null;
        else if (wall == null) wall = new RoomWallpaper(getContext());
        this.ambient = ambient;
        lit = false;
        removeCallbacks(step);
        if (ambient && isAttachedToWindow()) post(step);
        invalidate();
    }

    boolean isGraffiti() { return graffiti; }

    /** True while the film's light is on the wall. */
    boolean isLit() { return ambient && lit; }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (ambient) post(step); }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(step); }

    private final Runnable step = new Runnable() {
        @Override public void run() {
            if (!ambient) return;
            if (isShown() && getWindowVisibility() == VISIBLE) look();
            postDelayed(this, STEP_MS);
        }
    };

    private void look() {
        TextureView t = source == null ? null : source.picture();
        if (t == null || !t.isAvailable() || t.getWidth() == 0 || t.getHeight() == 0) return;
        Rect part = t.getClipBounds();                        // a crop or a turn that is not rendered shows part of it
        if (part == null) part = new Rect(0, 0, t.getWidth(), t.getHeight());
        t.getLocationInWindow(there);
        getLocationInWindow(here);
        film.set(part.left * t.getScaleX(), part.top * t.getScaleY(), part.right * t.getScaleX(), part.bottom * t.getScaleY());
        film.offset(there[0] - here[0], there[1] - here[1]);
        if (film.left <= 1 && film.top <= 1 && film.right >= getWidth() - 1 && film.bottom >= getHeight() - 1) return;   // no wall in sight
        long ms = SystemClock.uptimeMillis();
        if (!lit || ms - lookedAt >= (source.moving() ? LOOK_MS : 4 * LOOK_MS)) {
            lookedAt = ms;
            if (small == null) {
                small = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
                whole = Bitmap.createBitmap(4 * SIDE, 4 * SIDE, Bitmap.Config.ARGB_8888);
            }
            t.getBitmap(whole);
            float kx = 4f * SIDE / t.getWidth(), ky = 4f * SIDE / t.getHeight();
            small.eraseColor(0);
            new Canvas(small).drawBitmap(whole, new Rect(Math.round(part.left * kx), Math.round(part.top * ky),
                    Math.round(part.right * kx), Math.round(part.bottom * ky)), new Rect(0, 0, SIDE, SIDE), light);
            small.getPixels(seen, 0, SIDE, 0, 0, SIDE, SIDE);
            if ((seen[SIDE * SIDE / 2 + SIDE / 2] >>> 24) == 0) return;          // nothing drawn yet
            soften();
            soften();
        }
        boolean changed = !lit;
        for (int i = 0; i < seen.length; i++) {
            for (int k = 0; k < 3; k++) {
                float to = (seen[i] >> (16 - 8 * k)) & 255, from = glow[i * 3 + k], is = lit ? from + (to - from) * 0.22f : to;
                changed |= Math.abs(is - from) > 0.4f;
                glow[i * 3 + k] = is;
            }
            now[i] = Color.rgb((int) glow[i * 3], (int) glow[i * 3 + 1], (int) glow[i * 3 + 2]);
        }
        lit = true;
        if (!changed && film.equals(was)) return;
        was.set(film);
        if (spread == null) spread = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        spread.setPixels(now, 0, SIDE, 0, 0, SIDE, SIDE);
        invalidate();
    }

    /** A 5 by 5 average, so the light has no edges of its own. */
    private void soften() {
        pass(seen, spare, 1, SIDE);
        pass(spare, seen, SIDE, 1);
    }

    private static void pass(int[] from, int[] to, int along, int across) {
        for (int a = 0; a < SIDE; a++) for (int i = 0; i < SIDE; i++) {
            int r = 0, g = 0, b = 0;
            for (int k = -2; k <= 2; k++) {
                int c = from[a * across + Math.max(0, Math.min(SIDE - 1, i + k)) * along];
                r += (c >> 16) & 255;
                g += (c >> 8) & 255;
                b += c & 255;
            }
            to[a * across + i * along] = Color.rgb(r / 5, g / 5, b / 5);
        }
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        int w = getWidth(), h = getHeight();
        if (wall != null) wall.draw(c, w, h);
        else c.drawColor(Color.BLACK);
        if (!ambient || !lit || spread == null || film.isEmpty()) return;
        boolean upright = h - film.height() >= w - film.width();           // the room is above and below
        at.set(film);
        if (upright) { at.top = Math.min(0, film.top); at.bottom = Math.max(h, film.bottom); at.left = -w * 0.06f; at.right = w * 1.06f; }
        else { at.left = Math.min(0, film.left); at.right = Math.max(w, film.right); at.top = -h * 0.06f; at.bottom = h * 1.06f; }
        light.setAlpha(graffiti ? 178 : 215);
        c.drawBitmap(spread, null, at, light);
        light.setAlpha(255);
        // it fades with the distance from the film
        if (upright) {
            fall(c, true, 0, film.top, 0, 0, w, film.top);
            fall(c, true, h, film.bottom, 0, film.bottom, w, h);
        } else {
            fall(c, false, 0, film.left, 0, 0, film.left, h);
            fall(c, false, w, film.right, film.right, 0, w, h);
        }
    }

    private void fall(Canvas c, boolean upright, float far, float near, float l, float t, float r, float b) {
        if (r - l < 1 || b - t < 1) return;
        int end = graffiti ? 0x8A000000 : 0xD8000000;
        shade.setShader(upright ? new LinearGradient(0, near, 0, far, 0x18000000, end, Shader.TileMode.CLAMP)
                : new LinearGradient(near, 0, far, 0, 0x18000000, end, Shader.TileMode.CLAMP));
        c.drawRect(l, t, r, b, shade);
    }
}
