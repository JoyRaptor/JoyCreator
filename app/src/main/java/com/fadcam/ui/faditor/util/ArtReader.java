package com.fadcam.ui.faditor.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Matrix;
import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.exifinterface.media.ExifInterface;

import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * Reads a picture a person picked for a character or a sprite sheet (edge hunt 12-24): the right way up (a phone keeps a photo
 * as its sensor lies, with a note of the turn, and a photographed drawing came in on its side), no finer than asked, and
 * smaller yet when the phone has no room for that. Off the main thread for a big one.
 */
public final class ArtReader {
    /** Paint fainter than this is nothing (as the cutters have it). */
    private static final int FAINT = 10;

    private ArtReader() {}

    /** A picture read, and how big it was drawn ({@code bitmap} may be coarser): two parts read to other finenesses keep their proportions. */
    public static final class Art {
        public final Bitmap bitmap;
        public final int w, h;

        Art(Bitmap b, int coarser) {
            bitmap = b;
            w = b.getWidth() * coarser;
            h = b.getHeight() * coarser;
        }
    }

    /** The picture, its longer side under twice {@code side}; null when it is no picture. */
    @Nullable
    public static Bitmap read(@NonNull byte[] raw, int side) {
        Art a = read(raw, side, false);
        return a == null ? null : a.bitmap;
    }

    /** The same without its see-through edges, and as fine as if they had never been there; null too when nothing is painted on it. */
    @Nullable
    public static Bitmap readTrimmed(@NonNull byte[] raw, int side) {
        Art a = readArt(raw, side);
        return a == null ? null : a.bitmap;
    }

    /** As {@link #readTrimmed}, with how big it was. */
    @Nullable
    public static Art readArt(@NonNull byte[] raw, int side) {
        return read(raw, side, true);
    }

    @Nullable
    private static Art read(byte[] raw, int side, boolean trim) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        for (int sample = sampleFor(o.outWidth, o.outHeight, side); ; sample *= 2) {
            try {
                Bitmap b = decode(raw, sample);
                if (b == null) return null;
                if (!trim) return new Art(upright(b, raw), sample);
                Rect ink = ink(b);
                if (ink == null) return null;
                if (ink.width() == b.getWidth() && ink.height() == b.getHeight()) return new Art(upright(b, raw), sample);
                int finer = sampleFor(ink.width() * sample, ink.height() * sample, side);
                Bitmap fine = finer >= sample ? null : finer(raw, ink, sample, finer, o.outWidth, o.outHeight);
                return fine != null ? new Art(upright(fine, raw), finer)
                        : new Art(upright(Bitmap.createBitmap(b, ink.left, ink.top, ink.width(), ink.height()), raw), sample);
            } catch (OutOfMemoryError e) {
                if (Math.max(o.outWidth, o.outHeight) / sample < 64) throw e;
            }
        }
    }

    private static int sampleFor(int w, int h, int side) {
        int sample = 1;
        while (Math.max(w, h) / (sample * 2) >= side) sample *= 2;
        return sample;
    }

    @Nullable
    private static Bitmap decode(byte[] raw, int sample) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
    }

    /** Only the painted part, read again at its own fineness: a small drawing on a big empty canvas; null when the phone cannot. */
    @Nullable
    private static Bitmap finer(byte[] raw, Rect ink, int was, int sample, int w, int h) {
        Rect at = new Rect(Math.max(0, (ink.left - 1) * was), Math.max(0, (ink.top - 1) * was), Math.min(w, (ink.right + 1) * was), Math.min(h, (ink.bottom + 1) * was));   // (what fell between the coarse pixels too)
        try {
            @SuppressWarnings("deprecation") BitmapRegionDecoder d = BitmapRegionDecoder.newInstance(raw, 0, raw.length, false);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = d.decodeRegion(at, o);
            d.recycle();
            Rect in = b == null ? null : ink(b);                 // (the edge was found a few pixels wide)
            return in == null ? null : Bitmap.createBitmap(b, in.left, in.top, in.width(), in.height());
        } catch (IOException | RuntimeException e) {
            return null;                                          // (a kind this phone reads only whole)
        }
    }

    /** Where there is paint, or null when there is none. */
    @Nullable
    private static Rect ink(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), x0 = w, y0 = h, x1 = -1, y1 = -1;
        if (!b.hasAlpha()) return new Rect(0, 0, w, h);
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) if (row[x] >>> 24 > FAINT) {
                if (x < x0) x0 = x;
                if (x > x1) x1 = x;
                if (y < y0) y0 = y;
                y1 = y;
            }
        }
        return x1 < 0 ? null : new Rect(x0, y0, x1 + 1, y1 + 1);
    }

    /** True for a picture that says it is to be turned (or mirrored) when shown. */
    public static boolean turned(@NonNull byte[] raw) {
        return !turn(raw).isIdentity();
    }

    /** {@code b}, read from {@code raw}, the way up that says. */
    @NonNull
    private static Bitmap upright(@NonNull Bitmap b, byte[] raw) {
        Matrix m = turn(raw);
        return m.isIdentity() ? b : Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    @NonNull
    private static Matrix turn(byte[] raw) {
        Matrix m = new Matrix();
        try {
            ExifInterface e = new ExifInterface(new ByteArrayInputStream(raw));
            if (e.isFlipped()) m.postScale(-1, 1);
            if (e.getRotationDegrees() != 0) m.postRotate(e.getRotationDegrees());
        } catch (IOException | RuntimeException none) {
            // no such note in it: as it is
        }
        return m;
    }

    /** The turn of a picture kept somewhere, as {@link #upright} does it to a decoded one ({@code uri} is opened once more). */
    @NonNull
    public static Bitmap upright(@NonNull android.content.Context c, @NonNull android.net.Uri uri, @NonNull Bitmap b) {
        Matrix m = turnOf(c, uri);
        return m.isIdentity() ? b : Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true).copy(Bitmap.Config.ARGB_8888, true);
    }

    /** True when the picture at {@code uri} is shown lying down where its pixels stand, or the other way round. */
    public static boolean onItsSide(@NonNull android.content.Context c, @NonNull android.net.Uri uri) {
        float[] v = new float[9];
        turnOf(c, uri).getValues(v);
        return Math.abs(v[Matrix.MSCALE_X]) < 0.5f;
    }

    @NonNull
    private static Matrix turnOf(android.content.Context c, android.net.Uri uri) {
        Matrix m = new Matrix();
        try (java.io.InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) return m;
            ExifInterface e = new ExifInterface(in);
            if (e.isFlipped()) m.postScale(-1, 1);
            if (e.getRotationDegrees() != 0) m.postRotate(e.getRotationDegrees());
        } catch (IOException | RuntimeException none) {
            // no such note in it, or gone: as it is
        }
        return m;
    }
}
