package com.fadcam.ui.faditor.sprite;

public class SheetHoldTest {
    static int pass, fail;

    static void eq(String n, float want, float got) {
        if (Math.abs(want - got) < 1e-3f) { pass++; System.out.println("PASS  " + n); }
        else { fail++; System.out.println("FAIL  " + n + ": " + got + " instead of " + want); }
    }

    public static void main(String[] a) {
        eq("on screen: left alone", 0, SheetHold.shift(20, 900, 1000, 200));
        eq("half off, still easy to grab: left alone", 0, SheetHold.shift(-500, 400, 1000, 200));
        eq("gone to the left: 200 px come back", 350, SheetHold.shift(-1000, -150, 1000, 200));
        eq("gone to the right: 200 px come back", -700, SheetHold.shift(1500, 2400, 1000, 200));
        eq("a sheet smaller than that stays whole", 60, SheetHold.shift(-60, 40, 1000, 200));
        eq("a view smaller than that is filled", 70, SheetHold.shift(-90, 30, 100, 200));
        eq("much bigger than the screen: left alone", 0, SheetHold.shift(-5000, 5000, 1000, 200));
        eq("pinched to a dot: stops at a quarter", 0.25f, SheetHold.step(1f, 0.01f, 1f));
        eq("pinched huge: stops at forty times", 40f, 30f * SheetHold.step(30f, 9f, 1f));
        eq("an ordinary pinch is untouched", 1.3f, SheetHold.step(1f, 1.3f, 1f));
        System.out.println("SheetHoldTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
