package com.fadcam.ui.faditor.tools.sound;

import com.fadcam.ui.faditor.audio.fx.EqBand;

/** EQ-1: a point stays under the finger, wears its pitch's colour, and the starting points do what their names say. */
public final class EqScaleTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    public static void main(String[] a) {
        check(EqScale.x(20) == 0 && Math.abs(EqScale.x(20000) - 1) < 1e-6 && Math.abs(EqScale.hz(EqScale.x(1234)) - 1234) < 0.1, "pitch to place and back");
        check(EqScale.y(0) == 0.5f && Math.abs(EqScale.db(EqScale.y(7.5)) - 7.5) < 1e-4, "level to place and back");
        boolean stays = true, onCurve = true;
        for (int t = 0; t < EqBand.TYPES; t++) for (float y : new float[]{0.2f, 0.4f, 0.6f}) {
            EqBand b = new EqBand(t, true, 300, 0, 0.707);
            EqScale.place(b, 0.6f, y);
            stays &= Math.abs(EqScale.y(EqScale.height(b)) - y) < 0.01 && Math.abs(EqScale.x(b.hz) - 0.6f) < 1e-4;
            if (EqBand.isCut(t) || t == EqBand.PEAK) onCurve &= Math.abs(b.db(b.hz, 48000) - EqScale.height(b)) < 0.05;
        }
        check(stays, "a dragged point stays under the finger, for all five shapes");
        check(onCurve, "a hill's or a cut's point sits on its own curve");
        EqBand far = new EqBand(EqBand.PEAK, true, 300, 0, 1);
        EqScale.place(far, 2f, -3f);
        check(far.hz <= EqBand.MAX_HZ + 1 && far.gainDb == EqBand.MAX_DB, "off the edge stops at the edge");
        EqScale.place(far, 0.5f, 0.495f);
        check(far.gainDb == 0, "near the line it settles on the line");
        int[] c = {0xFFFF0000, 0xFF0000FF, 0xFF00FF00, 0xFFFFFF00};
        check(EqScale.colour(40, c) == c[0] && EqScale.colour(350, c) == c[1] && EqScale.colour(2600, c) == c[2] && EqScale.colour(15000, c) == c[3]
                && EqScale.colour(900, c) != c[1] && (EqScale.colour(900, c) >>> 24) == 255, "bass, voice, presence and highs wear the tape's colours, blended between");
        boolean named = true;
        for (String k : EqScale.STARTERS) named &= EqScale.starter(k).length <= EqBand.MAX;
        double r = 48000;
        check(named && sum("muddy", 280, r) < -3 && sum("muddy", 3200, r) > 1.5 && sum("thin", 80, r) > 3 && sum("harsh", 3800, r) < -3
                && sum("boomy", 160, r) < -4 && sum("under", 1800, r) < -4 && sum("sparkle", 14000, r) > 3
                && sum("phone", 100, r) < -15 && sum("phone", 10000, r) < -15 && sum("phone", 1500, r) > 3, "each starting point does what its name says");
        System.out.println("EqScaleTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static double sum(String k, double hz, double r) { return EqBand.sumDb(EqScale.starter(k), hz, r); }
}
