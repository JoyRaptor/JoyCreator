package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

/** What Screen will record: a small phone with a screen on it, standing on the wall. */
public final class CaptureStage extends View {
    private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint();
    private final RectF phone = new RectF();
    private final float d;
    @Nullable private Bitmap sample;
    private boolean tried;

    public CaptureStage(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1.5f * d);
        line.setColor(0x66CFCBE2);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { build(); }

    private void build() {
        if (!tried) {
            tried = true;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            try { sample = BitmapFactory.decodeResource(getResources(), R.drawable.capture_sample_screen, o); } catch (OutOfMemoryError ignored) { }
        }
        if (sample == null || getWidth() == 0) return;
        float h = getHeight() - 26 * d, w = h * sample.getWidth() / sample.getHeight();
        if (w > getWidth() - 40 * d) {
            w = getWidth() - 40 * d;
            h = w * sample.getHeight() / sample.getWidth();
        }
        if (h <= 0) return;
        float x = (getWidth() - w) / 2, y = (getHeight() - h) / 2;
        phone.set(x, y, x + w, y + h);
        Matrix m = new Matrix();
        m.setScale(w / sample.getWidth(), h / sample.getHeight());
        m.postTranslate(x, y);
        BitmapShader s = new BitmapShader(sample, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        s.setLocalMatrix(m);
        art.setShader(s);
        glow.setShader(new RadialGradient(phone.centerX(), phone.centerY(), h * 0.62f, 0x4D8A4DFF, 0x008A4DFF, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (phone.isEmpty()) return;
        float r = 20 * d;
        c.drawRect(0, 0, getWidth(), getHeight(), glow);
        c.drawRoundRect(phone, r, r, art);
        c.drawRoundRect(phone, r, r, line);
    }
}
