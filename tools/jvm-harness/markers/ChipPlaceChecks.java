package com.fadcam.ui.faditor.markers;

/** Where the floating marks chip sits: just above the timeline, never on its rows, never off the screen. */
public final class ChipPlaceChecks {
    private static int fails;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + name);
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        // the cloud phone: a 2220 tall window, the timeline's grab bar at 1566, an 79 px chip, 6 px gap
        int m = ChipPlace.bottomMargin(0, 2220, 1566, 79, 6, 295);
        check("the chip ends just above the timeline", 2220 - m == 1560);
        check("a window that does not start at the top of the screen", ChipPlace.bottomMargin(100, 1000, 800, 80, 6, 295) == 306);
        check("a timeline dragged to the top keeps the chip on screen", ChipPlace.bottomMargin(0, 1000, 20, 80, 6, 295) == 914);
        check("a timeline below the window keeps the gap", ChipPlace.bottomMargin(0, 1000, 1200, 80, 6, 295) == 6);
        check("no timeline measured yet: the fallback", ChipPlace.bottomMargin(0, 1000, -1, 80, 6, 295) == 295);
        check("window not measured yet: the fallback", ChipPlace.bottomMargin(0, 0, 500, 80, 6, 295) == 295);
        if (fails > 0) { System.out.println(fails + " FAILED"); System.exit(1); }
        System.out.println("ALL PASS");
    }
}
