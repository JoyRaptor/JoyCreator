package com.fadcam.ui.faditor.tools.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.audio.fx.ToneProcessor;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

/** GEN-1: a button that draws the wave it plays, lit when it is the one in use. */
@SuppressLint("ViewConstructor")
final class WaveButton extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int wave;

    WaveButton(@NonNull Context ctx, int wave) {
        super(ctx);
        this.wave = wave;
    }

    void set(boolean lit) {
        setSelected(lit);
        invalidate();
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight(), m = 5 * d;
        int accent = ObjectDrawer.Kit.accent();
        p.setStyle(Paint.Style.FILL);
        p.setColor(isSelected() ? ObjectDrawer.Kit.onFill(accent) : ObjectDrawer.Kit.CTL);
        c.drawRoundRect(0, m, w, h - m, 8 * d, 8 * d, p);
        float l = w * 0.18f, r = w * 0.82f, mid = h / 2, a = h * 0.14f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(1.8f * d);
        p.setColor(isSelected() ? ObjectDrawer.Kit.inkOn(accent) : Studio.DRAWER_DIM);
        path.reset();
        if (wave == ToneProcessor.WHITE || wave == ToneProcessor.PINK) {
            java.util.Random rnd = new java.util.Random(wave == ToneProcessor.WHITE ? 7 : 21);
            int n = wave == ToneProcessor.WHITE ? 13 : 9;
            float at = 0;
            for (int i = 0; i <= n; i++) {
                float v = rnd.nextFloat() * 2 - 1;
                at = wave == ToneProcessor.WHITE ? v : at * 0.45f + v * 0.8f;
                float x = l + (r - l) * i / n;
                if (i == 0) path.moveTo(x, mid - at * a); else path.lineTo(x, mid - at * a);
            }
        } else for (int i = 0; i <= 48; i++) {
            double t = i / 48.0 * 1.5, q = t % 1, v;
            switch (wave) {
                case ToneProcessor.TRIANGLE: v = 1 - 4 * Math.abs((t + 0.25) % 1 - 0.5); break;
                case ToneProcessor.SQUARE: v = q < 0.5 ? 1 : -1; break;
                case ToneProcessor.SAW: v = 2 * ((t + 0.5) % 1) - 1; break;
                default: v = Math.sin(2 * Math.PI * t);
            }
            float x = l + (r - l) * i / 48f, y = (float) (mid - v * a);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        c.drawPath(path, p);
    }
}
