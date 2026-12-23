package com.fadcam.ui.faditor.tools;

/**
 * How much of the Puppet tab shows when the drawer first opens.
 *
 * <p>On a tablet in landscape the tab grows once a pin exists (name row, chips, tools, scope,
 * the Selected panel) and sat over the top of the picture, so a tap meant for the upper body
 * reached the drawer instead (ANI-1, tablet pass 11-14). In landscape the drawer now opens on
 * the rows you need to place pins (name, chips, tools, scope) and the rest scrolls under MORE.
 * Upright the tab counts its own rows as they come ({@link #shortUpright}).
 *
 * <p>The number counts top-level children of the tab, in the order {@code PuppetDrawerTabs.build}
 * adds them: [identity, gap] when a pin exists, [chips, gap] when there are two or more, then
 * tools, gap, scope, gap.
 */
public final class PuppetDrawerPeek {
    private PuppetDrawerPeek() {}

    /** Top-level children to show on opening, or 0 for no limit. */
    public static int rows(boolean landscape, int pinCount) {
        if (!landscape) return 0;
        int n = 4;
        if (pinCount > 0) n += 2;
        if (pinCount > 1) n += 2;
        return n;
    }

    /**
     * Upright, with a pin placed: only the Selected page is held short. Character and Recording are opened to be read, and
     * showing nothing but their name would look like a dead button.
     */
    public static boolean shortUpright(boolean selectedPage, boolean landscape) { return selectedPage && !landscape; }
}
