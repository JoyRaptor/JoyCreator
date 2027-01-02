package com.fadcam.ui.lobby.comic;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LightingColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/** The Library's panel: the newest things in slanted cells side by side, as one picture. */
public final class ComicCollage {

    private static final int W = 720, H = 560, ROWS = 3, GAP = 12, LEAN = 22;
    private static final float CELL = .31f;

    private ComicCollage() {}

    /** No larger than this on its long side: nine pictures stand on the page at once. */
    @Nullable
    public static Bitmap atMost(@Nullable Bitmap b, int px) {
        if (b == null) return null;
        int side = Math.max(b.getWidth(), b.getHeight());
        if (side <= px) return b;
        float s = px / (float) side;
        try {
            return Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)), Math.max(1, Math.round(b.getHeight() * s)), true);
        } catch (OutOfMemoryError e) {
            return b;
        }
    }

    /**
     * Paper is white, and a drawing on it would be the brightest thing on a dark page: the picture is shown through the
     * room's own light instead. One that is nearly black gets a little of that light, or its panel would be a hole.
     * Null: it is fine as it is.
     */
    @Nullable
    static ColorFilter tone(@NonNull Bitmap b, int room) {
        float all = 0;
        int n = 0, w = b.getWidth(), h = b.getHeight();
        try {
            for (int i = 0; i < 24; i++) for (int j = 0; j < 24; j++) {
                int c = b.getPixel(Math.min(w - 1, (int) ((i + .5f) * w / 24)), Math.min(h - 1, (int) ((j + .5f) * h / 24)));
                if (c >>> 24 < 30) continue;
                all += .299f * (c >> 16 & 255) + .587f * (c >> 8 & 255) + .114f * (c & 255);
                n++;
            }
        } catch (IllegalStateException kept) {             // a picture that lives on the graphics side cannot be asked
            return null;
        }
        if (n == 0) return null;
        float mean = all / n, r = (room >> 16 & 255) / 255f, g = (room >> 8 & 255) / 255f, u = (room & 255) / 255f;
        if (mean > BRIGHT) {
            float most = Math.max(.01f, Math.max(r, Math.max(g, u))), much = Math.min(.5f, (mean - BRIGHT) / (255 - BRIGHT) * .62f);
            float a = 1 - much + much * r / most, c = 1 - much + much * g / most, e = 1 - much + much * u / most;
            float light = Math.min(1, (BRIGHT + (mean - BRIGHT) * .22f) / mean / (.299f * a + .587f * c + .114f * e));
            return new LightingColorFilter(rgb(a * light, c * light, e * light), 0);
        }
        if (mean < DARK) {
            float much = (DARK - mean) / DARK * .22f;
            return new LightingColorFilter(0xFFFFFFFF, rgb(r * much, g * much, u * much));
        }
        return null;
    }

    private static final float BRIGHT = 142, DARK = 40;

    private static int rgb(float r, float g, float b) {
        return 0xFF000000 | Math.round(Math.min(1, r) * 255) << 16 | Math.round(Math.min(1, g) * 255) << 8 | Math.round(Math.min(1, b) * 255);
    }

    /** @param from the room's two colours: what has no picture yet is an empty place on its shelf */
    @Nullable
    public static Bitmap of(@NonNull List<Bitmap> all, int from, int to) {
        if (all.isEmpty()) return null;
        Bitmap out;
        try {
            out = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565);
        } catch (OutOfMemoryError e) {
            return null;
        }
        Canvas c = new Canvas(out);
        c.drawColor(0xFF08101F);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Path cell = new Path();
        Matrix m = new Matrix();
        float h = (H - GAP * (ROWS - 1)) / (float) ROWS, w = W * CELL;
        int[] turn = turns(w, h);
        int cell0 = 0;
        for (int row = 0; row < ROWS; row++) {
            float y = row * (h + GAP);
            for (int col = -1; col < 5; col++) {
                float x = col * (w + GAP) + (row % 2 == 0 ? w * .35f : w * .05f);
                if (x + w < -LEAN || x > W + LEAN) continue;
                int k = turn[cell0++];
                cell.rewind();
                cell.moveTo(x + LEAN, y);
                cell.lineTo(x + w + LEAN, y);
                cell.lineTo(x + w - LEAN, y + h);
                cell.lineTo(x - LEAN, y + h);
                cell.close();
                if (k >= all.size()) {
                    p.setShader(null);
                    p.setColorFilter(null);
                    p.setColor(androidx.core.graphics.ColorUtils.blendARGB(k % 2 == 0 ? from : to, 0xFF08101F, k % 3 == 0 ? .62f : .72f));
                    c.drawPath(cell, p);
                    continue;
                }
                Bitmap b = all.get(k);
                float s = Math.max((w + 2 * LEAN) / b.getWidth(), h / b.getHeight());
                m.setScale(s, s);
                m.postTranslate(x + w / 2 - b.getWidth() * s / 2, y + h / 2 - b.getHeight() * s / 2);
                android.graphics.BitmapShader sh = new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
                sh.setLocalMatrix(m);
                p.setShader(sh);
                p.setColor(0xFF000000);
                p.setColorFilter(tone(b, from));
                c.drawPath(cell, p);
            }
        }
        return out;
    }

    /** Which picture each cell gets, the newest where a narrow panel shows most: in the middle, under the words. */
    private static int[] turns(float w, float h) {
        java.util.List<float[]> cells = new java.util.ArrayList<>();
        for (int row = 0; row < ROWS; row++) for (int col = -1; col < 5; col++) {
            float x = col * (w + GAP) + (row % 2 == 0 ? w * .35f : w * .05f);
            if (x + w < -LEAN || x > W + LEAN) continue;
            cells.add(new float[]{cells.size(), (float) Math.hypot(x + w / 2 - W * .47f, (row * (h + GAP) + h / 2 - H * .66f) * 1.2f)});
        }
        int[] out = new int[cells.size()];
        java.util.Collections.sort(cells, (a, b) -> Float.compare(a[1], b[1]));
        for (int i = 0; i < cells.size(); i++) out[(int) cells.get(i)[0]] = i;
        return out;
    }

    /** A picture with nothing to see on it, such as an empty sheet of sprites: the room's own sign says more than a dark hole. */
    public static boolean nothingOn(@NonNull Bitmap b) { return on(b) == NOTHING; }

    /** Dark lines on clear paper, such as a sprite drawn in black: on a dark page nobody sees them unless there is light behind. */
    public static boolean wantsLight(@NonNull Bitmap b) { return on(b) == DARK_ON_CLEAR; }

    private static final int NOTHING = 0, SEEN = 1, DARK_ON_CLEAR = 2;

    private static int on(@NonNull Bitmap b) {
        if (android.os.Build.VERSION.SDK_INT >= 26 && b.getConfig() == Bitmap.Config.HARDWARE) return SEEN;
        int n = 96, few = 24, clear = 0, light = 0, dark = 0, black = 0;
        int[] px = new int[n * n];
        Bitmap small = Bitmap.createScaledBitmap(b, n, n, true);
        small.getPixels(px, 0, n, 0, 0, n, n);
        if (small != b) small.recycle();
        for (int c : px) {
            int a = c >>> 24, v = Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)) * a / 255;
            if (a < 40) clear++;
            else if (v > 80) light++;
            else {
                dark++;
                if (v <= 30) black++;
            }
        }
        if (clear < n * n / 4) return light + dark - black < few ? NOTHING : SEEN;      // a film or a page: it covers the wall itself
        if (light + dark < few) return NOTHING;
        return dark > 3 * light ? DARK_ON_CLEAR : SEEN;
    }
}
