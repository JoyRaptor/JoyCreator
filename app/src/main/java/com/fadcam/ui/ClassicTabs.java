package com.fadcam.ui;

import com.fadcam.ui.library.LibraryKind;

/**
 * The two main-screen tabs that still hold FadCam's own screens: the classic Records list (tab 1) and the classic
 * Studio list (tab 3). Every ordinary way in (the bottom bar, a swipe across the tabs, the recording-saved
 * notification, the home-screen shortcut, Joybot) opens Joy Creator's Library over the current screen instead.
 * Only the Library's own "Classic Records" and "Classic Studio list" rows still reach the old screens (owner ruling f:
 * kept whole and one tap away until the new ones are proven better), and they go through
 * {@code MainActivity.openClassicTab}.
 *
 * <p>FREE-1, 12-06. Before this, the Capture screen's bottom bar still dropped you into the FadCam look. Pure Java
 * (no Android) so {@code tools/jvm-harness/run-classictabs.sh} tests it; MainActivity does the opening.</p>
 */
public final class ClassicTabs {
    private ClassicTabs() {}

    /** MainActivity's tab positions for the two classic screens. */
    public static final int RECORDS = 1, STUDIO_LIST = 3;

    public static boolean isClassic(int position) {
        return position == RECORDS || position == STUDIO_LIST;
    }

    /**
     * Whether a switch to {@code position} opens the Library instead: a classic tab, not already showing, and not
     * asked for through the classic door.
     */
    public static boolean replaced(int position, int current, boolean classicDoor) {
        return isClassic(position) && !classicDoor && position != current;
    }

    /** Which Library chip stands in for a classic tab: Recordings for Records, Projects for the Studio list. */
    public static LibraryKind replacementKind(int position) {
        return position == STUDIO_LIST ? LibraryKind.PROJECTS : LibraryKind.RECORDINGS;
    }
}
