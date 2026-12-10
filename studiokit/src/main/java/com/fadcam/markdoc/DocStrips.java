package com.fadcam.markdoc;

/**
 * DOC-1 A1: the strip cache's arithmetic. A laid-out document is painted once into horizontal strips {@link #stripPx} tall;
 * a window at any scroll is made of the few strips it overlaps, so scrolling moves the window and never lays out or repaints
 * text (Note 9 rule: no per-frame text drawing). Pure Java; the Android drawer ({@code com.fadcam.doc.DocDrawer}) owns the bitmaps.
 */
public final class DocStrips {

    public final int stripPx;
    public final float docHeight;

    public DocStrips(int stripPx, float docHeight) {
        if (stripPx <= 0) throw new IllegalArgumentException("stripPx must be positive");
        this.stripPx = stripPx;
        this.docHeight = Math.max(0, docHeight);
    }

    /** How many strips cover the whole document (at least one). */
    public int count() {
        return Math.max(1, (int) Math.ceil(docHeight / stripPx));
    }

    public float top(int i) {
        return (float) i * stripPx;
    }

    /** The strips a window [scroll, scroll + viewport) overlaps, clamped to the document: {first, last} inclusive, or null. */
    public int[] visible(float scroll, float viewport) {
        if (viewport <= 0f) return null;
        int n = count();
        int first = Math.max(0, Math.min(n - 1, (int) (Math.max(0f, scroll) / stripPx)));
        int last = Math.max(first, Math.min(n - 1, (int) Math.ceil((scroll + viewport) / stripPx) - 1));
        return new int[]{first, last};
    }

    /** {@link #visible} plus one strip either side: the ones worth keeping warm while scrolling. */
    public int[] keep(float scroll, float viewport) {
        int[] v = visible(scroll, viewport);
        if (v == null) return null;
        return new int[]{Math.max(0, v[0] - 1), Math.min(count() - 1, v[1] + 1)};
    }
}
