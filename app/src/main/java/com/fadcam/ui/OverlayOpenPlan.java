package com.fadcam.ui;

/** What an overlay door (Library, Settings...) does when tapped. Pure logic, host-tested. */
public final class OverlayOpenPlan {
    private OverlayOpenPlan() {}
    public static final int OPEN = 0, IGNORE = 1, CLEAR_THEN_OPEN = 2;

    public static int decide(boolean existsByTag, boolean containerVisible, boolean existingIsTop) {
        if (!existsByTag) return OPEN;
        // Already showing on top of a visible container: a double tap. Anything else is a ghost
        // left by a dismiss that never finished, which used to swallow every later tap.
        return containerVisible && existingIsTop ? IGNORE : CLEAR_THEN_OPEN;
    }
}
