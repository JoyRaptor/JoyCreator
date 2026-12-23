package com.fadcam.ui.capture;

import com.fadcam.dualcam.DualCameraConfig.PipPosition;
import com.fadcam.dualcam.DualCameraConfig.PipSize;

/**
 * Two cameras at once: where the small camera's picture lies on the screen, and where a finger puts it. The same sums as
 * the recorder's own drawing (GLWatermarkRenderer.computePipGeometry), so the box is where the film has it. Plain Java.
 */
public final class BothRule {
    private BothRule() {}

    /**
     * {left, top, right, bottom} on a view of w by h.
     *
     * @param filmW    the film's width as it is watched (upright: less than its height)
     * @param filmH    and its height
     * @param marginPx the distance to the film's edge, in the film's own pixels
     */
    public static float[] seat(int w, int h, int filmW, int filmH, PipPosition at, PipSize size, float marginPx) {
        float s = Math.min(w / (float) filmW, h / (float) filmH);       // the film whole inside the view
        float fw = filmW * s, fh = filmH * s, x = (w - fw) / 2f, y = (h - fh) / 2f;
        float bw = fw * size.ratio, bh = fh * size.ratio;               // the small camera films in the same shape
        float m = marginPx / Math.min(filmW, filmH), mx = m * fw, my = m * fh;
        boolean left = at == PipPosition.TOP_LEFT || at == PipPosition.BOTTOM_LEFT;
        boolean top = at == PipPosition.TOP_LEFT || at == PipPosition.TOP_RIGHT;
        float l = left ? x + mx : x + fw - mx - bw, t = top ? y + my : y + fh - my - bh;
        return new float[]{l, t, l + bw, t + bh};
    }

    /** The corner a box let go with its middle at x, y belongs to. */
    public static PipPosition corner(float x, float y, int w, int h) {
        boolean left = x < w / 2f, top = y < h / 2f;
        return top ? left ? PipPosition.TOP_LEFT : PipPosition.TOP_RIGHT
                : left ? PipPosition.BOTTOM_LEFT : PipPosition.BOTTOM_RIGHT;
    }

    /** A pinch that began at {@code from} and has spread by {@code scale}: the nearest of the three sizes. */
    public static PipSize size(PipSize from, float scale) {
        float want = from.ratio * scale;
        PipSize best = from;
        for (PipSize s : PipSize.values()) if (Math.abs(s.ratio - want) < Math.abs(best.ratio - want)) best = s;
        return best;
    }
}
