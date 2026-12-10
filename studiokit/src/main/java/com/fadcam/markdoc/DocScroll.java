package com.fadcam.markdoc;

import java.util.List;

/**
 * DOC-1a: scroll math every host shares. A scroll position is the document y at the top of the window. Progress (0 to 1) is what
 * Studio keys (owner, 12-10: "keyframe the document's progress"); a jump to a heading puts that heading at the top of the window;
 * the prompter reads which line sits under its reading line. Every answer is clamped to the document. Pure Java.
 */
public final class DocScroll {

    private DocScroll() {}

    /** The furthest a window {@code viewH} tall can scroll. */
    public static float max(DocLayout d, float viewH) {
        return Math.max(0, d.height - viewH);
    }

    public static float clamp(DocLayout d, float viewH, float y) {
        return Math.max(0, Math.min(max(d, viewH), y));
    }

    /** Scroll position for progress {@code p} (0 = top, 1 = the end in view). */
    public static float atProgress(DocLayout d, float viewH, float p) {
        return max(d, viewH) * Math.max(0, Math.min(1, p));
    }

    /** Progress of a scroll position (0 when the whole document fits). */
    public static float progress(DocLayout d, float viewH, float y) {
        float m = max(d, viewH);
        return m <= 0 ? 0 : clamp(d, viewH, y) / m;
    }

    /** Scroll position that puts heading {@code i} (as listed in {@link DocLayout#headings}) at the top, clamped. */
    public static float toHeading(DocLayout d, float viewH, int i) {
        if (i < 0 || i >= d.headings.size()) return clamp(d, viewH, 0);
        return clamp(d, viewH, d.headings.get(i).y);
    }

    /** The heading a reader at scroll {@code y} is under (the last one at or above the window top), or -1 before the first. */
    public static int headingAt(DocLayout d, float y) {
        int found = -1;
        for (int i = 0; i < d.headings.size(); i++) {
            if (d.headings.get(i).y <= y + 0.5f) found = i;
            else break;
        }
        return found;
    }

    /** Index of the line covering document y {@code y} (the nearest line before it in a gap), or -1 for an empty document. */
    public static int lineAt(DocLayout d, float y) {
        List<DocLayout.Line> ls = d.lines;
        if (ls.isEmpty()) return -1;
        int lo = 0, hi = ls.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (ls.get(mid).y <= y) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    /** Scroll by {@code n} lines from {@code y} (negative goes up), landing on a line's top, clamped. */
    public static float byLines(DocLayout d, float viewH, float y, int n) {
        int at = lineAt(d, y);
        if (at < 0) return 0;
        if (n > 0 && d.lines.get(at).y < y - 0.5f) n--;                                 // part way into a line: its top counts as one
        int to = Math.max(0, Math.min(d.lines.size() - 1, at + n));
        return clamp(d, viewH, d.lines.get(to).y);
    }

    /** Lines that touch the window [y, y + viewH): the only ones a drawer needs to paint. {from, to} with to exclusive. */
    public static int[] visible(DocLayout d, float y, float viewH) {
        int from = Math.max(0, lineAt(d, y));
        int to = from;
        while (to < d.lines.size() && d.lines.get(to).y < y + viewH) to++;
        return new int[]{from, to};
    }
}
