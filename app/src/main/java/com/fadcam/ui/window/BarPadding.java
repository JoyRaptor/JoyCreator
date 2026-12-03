package com.fadcam.ui.window;

/**
 * The padding a container gets from the window's system bars. Pure arithmetic, so a rotation can be
 * proven off the phone: the result depends ONLY on the insets handed in now (plus a fixed base),
 * never on what an earlier orientation left behind.
 */
public final class BarPadding {
    public final int left, top, right, bottom;

    private BarPadding(int l, int t, int r, int b) { left = l; top = t; right = r; bottom = b; }

    /** Base padding plus the current bar insets; a TV/watch has no bars, so only the base applies. */
    public static BarPadding of(int baseL, int baseT, int baseR, int baseB,
                                int barL, int barT, int barR, int barB, boolean noBars) {
        if (noBars) return new BarPadding(baseL, baseT, baseR, baseB);
        return new BarPadding(baseL + barL, baseT + barT, baseR + barR, baseB + barB);
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof BarPadding)) return false;
        BarPadding p = (BarPadding) o;
        return p.left == left && p.top == top && p.right == right && p.bottom == bottom;
    }

    @Override public int hashCode() { return ((left * 31 + top) * 31 + right) * 31 + bottom; }

    @Override public String toString() { return "[" + left + "," + top + "," + right + "," + bottom + "]"; }
}
