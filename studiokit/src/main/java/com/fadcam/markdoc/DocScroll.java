package com.fadcam.markdoc;

import java.util.ArrayList;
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
        float y = d.headings.get(i).y;
        return clamp(d, viewH, !d.lines.isEmpty() && y <= d.lines.get(0).y ? 0 : y);     // the title: the page's very top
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
        return clamp(d, viewH, to == 0 ? 0 : d.lines.get(to).y);                       // the first line: the page's very top
    }

    /** Lines that touch the window [y, y + viewH): the only ones a drawer needs to paint. {from, to} with to exclusive. */
    public static int[] visible(DocLayout d, float y, float viewH) {
        int from = Math.max(0, lineAt(d, y));
        int to = from;
        while (to < d.lines.size() && d.lines.get(to).y < y + viewH) to++;
        return new int[]{from, to};
    }

    /** One row of Studio's Outline tab: a heading's title and level, the scroll that puts it at the top, and that as 0..1. */
    public static final class OutlineEntry {
        public final String title;
        public final int level;
        public final float scroll, progress;

        OutlineEntry(String title, int level, float scroll, float progress) {
            this.title = title;
            this.level = level;
            this.scroll = scroll;
            this.progress = progress;
        }
    }

    /** Every heading in order, for the Outline tab (owner, 12-10); a tap scrolls to {@code scroll}, a key stores {@code progress}. */
    public static List<OutlineEntry> outline(DocLayout d, float viewH) {
        List<OutlineEntry> out = new ArrayList<>();
        for (int i = 0; i < d.headings.size(); i++) {
            float s = toHeading(d, viewH, i);
            out.add(new OutlineEntry(d.headings.get(i).text, d.headings.get(i).level, s, progress(d, viewH, s)));
        }
        return out;
    }

    /**
     * The prompter's speed scrubber: {@code offset} from the strip's centre (px, down positive) over {@code halfRange} gives a
     * speed in px a second, signed, with a dead zone round the centre and a squared ramp so small pushes stay slow.
     */
    public static float speedFromScrubber(float offset, float halfRange, float maxPxPerSec, float deadZone) {
        if (halfRange <= 0f) return 0f;
        float t = Math.max(-1f, Math.min(1f, offset / halfRange));
        float a = Math.abs(t);
        if (a <= deadZone) return 0f;
        float k = (a - deadZone) / (1f - deadZone);
        return Math.signum(t) * k * k * maxPxPerSec;
    }

    /**
     * The words changed (edited in another app): the scroll that keeps the same line where it stood. Lines before the change
     * keep their place, lines after it move with their words; a line that was itself rewritten goes to where the change begins.
     */
    public static float carry(DocLayout was, DocLayout now, float scroll) {
        return carry(was, now, scroll, 0f);
    }

    /** As above for a reader whose eyes are {@code eyes} px below the window's top (the prompter's reading line). */
    public static float carry(DocLayout was, DocLayout now, float scroll, float eyes) {
        if (was == null || now == null || scroll <= 0 || was.lines.isEmpty() || now.lines.isEmpty()) return Math.max(0, scroll);
        int at = Math.max(0, lineAt(was, scroll + eyes));
        DocLayout.Line top = was.lines.get(at);
        return Math.max(0, now.lines.get(sameLine(was, now, at)).y + (scroll - top.y));
    }

    /** The line of {@code now} that holds what line {@code at} of {@code was} held. */
    static int sameLine(DocLayout was, DocLayout now, int at) {
        int a = was.lines.size(), b = now.lines.size(), head = 0, tail = 0;
        while (head < a && head < b && says(was.lines.get(head)).equals(says(now.lines.get(head)))) head++;
        while (tail < a - head && tail < b - head && says(was.lines.get(a - 1 - tail)).equals(says(now.lines.get(b - 1 - tail)))) tail++;
        if (at < head) return at;
        if (at >= a - tail) return b - (a - at);
        String want = says(was.lines.get(at));                                          // several changes: the nearest line saying the same
        int guess = Math.min(b - 1, at), best = -1;
        for (int i = head; i < b - tail; i++) {
            if (!want.trim().isEmpty() && want.equals(says(now.lines.get(i))) && (best < 0 || Math.abs(i - guess) < Math.abs(best - guess))) best = i;
        }
        return best >= 0 ? best : Math.min(b - 1, Math.min(head + (at - head), Math.max(head, b - tail - 1)));
    }

    private static String says(DocLayout.Line l) {
        if (l.kind == DocLayout.LineKind.PICTURE) return "picture " + l.src;
        StringBuilder sb = new StringBuilder(l.kind == DocLayout.LineKind.TEXT ? "" : l.kind + " ");
        for (DocLayout.Run r : l.runs) sb.append(r.text);
        return sb.toString();
    }
}
