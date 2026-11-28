package com.fadcam.ui.faditor.tools;

/**
 * UI-TOPBAR: where Studio's five top-bar controls (Back, pin, title, Export, Joybot) live.
 *
 * <p>The owner's ruling (11-28, direction 4): everywhere except a phone held upright they sit in the play row, because
 * only on an upright phone is the bar "perfect" (six items on top and ten on the play bar fit); in landscape the title
 * "takes a ton of real estate you could have for the timeline". Pure, so the rule is tested off the device.</p>
 */
public final class TopBarRule {
    private TopBarRule() {}

    /** A phone is a smallest width under this (dp); the same line the drawers use for "phone" ({@link DrawerPlace}). */
    public static final int PHONE_UNDER_DP = 600;

    /**
     * @param smallestWidthDp the window's smallest width in dp
     * @param portrait        taller than wide
     * @return true when the controls belong at the ends of the play row and the top bar is only a spacer
     */
    public static boolean inPlayRow(int smallestWidthDp, boolean portrait) {
        boolean phone = smallestWidthDp < PHONE_UNDER_DP;
        return !(phone && portrait);
    }

    /** How wide the title may be in the play row, dp: narrow screens (a phone on its side) get less so the row fits. */
    public static int titleMaxDp(int widthDp) {
        if (widthDp < 700) return 110;
        if (widthDp < 900) return 150;
        return 240;
    }
}
