package com.fadcam.media;

/** Where on a camera's sensor the thing is that somebody tapped on the page. All in shares of the whole, 0 to 1. */
public final class FocusSpot {
    private FocusSpot() { }

    /**
     * @param x        on the page, from its left edge; @param y from its top
     * @param sensor   how far the sensor's picture is turned (SENSOR_ORIENTATION)
     * @param page     how far the page is turned: 0, 90, 180 or 270
     * @param mirrored the page shows it as a mirror does
     */
    public static float[] of(float x, float y, int sensor, int page, boolean front, boolean mirrored) {
        x = Math.max(0f, Math.min(1f, x));
        y = Math.max(0f, Math.min(1f, y));
        if (mirrored) x = 1f - x;
        int turned = Math.floorMod(front ? sensor + page : sensor - page, 360);
        if (turned == 90) return new float[]{y, 1f - x};
        if (turned == 180) return new float[]{1f - x, 1f - y};
        if (turned == 270) return new float[]{1f - y, x};
        return new float[]{x, y};
    }
}
