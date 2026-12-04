package com.fadcam.ui.faditor.overlay;

import android.graphics.RectF;

/** Harness stub: only the Target interface the affine host writes through. */
public class PreviewHandlesOverlay {
    public interface Target {
        boolean frame(long timeMs, RectF outRect);
        float rotationDeg(long timeMs);
        float centerX(long timeMs);
        float centerY(long timeMs);
        float sizeFraction(long timeMs);
        RectF videoRect();
        void beginGesture();
        void moveTo(float normCx, float normCy, long timeMs);
        void scaleTo(float sizeFraction, long timeMs);
        void rotateTo(float deg, long timeMs);
        void commit(String what);
        default void onDoubleTapped() { }
    }
}
