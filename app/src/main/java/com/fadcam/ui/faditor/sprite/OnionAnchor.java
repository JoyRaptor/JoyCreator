package com.fadcam.ui.faditor.sprite;

/**
 * P058: the onion-skin anchor, the rules only. One chosen frame is pinned as a faint ghost under the
 * frame you are lining up, so you can match a pose to a fixed target (the first frame of a walk, the
 * neutral face) however far down the sheet you are. Pure Java, tested off the phone.
 */
public final class OnionAnchor {
    private OnionAnchor() { }

    /** No anchor. */
    public static final int NONE = -1;

    /** Press the pin: pins {@code current}; pressing it again on the pinned frame lets go. */
    public static int toggle(int anchor, int current) {
        if (current < 0) return anchor;
        return anchor == current ? NONE : current;
    }

    /** Is there a ghost to draw? Not when none is pinned, it left the grid, or it IS the frame on show. */
    public static boolean ghosts(int anchor, int showCell, int cellCount) {
        return anchor >= 0 && anchor < cellCount && anchor != showCell;
    }

    /** How strong the pinned ghost is: the onion strength, kept visible but never solid. */
    public static int alpha(float strength) {
        return Math.max(40, Math.min(200, Math.round(255f * strength)));
    }
}
