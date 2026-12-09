package com.fadcam.ui.faditor.sprite;

/**
 * P060: the rule for swiping between SpriteLab's panes (Slice, Play, Clips, Out) on a phone.
 *
 * <p>Pure arithmetic, no Android, so it can be proven off the phone. A swipe counts only when it is
 * mostly sideways (a vertical scroll of the bench must never change pane), long enough to be on
 * purpose, and quick enough not to be a slow drag. Swiping LEFT goes to the NEXT pane (the way a
 * page turns), RIGHT to the previous one. At either end nothing happens.</p>
 */
public final class PaneSwipe {
    /** Longest a swipe may take, milliseconds. */
    public static final long MAX_MS = 700;
    /** The sideways travel must beat the vertical travel by this factor. */
    public static final float SIDEWAYS_RATIO = 2f;

    private PaneSwipe() {}

    /**
     * @param order  pane ids in their on-screen order
     * @param cur    the pane showing now
     * @param dx     finger travel, right positive, pixels
     * @param dy     finger travel, down positive, pixels
     * @param ms     how long the finger was down
     * @param minPx  the least sideways travel that counts (the caller derives it from the density)
     * @return the pane to show, or null to stay
     */
    public static String target(String[] order, String cur, float dx, float dy, long ms, float minPx) {
        if (order == null || cur == null || ms > MAX_MS) return null;
        float adx = Math.abs(dx);
        if (adx < minPx || adx < SIDEWAYS_RATIO * Math.abs(dy)) return null;
        int at = -1;
        for (int i = 0; i < order.length; i++) if (cur.equals(order[i])) { at = i; break; }
        if (at < 0) return null;
        int to = dx < 0 ? at + 1 : at - 1;
        return to < 0 || to >= order.length ? null : order[to];
    }
}
