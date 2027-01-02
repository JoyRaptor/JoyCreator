package com.fadcam.vislab.view;

/** HOV-visualstill: a picture too heavy for the phone gets less sharp, however few frames it makes; few quick ones change nothing. */
public final class SharpnessTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    private final Sharpness s = new Sharpness();
    private long now = 5_000_000_000L;

    /** Frames that each took so long themselves, one every {@code every} seconds, as the view passes them on. */
    SharpnessTest frames(int n, double took, double every) {
        for (int i = 0; i < n; i++) {
            now += (long) (every * 1e9);
            if (s.frame(Math.min(0.1, every), took, now, true)) s.next(now);
        }
        return this;
    }

    SharpnessTest seconds(double seconds, double took, double every) { return frames((int) Math.round(seconds / every), took, every); }

    static SharpnessTest of() { return new SharpnessTest(); }

    int is() { return Math.round(s.scale * 100); }

    public static void main(String[] a) {
        for (double took : new double[]{0.3, 0.4, 1, 4, 11}) {
            int is = of().frames(8, took, took + 0.01).is();
            check(is == 40, "each frame takes " + took + " s: after eight of them as light as can be, is " + is + " %");
        }
        check(of().frames(1, 2.5, 2.5).seconds(3, 0.01, 1 / 60.0).is() == 100, "one slow frame, then quick ones: sharp");
        check(of().frames(1, 2.5, 2.5).frames(4, 0.01, 1.5).is() == 100, "one slow frame, then few quick ones: sharp");
        check(of().frames(12, 0.01, 0.5).is() == 100, "two quick frames a second (a window just opened, hidden, half asleep): sharp");
        // As it was before, to the percent: frames a second, for how many seconds, and what that led to
        int[][] was = {{60, 1, 100}, {60, 10, 100}, {45, 1, 90}, {45, 10, 40}, {30, 1, 75}, {30, 10, 40}, {10, 5, 40}};
        for (int[] w : was) {
            int is = of().seconds(w[1] + 0.5, 1.0 / w[0], 1.0 / w[0]).is();
            check(is == w[2], w[0] + " frames a second for " + w[1] + " s: " + w[2] + " % as before, is " + is + " %");
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
