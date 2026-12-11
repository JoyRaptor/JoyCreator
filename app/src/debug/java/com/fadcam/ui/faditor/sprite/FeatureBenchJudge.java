package com.fadcam.ui.faditor.sprite;

/**
 * DEBUG ONLY. The verdicts of the P058 / P060 / P061 device checks (SpriteLabBenchActivity modes onion, swipe, undo and
 * reopen), kept free of Android so tools/jvm-harness can test them (run-spritelab-features.sh).
 *
 * <p>onion: the share of violet pixels in the Play preview, read back from the screen, on frame B with no pin, with
 * frame A pinned, and after letting go. PASS only when the pinned read shows the ghost and both plain reads do not.</p>
 * <p>swipe: the pane before and after a real swipe. PASS only when the pane changed AND is the one expected.</p>
 * <p>undo: the pinned frame before and after one Undo press in a SpriteLab opened again after the app was killed.
 * PASS only when the second edit is gone and the first is still there.</p>
 */
public final class FeatureBenchJudge {
    private FeatureBenchJudge() {}

    /** Least share of the preview the pinned ghost must tint (the ghost of one test spot is several percent). */
    public static final double GHOST_MIN = 0.004;
    /** Most share a read with no ghost may show (stray anti-aliasing, never a whole frame). */
    public static final double CONTROL_MAX = 0.001;

    /**
     * Planted wrong rules for the host test only (never set on a phone): the onion check ignores its controls, the
     * swipe check ignores where it started, the undo check ignores the first edit. The test must catch all three.
     */
    public static boolean benchFaultLooseRules;

    /**
     * A pixel the violet ghost tinted. The ghost is the pinned frame drawn in SpriteTheme.ACCENT_CLIPS (A78BFA) at
     * about 40 % over the grey checker: blue clearly above red, red above green. Greys, cyan and the test sheet's
     * white spots are not.
     */
    public static boolean violet(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        return b - g >= 20 && b - r >= 12 && r - g >= 4;
    }

    /** Violet pixels as a share of all of them (0 when there are none). */
    public static double share(int[] pixels) {
        if (pixels == null || pixels.length == 0) return 0;
        int n = 0;
        for (int p : pixels) if (violet(p)) n++;
        return n / (double) pixels.length;
    }

    /** P058: the ghost shows with the pin, and not without it, before or after. */
    public static String onion(double noPin, double pinned, double unpinned) {
        boolean ghost = pinned >= GHOST_MIN;
        if (benchFaultLooseRules) return ghost || noPin >= GHOST_MIN ? "PASS" : "FAIL";
        return ghost && noPin < CONTROL_MAX && unpinned < CONTROL_MAX ? "PASS" : "FAIL";
    }

    /** P060: the swipe turned the page, to the pane a page turn that way leads to. */
    public static String pane(String before, String after, String expect) {
        if (after == null || expect == null) return "FAIL";
        if (benchFaultLooseRules) return "PASS";
        return after.equals(expect) && !after.equals(before) ? "PASS" : "FAIL";
    }

    /**
     * P061: one Undo after reopening took back the second edit (anchor {@code second} before the press) and kept the
     * first (anchor {@code first} after it).
     */
    public static String undo(int first, int second, int beforeUndo, int afterUndo) {
        if (first == second) return "FAIL";   // two edits that look the same prove nothing
        if (benchFaultLooseRules) return afterUndo != beforeUndo ? "PASS" : "FAIL";
        return beforeUndo == second && afterUndo == first ? "PASS" : "FAIL";
    }
}
