package com.fadcam.markdoc;

import java.util.ArrayList;
import java.util.List;

/** DOC-1v: which link a finger is on, on a laid-out page, and all of them in reading order. Pure Java. */
public final class DocHit {

    private DocHit() {}

    /** A link on the page: its words, where it leads, the block it is in and the box its words stand in. */
    public static final class Link {
        public final String target;
        public final int block;
        public String words = "";
        public float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right, bottom;
        private Span span;

        Link(String target, int block) {
            this.target = target;
            this.block = block;
        }
    }

    /** Every link of the page, top to bottom; one that wraps on to the next line is still one. */
    public static List<Link> links(DocLayout d, TextMeasurer m) {
        List<Link> out = new ArrayList<>();
        for (DocLayout.Line line : d.lines) {
            boolean fresh = true;                                                       // the first of its words on this line
            for (DocLayout.Run r : line.runs) {
                if (r.span == null || r.span.link == null || r.span.image) { fresh = true; continue; }
                Link l = out.isEmpty() ? null : out.get(out.size() - 1);
                boolean on = l != null && l.block == line.block && l.span == r.span;
                if (!on) {
                    l = new Link(r.span.link, line.block);
                    l.span = r.span;
                    out.add(l);
                }
                l.words += (on && fresh && !l.words.endsWith(" ") ? " " : "") + r.text;
                fresh = false;
                float top = line.y + r.dy;
                l.left = Math.min(l.left, r.x);
                l.right = Math.max(l.right, r.x + m.width(r.text, r.font));
                l.top = Math.min(l.top, top);
                l.bottom = Math.max(l.bottom, line.kind == DocLayout.LineKind.TABLE_ROW ? top + m.lineHeight(r.font) : line.y + line.h);
            }
        }
        return out;
    }

    /**
     * The target of the link at ({@code x}, {@code y}) on the page, or null. Up to {@code slop} px beside a link's words
     * still counts (a fingertip is taller than a line); of two in reach the nearer one wins.
     */
    public static String linkAt(DocLayout d, TextMeasurer m, float x, float y, float slop) {
        String best = null;
        float near = Float.MAX_VALUE;
        for (int i = Math.max(0, DocScroll.lineAt(d, y - slop)); i < d.lines.size(); i++) {
            DocLayout.Line line = d.lines.get(i);
            if (line.y > y + slop) break;
            for (DocLayout.Run r : line.runs) {
                if (r.span == null || r.span.link == null || r.span.image) continue;
                float top = line.y + r.dy, bottom = r.dy > 0f || line.kind == DocLayout.LineKind.TABLE_ROW ? top + m.lineHeight(r.font) : line.y + line.h;
                float dx = Math.max(0f, Math.max(r.x - x, x - r.x - m.width(r.text, r.font)));
                float dy = Math.max(0f, Math.max(top - y, y - bottom));
                float off = Math.max(dx, dy);
                if (off <= slop && off < near) {
                    near = off;
                    best = r.span.link;
                }
            }
        }
        return best;
    }
}
