package com.fadcam.ui.faditor.puppet;

/**
 * Whether the open object drawer covers a point on the pin surface (both in the surface's pixels). Pure, so the rule is
 * host-tested: only the drawer's own rectangle counts. On a phone it comes down from the top across the whole width; on
 * a wide window it is a strip beside the picture, and the picture under it stays the pins' (12-10, Tab S8 sideways).
 */
public final class DrawerCover {
    private DrawerCover() { }

    /** The drawer at (left, top) of size w x h covers (x, y): left/top inclusive, right/bottom exclusive. */
    public static boolean covers(float left, float top, float w, float h, float x, float y) {
        return w > 0 && h > 0 && x >= left && x < left + w && y >= top && y < top + h;
    }
}
