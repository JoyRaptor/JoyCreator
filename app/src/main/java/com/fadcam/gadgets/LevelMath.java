package com.fadcam.gadgets;

/**
 * Spirit-level sums for the capture level gadget (P090). Plain Java, tested on the PC.
 *
 * <p>Input is the gravity reading in the phone's own axes (x right, y up the screen, z out of the
 * screen; an upright phone reads about (0, 9.8, 0)). Output angles are in degrees.</p>
 */
public final class LevelMath {

    private LevelMath() {}

    /** Past this much forward tilt the phone counts as lying flat (camera at the floor or sky). */
    public static final float FLAT_PITCH = 70f;
    /** Within this many degrees the picture counts as level (the bubble turns to "go"). */
    public static final float LEVEL_WITHIN = 0.6f;

    /**
     * How far the horizon leans, measured from the nearest upright or sideways hold, so the same
     * level works for portrait and landscape filming. Positive is the top of the phone leaning
     * left (counter-clockwise). Result in [-45, 45].
     */
    public static float roll(float gx, float gy) {
        float raw = (float) Math.toDegrees(Math.atan2(gx, gy));
        float nearest = Math.round(raw / 90f) * 90f;
        float r = raw - nearest;
        if (r > 45f) r -= 90f;
        if (r < -45f) r += 90f;
        return r;
    }

    /** Forward or back tilt: 0 with the camera looking at the horizon, 90 lying face up. */
    public static float pitch(float gx, float gy, float gz) {
        return (float) Math.toDegrees(Math.atan2(gz, Math.hypot(gx, gy)));
    }

    /** True when the phone lies (nearly) flat, so the roll has no meaning and the flat bubble is used. */
    public static boolean flat(float gx, float gy, float gz) {
        return Math.abs(pitch(gx, gy, gz)) > FLAT_PITCH;
    }

    /** Lying flat: how far the surface slopes left to right (x), the bubble's sideways reading. */
    public static float flatSlopeX(float gx, float gz) {
        return (float) Math.toDegrees(Math.atan2(gx, Math.abs(gz)));
    }

    /** Where the bubble sits in its tube, -1 (left end) .. 1 (right end), for {@code range} degrees each way. */
    public static float bubble(float deg, float range) {
        if (range <= 0f) return 0f;
        // The tube is drawn on the picture, so it turns with the phone: a counter-clockwise lean
        // (positive) lifts its right end, and the bubble floats up to the right.
        float b = deg / range;
        return Math.max(-1f, Math.min(1f, b));
    }

    /** True within {@link #LEVEL_WITHIN}. */
    public static boolean level(float deg) {
        return Math.abs(deg) <= LEVEL_WITHIN;
    }
}
