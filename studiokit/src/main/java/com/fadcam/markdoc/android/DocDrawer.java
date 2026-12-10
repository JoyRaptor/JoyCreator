package com.fadcam.markdoc.android;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import androidx.annotation.NonNull;

import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.markdoc.DocStyle;
import com.fadcam.markdoc.TextMeasurer;

import java.util.List;

/**
 * DOC-1b: paints a laid-out document (DOC-1a {@link DocLayout}) onto a Canvas: the window from scroll {@code y}, {@code h} tall.
 * Only the lines touching the window are drawn. Block decorations (code boxes, quote bars, table grid and header) come first,
 * then markers and text, with links underlined and struck text struck. The same call paints every host (prompter, JoyBrush
 * board, Studio preview and export), so they cannot drift apart. Main or worker thread, one drawer per thread.
 */
public final class DocDrawer {

    private final PaintMeasurer m;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    public DocDrawer(@NonNull PaintMeasurer measurer) {
        this.m = measurer;
        line.setStyle(Paint.Style.STROKE);
    }

    @NonNull
    public PaintMeasurer measurer() {
        return m;
    }

    /** Paint the window [y, y + h) of {@code d}, {@code d.width} wide, with its top at the canvas origin. */
    public void draw(@NonNull Canvas c, @NonNull DocLayout d, @NonNull DocStyle st, @NonNull DocColors k, float y, float h) {
        if (k.page != 0) c.drawColor(k.page);
        int[] vis = DocScroll.visible(d, y, h);
        // a code box or table that starts above the window still draws: step back to its block's first line
        int from = vis[0];
        while (from > 0 && from < d.lines.size() && d.lines.get(from).block == d.lines.get(from - 1).block
                && (d.lines.get(from).kind == DocLayout.LineKind.CODE)) from--;
        c.save();
        c.translate(0, -y);
        float dens = Math.max(1f, st.base / 32f * 2f);                                 // hairlines scale with the text
        for (int i = from; i < vis[1]; i++) {
            DocLayout.Line ln = d.lines.get(i);
            if (ln.kind == DocLayout.LineKind.CODE && (i == 0 || d.lines.get(i - 1).block != ln.block || d.lines.get(i - 1).kind != DocLayout.LineKind.CODE)) {
                codeBox(c, d, st, k, i);
            }
        }
        for (int i = vis[0]; i < vis[1]; i++) {
            DocLayout.Line ln = d.lines.get(i);
            switch (ln.kind) {
                case RULE:
                    line.setColor(k.rule);
                    line.setStrokeWidth(dens);
                    c.drawLine(st.margin, ln.y + ln.h / 2f, d.width - st.margin, ln.y + ln.h / 2f, line);
                    break;
                case TABLE_ROW:
                    tableRow(c, ln, k, dens);
                    runs(c, ln, st, k, true);
                    break;
                default:
                    if (ln.quote > 0) quoteBars(c, ln, st, k, dens);
                    if (ln.marker != null) marker(c, ln, st, k);
                    runs(c, ln, st, k, false);
            }
        }
        c.restore();
    }

    private void codeBox(Canvas c, DocLayout d, DocStyle st, DocColors k, int first) {
        int last = first;
        while (last + 1 < d.lines.size() && d.lines.get(last + 1).block == d.lines.get(first).block
                && d.lines.get(last + 1).kind == DocLayout.LineKind.CODE) last++;
        DocLayout.Line a = d.lines.get(first), b = d.lines.get(last);
        r.set(st.margin, a.y - st.codePad, d.width - st.margin, b.y + b.h + st.codePad);
        fill.setColor(k.codeBox);
        float rad = st.codePad * 0.6f;
        c.drawRoundRect(r, rad, rad, fill);
    }

    private void quoteBars(Canvas c, DocLayout.Line ln, DocStyle st, DocColors k, float dens) {
        fill.setColor(k.quoteBar);
        for (int q = 0; q < ln.quote; q++) {
            float x = st.margin + st.quoteIndent * q + st.quoteIndent * 0.25f;
            c.drawRect(x, ln.y, x + 2 * dens, ln.y + ln.h, fill);
        }
    }

    private void marker(Canvas c, DocLayout.Line ln, DocStyle st, DocColors k) {
        TextMeasurer.Font f = ln.runs.isEmpty() ? new TextMeasurer.Font(st.base, false, false, false)
                : new TextMeasurer.Font(ln.runs.get(0).font.size, false, false, false);
        TextPaint p = m.paint(f);
        boolean box = "☐".equals(ln.marker) || "☑".equals(ln.marker);
        float lh = m.lineHeight(f);
        if (box) {                                                                       // drawn, not a font glyph: same on every phone
            float s = f.size * 0.8f, x = ln.x - st.listIndent * 0.5f - s / 2f, top = ln.y + (lh - s) / 2f;
            r.set(x, top, x + s, top + s);
            boolean on = "☑".equals(ln.marker);
            if (on) {
                fill.setColor(k.boxOn);
                c.drawRoundRect(r, s * 0.2f, s * 0.2f, fill);
                line.setColor(k.page != 0 ? k.page : 0xFF000000);
                line.setStrokeWidth(s * 0.14f);
                c.drawLine(x + s * 0.22f, top + s * 0.52f, x + s * 0.42f, top + s * 0.72f, line);
                c.drawLine(x + s * 0.42f, top + s * 0.72f, x + s * 0.78f, top + s * 0.3f, line);
            } else {
                line.setColor(k.dim);
                line.setStrokeWidth(Math.max(1f, s * 0.09f));
                c.drawRoundRect(r, s * 0.2f, s * 0.2f, line);
            }
            return;
        }
        p.setColor(k.dim);
        float w = p.measureText(ln.marker);
        c.drawText(ln.marker, ln.x - st.listIndent * 0.25f - w, ln.y + m.baseline(f, lh), p);
    }

    private void tableRow(Canvas c, DocLayout.Line ln, DocColors k, float dens) {
        float[] cols = ln.cols;
        if (ln.header) {
            fill.setColor(k.tableHead);
            c.drawRect(cols[0], ln.y, cols[cols.length - 1], ln.y + ln.h, fill);
        }
        line.setColor(k.tableLine);
        line.setStrokeWidth(dens * 0.75f);
        c.drawLine(cols[0], ln.y + ln.h, cols[cols.length - 1], ln.y + ln.h, line);
        if (ln.header) c.drawLine(cols[0], ln.y, cols[cols.length - 1], ln.y, line);
        for (float x : cols) c.drawLine(x, ln.y, x, ln.y + ln.h, line);
    }

    private void runs(Canvas c, DocLayout.Line ln, DocStyle st, DocColors k, boolean table) {
        List<DocLayout.Run> rs = ln.runs;
        if (rs.isEmpty()) return;
        // one baseline per line (text and code); per cell line in a table (runs there carry their own dy)
        TextMeasurer.Font tallest = rs.get(0).font;
        for (DocLayout.Run run : rs) if (run.font.size > tallest.size) tallest = run.font;
        float base = ln.y + m.baseline(tallest, ln.h);
        for (DocLayout.Run run : rs) {
            TextPaint p = m.paint(run.font);
            int colour = run.span != null && run.span.link != null ? k.link
                    : ln.kind == DocLayout.LineKind.CODE || (run.span != null && run.span.code) ? k.codeInk
                    : !table && run.font.size > st.base * 1.01f && !run.font.mono ? k.heading : k.ink;   // headings are the only text larger than the body
            p.setColor(colour);
            float y = table ? ln.y + run.dy + m.baseline(run.font, m.lineHeight(run.font)) : base;
            String text = run.span != null && run.span.image ? "🖼 " + run.text : run.text;
            c.drawText(text, run.x, y, p);
            if (run.span != null && (run.span.link != null || run.span.strike)) {
                float w = p.measureText(text);
                line.setColor(colour);
                line.setStrokeWidth(Math.max(1f, run.font.size / 16f));
                if (run.span.link != null) c.drawLine(run.x, y + run.font.size * 0.12f, run.x + w, y + run.font.size * 0.12f, line);
                if (run.span.strike) c.drawLine(run.x, y - run.font.size * 0.3f, run.x + w, y - run.font.size * 0.3f, line);
            }
        }
    }
}
