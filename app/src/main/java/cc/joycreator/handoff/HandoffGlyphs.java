package cc.joycreator.handoff;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;

import androidx.annotation.NonNull;

/**
 * The Banner Tow's letters (FX1-c), drawn once into one strip: each letter bold, in the leaving room's
 * gradient top to bottom (TextLab's own colours), with a soft dark edge so it reads over any room.
 * A space keeps its place in the banner but has nothing to draw.
 */
final class HandoffGlyphs {

    /** Pixels tall per letter: sharp at the banner's biggest (the title in the room, about 64 dp on a 3x phone is 192: the strip is upscaled a little there). */
    private static final int CELL = 128;

    @NonNull final Bitmap strip;
    /** Per letter: its left and right in the strip (0..1), and its width over its height (0: nothing to draw). */
    final float[] u0, u1, aspect;

    private HandoffGlyphs(@NonNull Bitmap strip, float[] u0, float[] u1, float[] aspect) {
        this.strip = strip;
        this.u0 = u0; this.u1 = u1; this.aspect = aspect;
    }

    @NonNull
    static HandoffGlyphs make(@NonNull String[] letters, int c1, int c2) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(CELL * .78f);
        p.setTypeface(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? Typeface.create(Typeface.DEFAULT, 900, false) : Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        int n = letters.length, pad = CELL / 8;
        int[] wd = new int[n];
        int total = 0;
        for (int i = 0; i < n; i++) {
            wd[i] = letters[i].trim().isEmpty() ? 0 : (int) Math.ceil(p.measureText(letters[i])) + 2 * pad;
            total += Math.max(1, wd[i]);
        }
        Bitmap b = Bitmap.createBitmap(Math.max(1, total), CELL, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint.FontMetrics fm = p.getFontMetrics();
        float base = CELL * .5f - (fm.ascent + fm.descent) * .5f;
        p.setShader(new LinearGradient(0f, base + fm.ascent * .8f, 0f, base, c1, c2, Shader.TileMode.CLAMP));
        p.setShadowLayer(CELL * .05f, 0f, CELL * .015f, 0x99000000);
        float[] u0 = new float[n], u1 = new float[n], aspect = new float[n];
        int x = 0;
        for (int i = 0; i < n; i++) {
            int w = Math.max(1, wd[i]);
            if (wd[i] > 0) c.drawText(letters[i], x + w * .5f, base, p);
            u0[i] = (x + .5f) / b.getWidth();
            u1[i] = (x + w - .5f) / b.getWidth();
            aspect[i] = wd[i] > 0 ? w / (float) CELL : 0f;
            x += w;
        }
        return new HandoffGlyphs(b, u0, u1, aspect);
    }
}
