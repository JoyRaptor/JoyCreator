package com.fadcam.ui.faditor;

/**
 * P100 light mode: what the owner's three-way switch means (moon / sun / phone), and which palette it gives. Pure Java, so the JVM
 * harness tests it. Dark is the default for everyone: an unknown or missing value is dark.
 */
public final class StudioMode {

    /** The switch's three positions, as stored. */
    public static final String DARK = "dark", LIGHT = "light", PHONE = "phone";
    /** The light ground, as stored: paper white (C1, the default) or warm off-white (C2). */
    public static final String PAPER = "paper", WARM = "warm";

    private StudioMode() { }

    /** A stored switch value, read safely: anything but light or phone is dark. */
    public static String mode(String stored) {
        return LIGHT.equals(stored) || PHONE.equals(stored) ? stored : DARK;
    }

    /** Whether the light palette is wanted, given the switch and whether the phone itself is in its dark setting. */
    public static boolean light(String stored, boolean phoneIsDark) {
        String m = mode(stored);
        return LIGHT.equals(m) || (PHONE.equals(m) && !phoneIsDark);
    }

    /** Whether the light ground is warm off-white (only ever true for the exact stored value). */
    public static boolean warm(String storedGround) {
        return WARM.equals(storedGround);
    }

    /** Set {@link Studio}'s palette from the stored choices. Call once at app start, before any screen. */
    public static void apply(String storedMode, String storedGround, boolean phoneIsDark) {
        Studio.use(light(storedMode, phoneIsDark), warm(storedGround));
    }
}
