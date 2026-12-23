package com.fadcam.ui.livepage;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/** The sound of the last seconds as bars that run to the left; the newest stands at the right edge. */
final class LevelView extends View {
    /** From here it is nearly, and from there really, too loud: the film would crackle. */
    static final float LOUD = 0.8f, TOO_LOUD = 0.98f;
    private static final float QUIETEST_DB = -54f;

    private final float[] all = new float[512];
    private int n;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean dim;

    LevelView(Context c) {
        super(c);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void add(float peak) {
        all[n++ % all.length] = peak;
        invalidate();
    }

    void clear() {
        java.util.Arrays.fill(all, 0f);
        invalidate();
    }

    void dim(boolean on) {
        dim = on;
        invalidate();
    }

    /** 0..1 as ears hear it, not as numbers rise. */
    static float height(float peak) {
        if (peak <= 0f) return 0f;
        return Math.max(0f, Math.min(1f, 1f - (float) (20 * Math.log10(peak)) / QUIETEST_DB));
    }

    @Override protected void onDraw(Canvas canvas) {
        float step = SheetKit.dp(getContext(), 6), w = SheetKit.dp(getContext(), 3), mid = getHeight() / 2f, most = getHeight() * 0.36f;
        paint.setStrokeWidth(w);
        int bars = Math.min(all.length, (int) (getWidth() / step));
        for (int i = 0; i < bars; i++) {
            float x = getWidth() - step * (i + 0.5f), peak = n - 1 - i < 0 ? 0f : all[(n - 1 - i) % all.length];
            paint.setColor(dim ? Studio.INK_OFF : peak >= TOO_LOUD ? Studio.DANGER : peak >= LOUD ? Studio.CAREFUL : Studio.ARMED);
            paint.setAlpha(dim ? 120 : Math.round(255 * Math.min(1f, 0.25f + 1.2f * (1f - i / (float) bars))));
            float h = Math.max(w / 4f, height(peak) * most);
            canvas.drawLine(x, mid - h, x, mid + h, paint);
        }
    }
}
