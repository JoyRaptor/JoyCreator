package com.fadcam.ui.faditor.layers;

/**
 * STU-F2: when a double-tap on a layer-row object should CLOSE its open drawer instead of opening
 * it. Pure rule so the phone-free harness can check it (DrawerToggleTest).
 */
public final class DrawerToggle {
    private DrawerToggle() { }

    /** How long after a selection change / tap-open a second tap still counts as "open". */
    public static final long GRACE_MS = 700;

    /** Kinds of layer-row object. */
    public enum Kind { TEXT, SPRITE, WAVEFORM, ADJUSTMENT, CAPTION, AUDIO, PIP, OTHER }

    /**
     * @param drawerShowing the drawer is already open before this double-tap began
     * @param sinceSelectionMs time since the layer selection last changed
     * @param sinceTapOpenMs time since a tap last opened the drawer
     */
    public static boolean closes(Kind kind, boolean drawerShowing, long sinceSelectionMs, long sinceTapOpenMs) {
        if (!drawerShowing) return false;
        if (sinceSelectionMs <= GRACE_MS || sinceTapOpenMs <= GRACE_MS) return false;
        switch (kind) {
            case TEXT: case SPRITE: case WAVEFORM: case ADJUSTMENT: case CAPTION: return true;
            default: return false; // audio has its own toggle, a PiP opens its sound strip
        }
    }
}
