package com.fadcam.ui.faditor.markers;

public final class MiniDotsChecks {
    private static int passed, failed;
    private static void check(String what, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }
    public static void main(String[] args) {
        float m = 8f, w = 1000f;
        check("start sits at the left margin", MiniDots.x(0, 10_000, m, w) == 8f);
        check("end sits at the right edge", MiniDots.x(10_000, 10_000, m, w) == 1008f);
        check("no span, no travel", MiniDots.x(500, 0, m, w) == 8f);
        long[] three = {2000, 2100, 2200};   // dots at x 208, 218, 228
        check("close together: the nearest wins", MiniDots.nearest(three, 10_000, m, w, 219f, 20f) == 1);
        check("close together: the next one too", MiniDots.nearest(three, 10_000, m, w, 226f, 20f) == 2);
        check("nothing within reach", MiniDots.nearest(three, 10_000, m, w, 500f, 20f) == -1);
        check("a tap left of the very first dot still finds it",
                MiniDots.nearest(new long[]{0}, 10_000, m, w, 0f, 20f) == 0);
        check("a tap past the very last dot still finds it",
                MiniDots.nearest(new long[]{10_000}, 10_000, m, w, 1020f, 20f) == 0);
        check("a mark beyond the end of the film has no dot",
                MiniDots.nearest(new long[]{12_000}, 10_000, m, w, 1008f, 20f) == -1);
        check("no bookmarks", MiniDots.nearest(new long[0], 10_000, m, w, 8f, 20f) == -1);
        System.out.println("MiniDotsChecks: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
