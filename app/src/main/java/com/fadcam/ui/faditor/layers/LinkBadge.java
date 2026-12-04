package com.fadcam.ui.faditor.layers;

import android.graphics.Canvas;
import android.graphics.Paint;

import androidx.annotation.NonNull;

/** The chain badge: two interlocked rings at a block's top-right corner, for anything linked. */
public final class LinkBadge {

    private LinkBadge() {}

    /** Draws with {@code paint} (a stroke paint in the wanted colour) inside the block's right and top edges. */
    public static void draw(@NonNull Canvas canvas, @NonNull Paint paint, float right, float top, float density) {
        float r = 3.2f * density;
        float cy = top + 5.5f * density;
        float cx = right - 9f * density;
        canvas.drawCircle(cx - r * 0.7f, cy, r, paint);
        canvas.drawCircle(cx + r * 0.7f, cy, r, paint);
    }
}
