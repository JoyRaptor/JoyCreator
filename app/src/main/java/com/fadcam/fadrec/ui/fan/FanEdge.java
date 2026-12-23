package com.fadcam.fadrec.ui.fan;

/** Where the tab sits. MIDDLE = let go away from every edge. */
public enum FanEdge {
    LEFT(0), TOP(90), RIGHT(180), BOTTOM(270), MIDDLE(180);

    /** The way the fan opens, in degrees (0 = right, 90 = down). */
    final int opens;

    FanEdge(int opens) { this.opens = opens; }

    boolean upright() { return this == LEFT || this == RIGHT; }
    boolean lies() { return this == TOP || this == BOTTOM; }
}
