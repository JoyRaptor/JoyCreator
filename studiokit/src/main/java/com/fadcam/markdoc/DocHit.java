package com.fadcam.markdoc;

/** DOC-1v: which link a finger is on, on a laid-out page. Pure Java. */
public final class DocHit {

    private DocHit() {}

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
