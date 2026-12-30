package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.ui.faditor.Studio;

/**
 * Two cameras at once, drawn small: the film's shape with the small camera's picture where the film will have it, in its
 * size, with its edge and corners. The same sums as the film's own drawing ({@link BothRule}), so what is set is what is seen.
 */
final class BothSketch extends View {
    /** The film the sketch stands for: full HD on a screen of three pixels to the dp. */
    private static final int FILM_SHORT = 1080, FILM_LONG = 1920;
    private static final float FILM_DP = 3f;

    private final SharedPreferencesManager prefs;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean sideways;

    BothSketch(@NonNull Context c, boolean sideways) {
        super(c);
        prefs = SharedPreferencesManager.getInstance(c);
        this.sideways = sideways;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onMeasure(int w, int h) {
        float d = getResources().getDisplayMetrics().density;
        setMeasuredDimension(resolveSize(Math.round((sideways ? 160 : 68) * d), w), Math.round((sideways ? 90 : 120) * d));
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        DualCameraConfig k = prefs.getDualCameraConfig();
        int fw = sideways ? FILM_LONG : FILM_SHORT, fh = sideways ? FILM_SHORT : FILM_LONG;
        float s = Math.min(getWidth() / (float) fw, getHeight() / (float) fh);
        float w = fw * s, h = fh * s, line = Math.max(1f, getResources().getDisplayMetrics().density);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Studio.PANEL);
        canvas.drawRoundRect(0, 0, w, h, w * 0.03f, w * 0.03f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(line);
        paint.setColor(Studio.INK_FAINT);
        canvas.drawRoundRect(line / 2, line / 2, w - line / 2, h - line / 2, w * 0.03f, w * 0.03f, paint);

        float[] r = BothRule.seat(Math.round(w), Math.round(h), fw, fh, k.getPipPosition(), k.getPipSize(), k.getPipMarginDp() * FILM_DP);
        // As the film draws it: corners of 8% and a white edge of 2% of the small picture's short side.
        float side = Math.min(r[2] - r[0], r[3] - r[1]), round = k.isRoundPipCorners() ? side * 0.08f : 0f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Studio.ARMED);
        paint.setAlpha(150);
        canvas.drawRoundRect(r[0], r[1], r[2], r[3], round, round, paint);
        paint.setAlpha(255);
        if (k.isShowPipBorder()) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.5f, side * 0.02f));
            paint.setColor(0xFFFFFFFF);
            canvas.drawRoundRect(r[0], r[1], r[2], r[3], round, round, paint);
        }
    }
}
