package cc.joycreator.portal;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.annotation.Nullable;
import androidx.core.graphics.PathParser;

/**
 * A program's picture as it stands on a key: without the empty margin some have, rounded where it fills its square, with a
 * thin light edge where it is too dark for a dark key; and the two colours the key takes from it. Those are always dark,
 * so that a blue sign on a blue key still stands out. A folder is our own, in the computer's colours.
 */
final class PortalProgramPic {
    /** Pictures are kept at this size. */
    static final int SIDE = 128;
    private static final int TOP = 0xFF2C254A, BOTTOM = 0xFF1B1634, EDGE = 0xCCB9A6FF;
    private static final int[] OWN = {0xFF1FD6A5, 0xFF22B8D8, 0xFF38C8FF};
    private static final String FOLDER = "M2.3 7.3a2.7 2.7 0 0 1 2.7-2.7h3.8c.7 0 1.4.3 1.9.8l1.6 1.6H19a2.7 2.7 0 0 1 2.7 2.7v7.4"
            + "a2.7 2.7 0 0 1-2.7 2.7H5a2.7 2.7 0 0 1-2.7-2.7z";

    final Bitmap bitmap;
    /** The key's upper and lower colour, and the same a little lighter for the one in front. */
    final int top, bottom, topFront, bottomFront;

    private PortalProgramPic(Bitmap bitmap, int color) {
        this.bitmap = bitmap;
        top = Look.tint(TOP, color, 96);
        bottom = Look.tint(BOTTOM, color, 52);
        topFront = Look.tint(0xFF463B75, color, 142);
        bottomFront = Look.tint(0xFF2D2552, color, 84);
    }

    /** What is seen of a picture, `n` by `n`, colours as Android gives them. */
    static final class Look {
        int left, top, right = -1, bottom = -1;
        /** It fills its square to the corners. */
        boolean full;
        /** Most of it is so dark that it would sink into the key. */
        boolean dark;
        /** Its strongest colour; 0 when it is gray, black or white. */
        int color;

        Look(int[] px, int n) {
            left = top = n;
            double r = 0, g = 0, b = 0, weight = 0, seen = 0, low = 0;
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    int p = px[y * n + x], a = p >>> 24;
                    if (a > 24) {
                        left = Math.min(left, x);
                        right = Math.max(right, x);
                        top = Math.min(top, y);
                        bottom = Math.max(bottom, y);
                    }
                    if (a < 128) continue;
                    int R = p >> 16 & 255, G = p >> 8 & 255, B = p & 255;
                    int hi = Math.max(R, Math.max(G, B)), lo = Math.min(R, Math.min(G, B));
                    double full = hi == 0 ? 0 : (hi - lo) / (double) hi, w = full * full * hi / 255;
                    r += R * w;
                    g += G * w;
                    b += B * w;
                    weight += w;
                    seen++;
                    if (.3 * R + .59 * G + .11 * B < 62) low++;
                }
            }
            if (right < 0 || seen == 0) return;
            float wide = right - left + 1, tall = bottom - top + 1;
            int in = Math.max(1, n / 48);
            full = wide / tall > .9f && wide / tall < 1.1f && wide > 4 * in
                    && solid(px, n, left + in, top + in) && solid(px, n, right - in, top + in)
                    && solid(px, n, left + in, bottom - in) && solid(px, n, right - in, bottom - in);
            dark = low / seen > .5;
            if (weight / seen > .03) {
                color = 0xFF000000 | (int) Math.round(r / weight) << 16 | (int) Math.round(g / weight) << 8
                        | (int) Math.round(b / weight);
            }
        }

        private static boolean solid(int[] px, int n, int x, int y) {
            return px[y * n + x] >>> 24 > 200;
        }

        boolean empty() {
            return right < 0;
        }

        /** A little of `color` in `base`, no brighter than `most`. */
        static int tint(int base, int color, int most) {
            if (color == 0) return base;
            int hi = Math.max(1, Math.max(color >> 16 & 255, Math.max(color >> 8 & 255, color & 255))), out = 0xFF000000;
            for (int s = 16; s >= 0; s -= 8) {
                float from = base >> s & 255, to = (color >> s & 255) * most / (float) hi;
                out |= Math.round(from + (to - from) * .62f) << s;
            }
            return out;
        }
    }

    /** Null when there is nothing to see in it. */
    @Nullable
    static PortalProgramPic of(Bitmap from) {
        int n = SIDE;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        // Made smaller by halves: from 256 in one step, thin lines break.
        Bitmap small = from;
        while (small.getWidth() > 2 * n) small = Bitmap.createScaledBitmap(small, small.getWidth() / 2, Math.max(1, small.getHeight() / 2), true);
        Bitmap whole = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        new Canvas(whole).drawBitmap(small, null, new RectF(0, 0, n, n), paint);
        int[] px = new int[n * n];
        whole.getPixels(px, 0, n, 0, 0, n, n);
        Look look = new Look(px, n);
        if (look.empty()) return null;

        float wide = look.right - look.left + 1, tall = look.bottom - look.top + 1, room = n * .92f;
        float by = room / Math.max(wide, tall), sx = small.getWidth() / (float) n, sy = small.getHeight() / (float) n;
        RectF to = new RectF((n - wide * by) / 2, (n - tall * by) / 2, (n + wide * by) / 2, (n + tall * by) / 2);
        android.graphics.Matrix put = new android.graphics.Matrix();
        put.setRectToRect(new RectF(look.left * sx, look.top * sy, (look.right + 1) * sx, (look.bottom + 1) * sy), to,
                android.graphics.Matrix.ScaleToFit.FILL);
        Bitmap made = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(made);
        if (look.full) {
            // Cut by its own paint: a clip has rough edges.
            android.graphics.BitmapShader cloth = new android.graphics.BitmapShader(small, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            cloth.setLocalMatrix(put);
            paint.setShader(cloth);
            c.drawRoundRect(to, n * .22f, n * .22f, paint);
            paint.setShader(null);
        } else {
            c.drawBitmap(small, put, paint);
        }
        return new PortalProgramPic(look.dark ? edged(made, paint) : made, look.color);
    }

    private static Bitmap edged(Bitmap in, Paint paint) {
        Bitmap out = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            c.drawBitmap(in, (float) Math.cos(a) * SIDE * .032f, (float) Math.sin(a) * SIDE * .032f, paint);
        }
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        paint.setColor(EDGE);
        c.drawRect(0, 0, SIDE, SIDE, paint);
        paint.setXfermode(null);
        paint.setColor(0xFF000000);
        c.drawBitmap(in, 0, 0, paint);
        return out;
    }

    /** Our folder, in the computer's colours; in our own where it has none yet. */
    static PortalProgramPic folder(@Nullable int[] stops) {
        int[] colors = stops == null || stops.length == 0 ? OWN : stops.length == 1 ? new int[]{stops[0], stops[0]} : stops;
        Bitmap made = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(made);
        float by = SIDE * .92f / 19.4f;
        c.translate(SIDE / 2f - 12 * by, SIDE / 2f - 12.15f * by);
        c.scale(by, by);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(2, 3, 22, 21, colors, null, Shader.TileMode.CLAMP));
        Path path = PathParser.createPathFromPathData(FOLDER);
        c.drawPath(path, paint);
        paint.setShader(null);
        paint.setColor(0x3DFFFFFF);                          // its front
        c.drawRoundRect(2.3f, 9.6f, 21.7f, 19.7f, 2.7f, 2.7f, paint);
        return new PortalProgramPic(made, colors[colors.length / 2]);
    }
}
