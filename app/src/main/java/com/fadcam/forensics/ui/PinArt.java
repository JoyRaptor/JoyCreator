package com.fadcam.forensics.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;

import java.util.Random;

/** The pinboard look, drawn: a paper print torn off at the foot, a binder clip, tape, and the string the prints hang from. */
final class PinArt {
    private PinArt() {}

    /** From the top of a pinboard card to its paper: the clip stands out above it, the string runs behind the clip. */
    static final int ABOVE_DP = 16;
    private static final float STRING_DP = 7.5f;

    private abstract static class Art extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(@Nullable ColorFilter f) { paint.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Paper with a torn foot; the same {@code seed} tears the same way. */
    static final class Paper extends Art {
        private final Path path = new Path();
        private final float above, tooth;
        private int seed;

        Paper(@NonNull Context c) {
            above = SheetKit.dp(c, ABOVE_DP);
            tooth = SheetKit.dp(c, 3);
            paint.setColor(ContextCompat.getColor(c, R.color.detect_paper));
        }

        void tear(int seed) {
            this.seed = seed;
            onBoundsChange(getBounds());
            invalidateSelf();
        }

        @Override protected void onBoundsChange(@NonNull Rect b) {
            path.reset();
            if (b.isEmpty()) return;
            Random r = new Random(seed);
            path.moveTo(b.left, b.top + above);
            path.lineTo(b.right, b.top + above);
            float foot = b.bottom - tooth;
            path.lineTo(b.right, foot);
            for (float x = b.right; x > b.left; ) {
                x = Math.max(b.left, x - tooth * (0.5f + 1.6f * r.nextFloat()));
                path.lineTo(x, foot + tooth * (r.nextFloat() - 0.35f));
            }
            path.close();
        }

        @Override public void draw(@NonNull Canvas canvas) { canvas.drawPath(path, paint); }
    }

    /** A binder clip seen from the front: the pressed body, and its wire standing up. */
    static final class Clip extends Art {
        private final Path body = new Path();
        private final RectF wire = new RectF();
        private final int colour, metal;

        Clip(@NonNull Context c, boolean red) {
            colour = ContextCompat.getColor(c, red ? R.color.detect_clip_red : R.color.detect_clip_black);
            metal = ContextCompat.getColor(c, R.color.detect_clip_wire);
        }

        @Override public int getIntrinsicWidth() { return 48; }
        @Override public int getIntrinsicHeight() { return 56; }

        @Override public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            float w = b.width(), h = b.height(), x = b.left, y = b.top;
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(w * 0.075f);
            paint.setColor(metal);
            wire.set(x + w * 0.3f, y + h * 0.05f, x + w * 0.7f, y + h * 0.62f);
            canvas.drawRoundRect(wire, w * 0.18f, w * 0.18f, paint);
            paint.setStyle(Paint.Style.FILL);
            body.reset();
            body.moveTo(x + w * 0.16f, y + h * 0.46f);
            body.lineTo(x + w * 0.84f, y + h * 0.46f);
            body.lineTo(x + w, y + h * 0.93f);
            body.quadTo(x + w / 2, y + h * 1.02f, x, y + h * 0.93f);
            body.close();
            paint.setColor(colour);
            paint.setShader(new LinearGradient(x, y + h * 0.46f, x, y + h, new int[]{light(colour, 0.38f), colour, light(colour, 0.12f)},
                    new float[]{0, 0.35f, 1}, Shader.TileMode.CLAMP));
            canvas.drawPath(body, paint);
            paint.setShader(null);
            paint.setColor(light(colour, 0.5f));                 // the light along its folded edge
            canvas.drawRect(x + w * 0.2f, y + h * 0.47f, x + w * 0.8f, y + h * 0.5f, paint);
        }

        @ColorInt private static int light(int c, float t) { return ColorUtils.blendARGB(c, 0xFFFFFFFF, t); }
    }

    /** A strip of tape, its ends torn off or cut straight. */
    static final class Tape extends Art {
        private final Path path = new Path();
        private final boolean torn;

        Tape(@NonNull Context c, boolean torn) {
            this.torn = torn;
            paint.setColor(ContextCompat.getColor(c, R.color.detect_tape));
        }

        @Override public int getIntrinsicWidth() { return 96; }
        @Override public int getIntrinsicHeight() { return 40; }

        @Override protected void onBoundsChange(@NonNull Rect b) {
            path.reset();
            float bite = torn ? b.height() * 0.14f : 0;
            int teeth = 5;
            path.moveTo(b.left, b.top);
            path.lineTo(b.right, b.top);
            for (int i = 1; i <= teeth * 2; i++) path.lineTo(b.right - (i % 2 == 1 ? bite : 0), b.top + b.height() * i / (teeth * 2f));
            path.lineTo(b.left, b.bottom);
            for (int i = teeth * 2 - 1; i > 0; i--) path.lineTo(b.left + (i % 2 == 1 ? bite : 0), b.top + b.height() * i / (teeth * 2f));
            path.close();
        }

        @Override public void draw(@NonNull Canvas canvas) { canvas.drawPath(path, paint); }
    }

    /** One string along each row of prints, sagging a little between the clips that hold it. */
    static final class Strings extends RecyclerView.ItemDecoration {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Strings(@NonNull Context c) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1, SheetKit.dp(c, 1.2f)));
            paint.setColor(ContextCompat.getColor(c, R.color.detect_string));
        }

        @Override public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView wall, @NonNull RecyclerView.State state) {
            float sag = SheetKit.dp(wall.getContext(), 7);
            path.reset();
            float x = 0, y = 0;
            boolean open = false;
            for (int i = 0; i < wall.getChildCount(); i++) {
                View v = wall.getChildAt(i);
                if (!(v instanceof MomentCard)) continue;
                float at = v.getLeft() + v.getWidth() / 2f, top = v.getTop() + v.getTranslationY() + SheetKit.dp(wall.getContext(), STRING_DP);
                if (!open || top != y) {                        // a new row: finish the last one at the edge
                    if (open) path.quadTo((x + wall.getWidth()) / 2, y + sag, wall.getWidth(), y - sag / 2);
                    path.moveTo(0, top - sag / 2);
                    path.quadTo(at / 2, top + sag, at, top);
                    open = true;
                } else {
                    path.quadTo((x + at) / 2, top + sag, at, top);
                }
                x = at;
                y = top;
            }
            if (open) path.quadTo((x + wall.getWidth()) / 2, y + sag, wall.getWidth(), y - sag / 2);
            canvas.drawPath(path, paint);
        }
    }
}
