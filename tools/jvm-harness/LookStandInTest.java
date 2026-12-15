package com.fadcam.ui.faditor.overlay;

/** STU-8l: a TextLab title draws its last look picture scaled instead of flashing plain words. */
public class LookStandInTest {
    static int passed = 0, total = 0;

    static void check(String name, int got, int want) {
        total++;
        boolean ok = got == want;
        if (ok) passed++;
        System.out.println((ok ? "ok   " : "FAIL ") + name + " -> " + got + " (want " + want + ")");
    }

    public static void main(String[] a) {
        final int E = LookStandIn.DRAW_EXACT, S = LookStandIn.DRAW_SCALED, P = LookStandIn.DRAW_PLAIN;
        check("same size", LookStandIn.choose(true, false, true, 48f, 48f), E);
        // fail-first: the old rule gave plain words here (any size difference above 0.001 em), now SCALED
        check("2% off, live picture, same words", LookStandIn.choose(true, false, true, 48f, 48.96f), S);
        check("2% off, same words, zoomed out", LookStandIn.choose(true, false, true, 48f, 47.04f), S);
        check("no picture", LookStandIn.choose(false, false, true, 48f, 48f), P);
        check("recycled", LookStandIn.choose(true, true, true, 48f, 48.96f), P);
        check("different words", LookStandIn.choose(true, false, false, 48f, 48.96f), P);
        check("fresh view, madeForEm 0", LookStandIn.choose(true, false, true, 0f, 48f), P);
        check("wanted 0", LookStandIn.choose(true, false, true, 48f, 0f), P);
        total++;
        if (LookStandIn.scale(0f, 48f) == 1f && Math.abs(LookStandIn.scale(40f, 50f) - 1.25f) < 1e-6f) passed++;
        else System.out.println("FAIL scale");
        System.out.println("PASS " + passed + "/" + total);
        if (passed != total) System.exit(1);
    }
}
