package com.fadcam.ui.nav;

import androidx.annotation.NonNull;

/**
 * Where a held floor word's children sit, and which one a finger is over (NAV_SPEC P4). Pure Java
 * in plain pixels, host-tested by {@code tools/jvm-harness/run-floorfan.sh}.
 *
 * <p>The children arc out above the thumb on a fixed radius, so the same child is always the same
 * reach. The arc leans toward the middle of the screen: a word at the right edge fans up and to the
 * left, one at the left edge up and to the right (the left-hand mirror), the middle word straight
 * up, its centre child directly above the thumb. If the arc would leave the screen, the whole arc
 * slides in, keeping its shape.</p>
 */
public final class FanGeometry {

    /** At most this many children per word: more would not fit a phone's width without overlap. */
    public static final int MAX_ITEMS = 4;
    public static final float RADIUS_DP = 140f;
    public static final float STEP_DEG = 36f;
    public static final float MAX_TILT_DEG = 40f;
    /** The arc stays between this angle and its mirror (90 is straight up), well clear of the floor. */
    public static final float MAX_ANGLE_DEG = 155f;
    /** A child's footprint: its disc and its label under it. */
    public static final float ITEM_W_DP = 60f, ITEM_H_DP = 60f;
    public static final float MARGIN_DP = 8f;
    /** Every child stays at least this far above the thumb, so letting go on the word itself picks nothing. */
    public static final float DEAD_DP = 44f;
    /** A child is picked within this distance of its centre. */
    public static final float HIT_DP = 44f;

    private FanGeometry() {}

    /**
     * The children's centres, {x0, y0, x1, y1, ...}, left to right, in the anchor's pixel space.
     *
     * @param n       how many children (clamped to 1..{@link #MAX_ITEMS})
     * @param ax      where the hold began
     * @param w       the space's width and height
     * @param density pixels per dp
     */
    @NonNull
    public static float[] layout(int n, float ax, float ay, float w, float h, float density) {
        n = Math.max(1, Math.min(MAX_ITEMS, n));
        float r = RADIUS_DP * density;
        float span = STEP_DEG * (n - 1);
        float lean = Math.max(-1f, Math.min(1f, (ax - w / 2f) / (w / 2f)));
        float centre = 90f + lean * MAX_TILT_DEG;          // 90 = straight up; more = leaning left
        float hi = centre + span / 2f, lo = centre - span / 2f;
        // Never down level with the thumb, where a child would sit on the floor row (or off the screen).
        if (hi > MAX_ANGLE_DEG) { lo -= hi - MAX_ANGLE_DEG; hi = MAX_ANGLE_DEG; }
        if (lo < 180f - MAX_ANGLE_DEG) { hi += (180f - MAX_ANGLE_DEG) - lo; lo = 180f - MAX_ANGLE_DEG; }
        float[] c = new float[n * 2];
        for (int i = 0; i < n; i++) {
            double a = Math.toRadians(hi - i * STEP_DEG);
            c[2 * i] = ax + (float) (r * Math.cos(a));
            c[2 * i + 1] = ay - (float) (r * Math.sin(a));
        }
        // Slide the whole arc inside the space.
        float hw = ITEM_W_DP * density / 2f, hh = ITEM_H_DP * density / 2f, m = MARGIN_DP * density;
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            minX = Math.min(minX, c[2 * i]);
            maxX = Math.max(maxX, c[2 * i]);
            minY = Math.min(minY, c[2 * i + 1]);
        }
        float dx = 0f;
        if (minX - hw < m) dx = m - (minX - hw);
        else if (maxX + hw > w - m) dx = (w - m) - (maxX + hw);
        float dy = minY - hh < m ? m - (minY - hh) : 0f;
        for (int i = 0; i < n; i++) {
            c[2 * i] += dx;
            c[2 * i + 1] += dy;
        }
        return c;
    }

    /**
     * Which child the finger at ({@code x}, {@code y}) is over, or -1: still on the word it held,
     * or out where no child is (letting go there cancels).
     */
    public static int hit(@NonNull float[] centres, float ax, float ay, float x, float y, float density) {
        // No separate dead zone is needed: every child sits a full radius from the word, far outside its pick distance.
        float best = HIT_DP * density;
        best *= best;
        int pick = -1;
        for (int i = 0; i < centres.length / 2; i++) {
            float d = dist2(x, y, centres[2 * i], centres[2 * i + 1]);
            if (d <= best) { best = d; pick = i; }
        }
        return pick;
    }

    private static float dist2(float x1, float y1, float x2, float y2) {
        float dx = x1 - x2, dy = y1 - y2;
        return dx * dx + dy * dy;
    }
}
