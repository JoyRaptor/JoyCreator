package com.fadcam.ui.lobby.comic;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Paint that runs: how it lay, how it lies once it has dried, and when it came to each place. Made from a film of it, far smaller and smoother. */
final class ComicFlow {
    /** How long it runs. */
    static final long MS = 8000;
    /** How much of that time one place takes to change. */
    private static final float EDGE = .05f;

    private final int w, h;
    private final int[] wet, dry, now;
    private final byte[] when;

    private ComicFlow(int w, int h, int[] wet, int[] dry, int[] when) {
        this.w = w;
        this.h = h;
        this.wet = wet;
        this.dry = dry;
        this.when = new byte[when.length];
        for (int i = 0; i < when.length; i++) this.when[i] = (byte) (when[i] & 255);
        now = wet.clone();
    }

    @Nullable
    static ComicFlow read(@NonNull Resources r, @DrawableRes int wet, @DrawableRes int dry, @DrawableRes int when) {
        int[] size = new int[2];
        int[] a = pixels(r, wet, size), b = pixels(r, dry, size), c = pixels(r, when, size);
        return a == null || b == null || c == null || a.length != b.length || a.length != c.length ? null : new ComicFlow(size[0], size[1], a, b, c);
    }

    @Nullable
    private static int[] pixels(Resources r, int id, int[] size) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        Bitmap b = BitmapFactory.decodeResource(r, id, o);
        if (b == null) return null;
        int[] p = new int[b.getWidth() * b.getHeight()];
        b.getPixels(p, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        size[0] = b.getWidth();
        size[1] = b.getHeight();
        b.recycle();
        return p;
    }

    @NonNull
    Bitmap sheet() { return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); }

    /** How it lies at {@code t}, 0..1 of the way. */
    void at(float t, @NonNull Bitmap out) {
        int[] much = new int[256];                         // for each time of arrival: how far that place is, 0..256
        for (int i = 0; i < 256; i++) {
            float k = Math.max(0, Math.min(1, (t * (1 + EDGE) - i / 255f) / EDGE));
            much[i] = Math.round(k * k * (3 - 2 * k) * 256);
        }
        for (int i = 0; i < now.length; i++) {
            int k = much[when[i] & 255], a = wet[i], b = dry[i];
            if (k == 0) now[i] = a;
            else if (k == 256 || a == b) now[i] = b;
            else {
                int r = a >> 16 & 255, g = a >> 8 & 255, l = a & 255;
                r += ((b >> 16 & 255) - r) * k / 256;
                g += ((b >> 8 & 255) - g) * k / 256;
                l += ((b & 255) - l) * k / 256;
                now[i] = 0xFF000000 | r << 16 | g << 8 | l;
            }
        }
        out.setPixels(now, 0, w, 0, 0, w, h);
    }
}
