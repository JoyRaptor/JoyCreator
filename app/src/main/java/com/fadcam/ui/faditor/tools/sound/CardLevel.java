package com.fadcam.ui.faditor.tools.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.audio.fx.EqLive;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

/** GEN-1: a thin light along a sound card that rises and falls with what the card lets out, so a stack shows where the sound goes. */
@SuppressLint("ViewConstructor")
final class CardLevel extends View {
    private final EqLive live;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int accent = ObjectDrawer.Kit.accent();
    private float shown;

    CardLevel(@NonNull Context ctx, @NonNull EqLive live) {
        super(ctx);
        this.live = live;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round(dp(10))); }

    @Override protected void onDraw(@NonNull Canvas c) {
        live.beat();
        float peak = live.takeLoudest(), w = getWidth(), y = getHeight() / 2f, r = dp(1.25f);
        // -48 dB to full scale along the card
        float want = peak <= 0 ? 0 : Math.max(0f, Math.min(1f, (float) (1 + 20 * Math.log10(peak) / 48)));
        shown = want > shown ? shown + (want - shown) * 0.6f : shown + (want - shown) * 0.09f;
        paint.setColor(Studio.alpha(Studio.INK, 0x12));
        c.drawRoundRect(0, y - r, w, y + r, r, r, paint);
        if (shown > 0.004f) {
            float x = w * shown;
            paint.setShader(new LinearGradient(0, 0, x, 0, Studio.alpha(accent, 0x90), accent, Shader.TileMode.CLAMP));
            c.drawRoundRect(0, y - r, x, y + r, r, r, paint);
            paint.setShader(null);
            paint.setColor(Studio.alpha(accent, 0x50));
            c.drawCircle(x, y, dp(4.5f), paint);
            paint.setColor(accent);
            c.drawCircle(x, y, dp(2.2f), paint);
        }
        if (shown > 0.004f || live.flowing()) postInvalidateOnAnimation();
        else postInvalidateDelayed(120);
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
}
