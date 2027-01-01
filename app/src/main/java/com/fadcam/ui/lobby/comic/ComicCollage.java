package com.fadcam.ui.lobby.comic;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/** The Library's panel: the newest things in slanted cells side by side, as one picture. */
public final class ComicCollage {

    private static final int W = 720, H = 560, ROWS = 3, GAP = 12, LEAN = 26;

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

    @Nullable
    public static Bitmap of(@NonNull List<Bitmap> all) {
        if (all.size() < 2) return null;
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
        float h = (H - GAP * (ROWS - 1)) / (float) ROWS, w = W * .42f;
        int k = 0;
        for (int row = 0; row < ROWS; row++) {
            float y = row * (h + GAP);
            for (int col = -1; col < 3; col++) {
                float x = col * (w + GAP) + (row % 2 == 0 ? w * .35f : w * .05f);
                if (x + w < -LEAN || x > W + LEAN) continue;
                Bitmap b = all.get(k++ % all.size());
                cell.rewind();
                cell.moveTo(x + LEAN, y);
                cell.lineTo(x + w + LEAN, y);
                cell.lineTo(x + w - LEAN, y + h);
                cell.lineTo(x - LEAN, y + h);
                cell.close();
                float s = Math.max((w + 2 * LEAN) / b.getWidth(), h / b.getHeight());
                m.setScale(s, s);
                m.postTranslate(x + w / 2 - b.getWidth() * s / 2, y + h / 2 - b.getHeight() * s / 2);
                android.graphics.BitmapShader sh = new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
                sh.setLocalMatrix(m);
                p.setShader(sh);
                c.drawPath(cell, p);
            }
        }
        return out;
    }
}
