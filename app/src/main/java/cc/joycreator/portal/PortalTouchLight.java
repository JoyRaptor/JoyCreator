package cc.joycreator.portal;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Light under the finger on the keys, as on the trackpad, and a flash the moment a key counts: a finger covers the key, not
 * the light. It lies over the page (its overlay) and takes no touch. The effects are the ones of portal/ui/kit.js.
 */
final class PortalTouchLight extends Drawable {
    private static final int[] COLORS = {PortalSkin.PINK, PortalSkin.VIOLET, PortalSkin.BLUE};
    private static final long FLASH_MS = 620;

    private static final class Flash {
        final float x, y;
        final long from = SystemClock.uptimeMillis();
        final float[][] ways;

        Flash(float x, float y, float[][] ways) {
            this.x = x;
            this.y = y;
            this.ways = ways;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Random any = new Random();
    private final List<Flash> flashes = new ArrayList<>();
    private final float dp;
    private final boolean still;
    private float x, y, glow;
    private boolean down;
    /** The key under the finger: the light comes out from behind it, so that its letters stay clear. */
    private final RectF key = new RectF();
    private final Path cap = new Path(), round = new Path();
    /** circuit, connect, halo, rings, comet, dots or wall: what he chose for his trackpad. */
    private String style = "circuit";

    PortalTouchLight(float dp, boolean still) {
        this.dp = dp;
        this.still = still;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void style(String s) {
        style = s;
    }

    void finger(float x, float y) {
        this.x = x;
        this.y = y;
        down = true;
        invalidateSelf();
    }

    /** The key the finger came down on, or nothing. */
    void key(float left, float top, float right, float bottom, float corner) {
        key.set(left, top, right, bottom);
        cap.rewind();
        round.rewind();
        if (key.isEmpty()) return;
        cap.addRoundRect(key, corner, corner, Path.Direction.CW);
        round.setFillType(Path.FillType.EVEN_ODD);          // all but the key
        round.addPath(cap);
        round.addRect(key.left - 400 * dp, key.top - 400 * dp, key.right + 400 * dp, key.bottom + 400 * dp, Path.Direction.CW);
    }

    void lift() {
        down = false;
        invalidateSelf();
    }

    /** That counted. */
    void flash(float x, float y) {
        boolean lines = style.equals("circuit") || style.equals("connect") || style.equals("wall");
        float[][] ways = new float[lines && !still ? 11 : 0][];
        for (int i = 0; i < ways.length; i++) {
            float[] p = ways[i] = new float[10];
            p[0] = x;
            p[1] = y;
            int turn = any.nextInt(8);
            for (int k = 2; k < 10; k += 2) {
                float l = (14 + any.nextInt(26)) * dp;
                p[k] = p[k - 2] + (float) Math.cos(turn * Math.PI / 4) * l;
                p[k + 1] = p[k - 1] + (float) Math.sin(turn * Math.PI / 4) * l;
                turn += any.nextBoolean() ? 1 : -1;
            }
        }
        flashes.add(new Flash(x, y, ways));
        invalidateSelf();
    }

    /** Whether there is more to draw after this picture. */
    boolean busy() {
        return down && glow < .99f || !down && glow > 0 || !flashes.isEmpty();
    }

    @Override public void draw(@NonNull Canvas c) {
        glow += ((down ? 1 : 0) - glow) * (still ? 1 : .22f);
        if (!down && glow < .02f) glow = 0;
        if (glow > 0) {
            spot(c, x, y, 74 * dp, PortalSkin.VIOLET, .42f * glow);
            spot(c, x, y, 42 * dp, PortalSkin.PINK, .5f * glow);
        }
        long now = SystemClock.uptimeMillis();
        for (Iterator<Flash> i = flashes.iterator(); i.hasNext(); ) {
            Flash f = i.next();
            float u = (now - f.from) / (float) FLASH_MS;
            if (u >= 1) i.remove();
            else flash(c, f, u);
        }
    }

    private void flash(Canvas c, Flash f, float u) {
        float a = 1 - u;
        spot(c, f.x, f.y, 70 * dp, PortalSkin.PINK, .7f * a);
        if (still) return;
        paint.setStyle(Paint.Style.STROKE);
        if (!style.equals("halo")) ring(c, f, 14 + 62 * (1 - a * a), .4f + 2.6f * a, 0xFFFF9CC8, a);
        if (style.equals("rings")) {
            for (int k = 1; k < 3; k++) {
                float v = (u - .13f * k) / (1 - .13f * k);
                if (v > 0) ring(c, f, 12 + 74 * v, 2.4f, COLORS[k], 1 - v);
            }
        }
        if (style.equals("dots")) {
            paint.setStyle(Paint.Style.FILL);
            for (int k = 0; k < 36; k++) {
                double turn = k * 2.4;
                float r = (float) Math.sqrt(k + 1) * 11 * dp * (.5f + .6f * u);
                paint.setColor(COLORS[k % 3]);
                paint.setAlpha(Math.round(255 * a));
                c.drawCircle(f.x + (float) Math.cos(turn) * r, f.y + (float) Math.sin(turn) * r, (1 + 3 * a) * dp, paint);
            }
        }
        for (int i = 0; i < f.ways.length; i++) {
            float[] p = f.ways[i];
            float gone = Math.min(4, u * 9);
            path.rewind();
            path.moveTo(p[0], p[1]);
            for (int k = 1; k <= Math.ceil(gone); k++) {
                float part = Math.min(1, gone - k + 1);
                path.lineTo(p[2 * k - 2] + (p[2 * k] - p[2 * k - 2]) * part, p[2 * k - 1] + (p[2 * k + 1] - p[2 * k - 1]) * part);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * dp);
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(p[0], p[1], p[8], p[9] + .1f, new int[]{0xFFFFFFFF, COLORS[i % 3], COLORS[(i + 1) % 3]},
                    null, Shader.TileMode.CLAMP));
            paint.setAlpha(Math.round(255 * a));
            c.drawPath(path, paint);
            paint.setShader(null);
            if (gone < 4) continue;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(COLORS[(i + 1) % 3]);
            paint.setAlpha(Math.round(255 * a));
            c.drawCircle(p[8], p[9], 2.4f * dp, paint);
        }
    }

    private void ring(Canvas c, Flash f, float r, float wide, int color, float a) {
        paint.setStrokeWidth(wide * dp);
        paint.setColor(color);
        paint.setAlpha(Math.round(255 * a));
        c.drawCircle(f.x, f.y, r * dp, paint);
    }

    /** Light from behind the key: full around it, and on it only so much that its letters stay clear. */
    private void spot(Canvas c, float x, float y, float r, int color, float a) {
        if (key.isEmpty()) {
            disc(c, x, y, r, color, a);
            return;
        }
        int all = c.save();
        c.clipPath(round);
        disc(c, x, y, r, color, a);
        c.restoreToCount(all);
        c.save();
        c.clipPath(cap);
        disc(c, x, y, r, color, .2f * a);
        c.restoreToCount(all);
    }

    private void disc(Canvas c, float x, float y, float r, int color, float a) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        paint.setShader(new RadialGradient(x, y, r, color, color & 0xFFFFFF, Shader.TileMode.CLAMP));
        paint.setAlpha(Math.round(255 * a));
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }

    @Override public void setAlpha(int alpha) { }

    @Override public void setColorFilter(@Nullable ColorFilter f) { }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
