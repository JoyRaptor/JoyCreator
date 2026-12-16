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
        // fail-first (12-16): a title shown for the first time flashed its plain words once, on the frame its first
        // look picture came in (the box was still the plain words' size); now the picture is drawn at its own size
        check("fresh view, first picture in, madeForEm 0", LookStandIn.choose(true, false, true, 0f, 48f), LookStandIn.DRAW_FIRST);
        check("fresh view, first picture of other words", LookStandIn.choose(true, false, false, 0f, 48f), P);
        check("wanted 0", LookStandIn.choose(true, false, true, 48f, 0f), P);
        // fail-first (12-16): before the first picture the plain words showed; now nothing for a moment, the words only
        // if TextLab never gives a picture (a look that cannot draw still shows its title)
        check("no picture yet, just asked", LookStandIn.beforeFirst(0L), LookStandIn.DRAW_NOTHING);
        check("no picture yet, 1 s", LookStandIn.beforeFirst(1000L), LookStandIn.DRAW_NOTHING);
        check("no picture after " + LookStandIn.FIRST_WAIT_MS + " ms: the words", LookStandIn.beforeFirst(LookStandIn.FIRST_WAIT_MS + 1), P);
        total++;
        if (LookStandIn.scale(0f, 48f) == 1f && Math.abs(LookStandIn.scale(40f, 50f) - 1.25f) < 1e-6f) passed++;
        else System.out.println("FAIL scale");
        System.out.println("PASS " + passed + "/" + total);
        if (passed != total) System.exit(1);
    }
}
