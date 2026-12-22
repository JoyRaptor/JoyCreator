package com.fadcam.ui.faditor.tools.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.type.Type;

/**
 * VOX-3a: an effect card's own progress: a lit bar that glides to the real figure, a glint moving along it so a slow
 * minute still looks alive, and the time left once there is enough done to say. It reads its numbers itself, so the
 * card is not rebuilt as they change.
 */
@SuppressLint("ViewConstructor")
final class BakeBar extends View {
    interface Fraction { float get(); }
    interface Spent { long ms(); }

    private final Fraction fraction;
    private final Spent spent;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int accent = ObjectDrawer.Kit.accent();
    private float shown;
    private String said = "";

    BakeBar(@NonNull Context ctx, @NonNull Fraction fraction, @NonNull Spent spent) {
        super(ctx);
        this.fraction = fraction;
        this.spent = spent;
        shown = Math.max(0f, fraction.get());
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round(dp(30))); }

    @Override protected void onDraw(@NonNull Canvas c) {
        float f = fraction.get(), w = getWidth(), t = dp(4), b = dp(10), r = (b - t) / 2f;
        shown += (Math.max(0f, f) - shown) * 0.08f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Studio.OFF);
        c.drawRoundRect(0, t, w, b, r, r, paint);
        float x = Math.max(b - t, w * shown);
        paint.setShader(new LinearGradient(0, 0, w, 0, accent, PairSwitch.mix(accent, Studio.INK, 0.4f), Shader.TileMode.CLAMP));
        c.drawRoundRect(0, t, x, b, r, r, paint);
        float glint = (android.os.SystemClock.uptimeMillis() % 1800) / 1800f * (x + dp(60)) - dp(30);
        paint.setShader(new LinearGradient(glint - dp(30), 0, glint + dp(30), 0,
                new int[]{0x00FFFFFF, 0x99FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(0, t, x, b, r, r, paint);
        paint.setShader(null);

        long left = RunTime.left(f, spent.ms());
        int pct = Math.round(Math.max(0f, f) * 100f);
        String words = f < 0 ? getContext().getString(R.string.vox3_bar_start)
                : left < 0 ? getContext().getString(R.string.vox3_bar_pct, pct)
                : getContext().getString(R.string.vox3_bar_left, pct, CleanUpPreview.span(getContext(), left));
        if (!words.equals(said)) {
            said = words;
            setContentDescription(words);
        }
        paint.setTypeface(Type.body(getContext(), Type.SEMIBOLD));
        paint.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 11,
                getResources().getDisplayMetrics()));
        paint.setColor(Studio.DRAWER_LABEL);
        c.drawText(words, 0, dp(25), paint);
        postInvalidateOnAnimation();
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
}
