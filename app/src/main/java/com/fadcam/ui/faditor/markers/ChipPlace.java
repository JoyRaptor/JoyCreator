package com.fadcam.ui.faditor.markers;

/** Where the floating marks chip sits: its bottom just above the timeline, so it never covers a timeline row. */
public final class ChipPlace {
    private ChipPlace() { }

    /**
     * The chip's bottom margin inside the window's content, all in pixels.
     *
     * @param rootTop    the content's top on screen
     * @param rootHeight the content's height
     * @param anchorTop  the top on screen of the timeline area, or below 0 when it is not measured yet
     * @param chipHeight the chip's height
     * @param gap        the space left between the chip and the timeline, and kept at the screen edges
     * @param fallback   the margin used while something is still unmeasured
     */
    public static int bottomMargin(int rootTop, int rootHeight, int anchorTop, int chipHeight, int gap,
                                   int fallback) {
        if (rootHeight <= 0 || anchorTop < 0) return fallback;
        int wanted = rootTop + rootHeight - anchorTop + gap;
        int highest = Math.max(gap, rootHeight - chipHeight - gap);
        return Math.max(gap, Math.min(wanted, highest));
    }
}
