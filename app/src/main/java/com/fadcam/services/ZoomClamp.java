package com.fadcam.services;

/**
 * Keeps a zoom ratio inside the open camera's CONTROL_ZOOM_RATIO_RANGE. The recorder set the saved (or default) ratio on
 * a take's request unchecked: with the ultra-wide picked as its own camera (Tab S8, camera 2, range 1.0-8.0) the
 * default 0.5 for wide-angle lenses went out, the camera failed with device error 4 and the take was left 0.0 s
 * (queue 289/298). The preview path already clamped. Pure Java so tools/capture-tests can check it.
 */
public final class ZoomClamp {
    private ZoomClamp() {}

    /** {@code ratio} kept within [lower, upper]; with no usable range the ratio is returned as it was. */
    public static float clamp(float ratio, Float lower, Float upper) {
        if (lower == null || upper == null || Float.isNaN(lower) || Float.isNaN(upper) || lower > upper) return ratio;
        if (Float.isNaN(ratio)) return lower;
        return Math.max(lower, Math.min(upper, ratio));
    }
}
