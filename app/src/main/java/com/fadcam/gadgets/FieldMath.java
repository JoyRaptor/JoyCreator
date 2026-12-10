package com.fadcam.gadgets;

/**
 * Metal-finder sums (P090): the magnetometer's field strength. Earth alone reads about 25-65 uT;
 * iron or a magnet nearby pushes it well past that. Plain Java, tested on the PC.
 */
public final class FieldMath {

    private FieldMath() {}

    /** The bar's full scale, microtesla. */
    public static final float BAR_FULL_UT = 200f;
    /** More than this above the resting field counts as "something metal" (the bar turns warm). */
    public static final float ALERT_ABOVE_UT = 30f;

    /** Field strength from the three axes, microtesla. */
    public static float strength(float x, float y, float z) {
        return (float) Math.sqrt((double) x * x + (double) y * y + (double) z * z);
    }

    /** The bar's fill, 0..1. */
    public static float barFill(float ut) {
        return Math.max(0f, Math.min(1f, ut / BAR_FULL_UT));
    }

    /** The resting field, learned slowly so a passing magnet barely moves it. Negative = not learned yet. */
    public static float rest(float rest, float ut) {
        if (rest < 0f) return ut;
        // Follow down quickly (a calmer spot), up very slowly (metal is a rise).
        float a = ut < rest ? 0.2f : 0.005f;
        return rest + (ut - rest) * a;
    }

    /** True when the field stands well above its resting value. */
    public static boolean alert(float ut, float rest) {
        return rest >= 0f && ut - rest > ALERT_ABOVE_UT;
    }
}
