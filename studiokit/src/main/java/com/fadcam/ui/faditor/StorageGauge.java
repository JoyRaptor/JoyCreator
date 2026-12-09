package com.fadcam.ui.faditor;

/**
 * The Capture home's round storage gauge, as numbers (job W1-P091): how full the ring is, what it says in the middle and
 * which house colour it wears. The ring shows how much is FREE, so a full ring is good news.
 *
 * <p>Colours come from {@link Studio} (the shared palette), never a screen's own hex: mint ({@link Studio#GO}) while
 * there is plenty, careful amber ({@link Studio#CAREFUL}) once less than half is left, danger red ({@link Studio#DANGER})
 * when less than a seventh is. They change in steps, not a blend, so the colour says one clear thing (owner's pick
 * 11-15, "rings B"). The empty part of the ring is {@link Studio#LINE}, the zinc track.</p>
 *
 * <p>Pure Java: tested on a plain JVM by {@code tools/jvm-harness/StorageGaugeTest.java}.</p>
 */
public final class StorageGauge {
    private StorageGauge() {}

    /** Below this fraction free the ring turns careful amber. */
    public static final float CAREFUL_BELOW = 0.5f;
    /** Below this fraction free the ring turns danger red. */
    public static final float DANGER_BELOW = 0.15f;

    /** How roomy the storage is. */
    public enum Tier { PLENTY, CAREFUL, NEARLY_FULL }

    /** The tier for a fraction free (0 to 1); anything outside that is clamped, NaN counts as empty. */
    public static Tier tier(float free) {
        float f = clamp(free);
        if (f < DANGER_BELOW) return Tier.NEARLY_FULL;
        if (f < CAREFUL_BELOW) return Tier.CAREFUL;
        return Tier.PLENTY;
    }

    /** The ring's colour for a fraction free: always one of the palette's three. */
    public static int colour(float free) {
        switch (tier(free)) {
            case NEARLY_FULL: return Studio.DANGER;
            case CAREFUL: return Studio.CAREFUL;
            default: return Studio.GO;
        }
    }

    /** The fraction free, 0 to 1, from the two byte counts; 0 when the total is unknown or not positive. */
    public static float fractionFree(long freeBytes, long totalBytes) {
        if (totalBytes <= 0 || freeBytes <= 0) return 0f;
        if (freeBytes >= totalBytes) return 1f;
        return (float) ((double) freeBytes / (double) totalBytes);
    }

    /** The whole percent shown in the middle of the ring (and spoken in its label). */
    public static int percent(float free) {
        return Math.round(clamp(free) * 100f);
    }

    private static float clamp(float f) {
        if (Float.isNaN(f)) return 0f;
        return Math.max(0f, Math.min(1f, f));
    }
}
