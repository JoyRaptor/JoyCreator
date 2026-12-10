package com.fadcam.gadgets;

/**
 * Compass sums for the capture compass gadget (P090). Plain Java, tested on the PC
 * ({@code tools/jvm-harness/GadgetMathTest.java}).
 *
 * <p>The heading is the way the CAMERA looks (out of the back of the phone), not the way the top
 * of the phone points, so a phone held upright to film still reads true. When the phone lies flat
 * the camera looks at the floor and has no heading; then the top of the phone is used.</p>
 */
public final class HeadingMath {

    private HeadingMath() {}

    /** Below this much sideways length the camera is looking (nearly) straight up or down. */
    static final double FLAT_LIMIT = 0.35;

    /** Any angle folded into [0, 360). */
    public static float wrap360(float deg) {
        float d = deg % 360f;
        if (d < 0f) d += 360f;
        if (d >= 360f) d -= 360f;
        return d;
    }

    /** The short way from {@code from} to {@code to}, in (-180, 180]. 359 to 1 is +2, not -358. */
    public static float shortest(float from, float to) {
        float d = wrap360(to) - wrap360(from);
        if (d > 180f) d -= 360f;
        if (d <= -180f) d += 360f;
        return d;
    }

    /**
     * One smoothing step: move {@code alpha} of the short way from the shown heading toward the
     * new reading. A negative {@code shown} means nothing shown yet, so the reading is taken as is.
     */
    public static float smooth(float shown, float reading, float alpha) {
        if (shown < 0f) return wrap360(reading);
        return wrap360(shown + shortest(shown, reading) * alpha);
    }

    /**
     * The camera's heading from a 3x3 row-major rotation matrix (device to world: East, North, Up),
     * as {@code SensorManager.getRotationMatrixFromVector} gives it. Degrees clockwise from north.
     */
    public static float cameraHeading(float[] r) {
        // The back camera looks along the device's -Z.
        double east = -r[2];
        double north = -r[5];
        if (Math.hypot(east, north) < FLAT_LIMIT) {
            // Lying flat: use the top of the phone (+Y) instead.
            east = r[1];
            north = r[4];
        }
        return wrap360((float) Math.toDegrees(Math.atan2(east, north)));
    }

    private static final String[] POINTS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    /** The nearest of the eight compass points. */
    public static String cardinal(float deg) {
        int i = (int) Math.floor((wrap360(deg) + 22.5f) / 45f) % 8;
        return POINTS[i];
    }
}
