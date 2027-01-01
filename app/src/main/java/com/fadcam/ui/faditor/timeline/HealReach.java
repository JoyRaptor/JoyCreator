package com.fadcam.ui.faditor.timeline;

/**
 * How near a cut the playhead must be for Split to offer to join it instead: what looks like standing on the cut.
 * That is a width on the screen, so it is less time the further the timeline is zoomed in; a quarter of a second at
 * most, and never under one picture, or a playhead one picture beside the cut could not be told from it.
 */
public final class HealReach {

    private static final float NEAR_DP = 8f;
    private static final long MOST_MS = 250L;

    private HealReach() { }

    public static long ms(double msPerPixel, float density, float fps) {
        long picture = (long) Math.ceil(1000.0 / Math.max(1f, fps));
        return Math.max(picture, Math.min(MOST_MS, Math.round(NEAR_DP * density * msPerPixel)));
    }
}
