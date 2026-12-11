package com.fadcam.vislab.studio;

/**
 * DEBUG BUILDS ONLY: the pure verdict of {@link LookKnobAvatarBenchActivity} (VL-d), on plain ARGB pixel arrays so a
 * host test can prove it (tools/jvm-harness/LookBenchJudgeTest.java). Two pictures of the SAME moment are compared,
 * one with the change (a moved key knob, a performing avatar) and one without, so a look's own motion is never taken
 * for the change; a control pair that should not differ must not.
 */
public final class LookBenchJudge {

    /** A pixel counts as changed when one of its channels (A, R, G or B) moved by more than this. */
    public static final int CHANGED_LEVEL = 24;
    /** A change must move at least this share of the picture... */
    public static final double MIN_FRACTION = 0.005;
    /** ...and at least this many times what the control moved. */
    public static final double MIN_RATIO = 5.0;
    /** A control may move at most this share of the picture (rounding, never a real change). */
    public static final double CONTROL_MAX_FRACTION = 0.002;

    private LookBenchJudge() {}

    /** The largest channel difference of two ARGB pixels, 0..255. */
    static int pixelDiff(int a, int b) {
        int d = 0;
        for (int s = 0; s < 32; s += 8) {
            int x = (a >>> s) & 0xFF, y = (b >>> s) & 0xFF;
            d = Math.max(d, Math.abs(x - y));
        }
        return d;
    }

    /** The mean of {@link #pixelDiff} over the pictures, 0..255; pictures of different sizes count as wholly different. */
    public static double meanDiff(int[] a, int[] b) {
        if (a == null || b == null || a.length != b.length || a.length == 0) return 255;
        long sum = 0;
        for (int i = 0; i < a.length; i++) sum += pixelDiff(a[i], b[i]);
        return sum / (double) a.length;
    }

    /** The share of pixels whose {@link #pixelDiff} is over {@link #CHANGED_LEVEL}, 0..1. */
    public static double changedFraction(int[] a, int[] b) {
        if (a == null || b == null || a.length != b.length || a.length == 0) return 1;
        int n = 0;
        for (int i = 0; i < a.length; i++) if (pixelDiff(a[i], b[i]) > CHANGED_LEVEL) n++;
        return n / (double) a.length;
    }

    /** True when a change shows: enough of the picture moved, and clearly more than the control moved. */
    public static boolean shows(double changed, double control) {
        return changed >= MIN_FRACTION && changed >= MIN_RATIO * control;
    }

    /** True when a control pair is the same picture, give or take rounding. */
    public static boolean still(double control) {
        return control <= CONTROL_MAX_FRACTION;
    }

    /** PASS only when the change shows AND the control is still (else the check could not tell the two apart). */
    public static String verdict(double changed, double control) {
        return shows(changed, control) && still(control) ? "PASS" : "FAIL";
    }
}
