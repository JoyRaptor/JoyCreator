package com.fadcam.forensics.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import java.util.Locale;

/** The camera's picture in nine: grey where nothing was, the more cyan the more was seen there. */
final class PlacesView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int[] places = new int[9];

    PlacesView(@NonNull Context c) {
        super(c);
        text.setTypeface(Type.body(c, Type.SEMIBOLD));
        text.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
        text.setTextAlign(Paint.Align.CENTER);
    }

    void show(@NonNull int[] now) {
        places = now;
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int wide = Math.min(MeasureSpec.getSize(w), SheetKit.dp(getContext(), 420));
        setMeasuredDimension(wide, Math.round(wide * 9 / 16f));
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        int most = 1;
        for (int n : places) most = Math.max(most, n);
        float gap = SheetKit.dp(getContext(), 3), w = (getWidth() - 2 * gap) / 3, h = (getHeight() - 2 * gap) / 3, r = SheetKit.dp(getContext(), 8);
        for (int i = 0; i < 9; i++) {
            float x = i % 3 * (w + gap), y = i / 3 * (h + gap), t = places[i] == 0 ? 0 : 0.2f + 0.8f * places[i] / most;
            paint.setColor(androidx.core.graphics.ColorUtils.blendARGB(Studio.RAISED, Studio.ARMED, t));
            canvas.drawRoundRect(x, y, x + w, y + h, r, r, paint);
            if (places[i] == 0) continue;
            text.setColor(t > 0.55f ? Studio.ON_GO : Studio.INK);
            canvas.drawText(String.format(Locale.getDefault(), "%d", places[i]), x + w / 2, y + h / 2 - (text.ascent() + text.descent()) / 2, text);
        }
    }
}
