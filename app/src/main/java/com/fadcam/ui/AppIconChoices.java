package com.fadcam.ui;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Which launcher icons the pickers offer. FadCam's upstream joke and brand icons (Pakistan flag,
 * Noor, Bat, Faded, 0xFF0000, FootballX, ClutchX, JF-17, FadSec Lab) are not Joy Creator's, and some
 * label the home-screen entry "FadCam". The disguise icons (Clock, Notes, ...) stay: that is a real
 * privacy feature. Pure Java so a host test can check it.
 *
 * <p>The launcher aliases stay in the manifest, so an icon someone already chose keeps working, and
 * stays in the picker for them (nobody is silently switched).</p>
 */
public final class AppIconChoices {
    private AppIconChoices() {}

    // Keys as in Constants.APP_ICON_* (kept as literals so this class has no Android imports).
    private static final Set<String> RETIRED = new HashSet<>(Arrays.asList(
            "pakistan", "noor", "bat", "faded", "redbinary", "football", "car", "jet", "fadseclab",
            // 12-09: Minimal is FadCam's red-eyed mascot and names the home-screen entry "FadCam";
            // Alternative is FadCam's own detective-camera logo. Neither is a disguise.
            "minimal", "alternative"));

    /** True when the picker should show {@code key}, given the icon {@code current}ly in use. */
    public static boolean isOffered(String key, String current) {
        return !RETIRED.contains(key) || (key != null && key.equals(current));
    }

    /** Positions of {@code keys} the picker shows, in order. */
    public static int[] offeredIndexes(String[] keys, String current) {
        int[] tmp = new int[keys.length];
        int n = 0;
        for (int i = 0; i < keys.length; i++) if (isOffered(keys[i], current)) tmp[n++] = i;
        return Arrays.copyOf(tmp, n);
    }

    public static String[] pick(String[] a, int[] idx) {
        String[] out = new String[idx.length];
        for (int i = 0; i < idx.length; i++) out[i] = a[idx[i]];
        return out;
    }

    public static int[] pick(int[] a, int[] idx) {
        int[] out = new int[idx.length];
        for (int i = 0; i < idx.length; i++) out[i] = a[idx[i]];
        return out;
    }
}
