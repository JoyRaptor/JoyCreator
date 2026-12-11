package com.fadcam.doc;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.markdoc.DocStrips;
import com.fadcam.markdoc.DocStyle;
import com.fadcam.markdoc.Span;
import com.fadcam.markdoc.TextMeasurer;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * DOC-1 A1: the one document drawer every host uses (Capture prompter, JoyBrush document board, Studio preview and export).
 * It paints a {@link DocPage} into horizontal strips once and draws a window by placing the strips it overlaps, so
 * scrolling never lays out or repaints text. No WebView and no per-letter shader: plain Canvas text, painted once per strip.
 *
 * <p>{@link #paintRange} is the same painting without the cache (an export frame, a still): parity by construction.</p>
 *
 * <p>DOC-1 E2: a heading can wear a look (a TextLab title look) through {@link HeadingPictures}: the picture is baked into the
 * strip in place of the heading's text, so a looked heading costs nothing per frame either.</p>
 */
public final class DocDrawer {

    /** A ready picture of a heading line: see-through, drawn at {@link #em} px to the em. */
    public static final class Picture {
        @NonNull public final Bitmap bitmap;
        public final float em;

        public Picture(@NonNull Bitmap bitmap, float em) {
            this.bitmap = bitmap;
            this.em = em;
        }
    }

    /**
     * Pictures for headings that wear a look. Called while a strip is painted (the drawing thread): return a picture already
     * made, or null to draw the plain heading now (fetch it elsewhere, then {@link #invalidate} the drawer).
     */
    public interface HeadingPictures {
        @Nullable
        Picture picture(int level, @NonNull String text, float sizePx);
    }

    public static final int DEFAULT_STRIP_PX = 512;
    /**
     * Rows painted above and below each strip and then cut off. Android rasterises a soft edge (a box corner, a bar) a shade
     * differently when the bitmap's own edge clips it; with this margin no strip edge clips what the window shows, so the
     * strips equal one direct painting pixel for pixel (emulator test: within ~10 px of an edge, one colour step).
     */
    static final int OVERLAP_PX = 32;

    private final int stripPx;
    @Nullable private DocPage page;
    @Nullable private DocStrips strips;
    private final Map<Integer, Bitmap> cache = new HashMap<>();
    private final Paint blit = new Paint();
    private final android.graphics.Rect src = new android.graphics.Rect(), dst = new android.graphics.Rect();
    @Nullable private HeadingPictures pictures;
    private int painted;
    /** DOC-1b trial: strips copied to GPU-resident (hardware) bitmaps once painted; see {@link #setGpuStrips}. */
    private boolean gpuStrips;
    /** Whether the cached strips are hardware bitmaps (they cannot be drawn on a software canvas). */
    private boolean cacheOnGpu;

    public DocDrawer(int stripPx) {
        this.stripPx = Math.max(64, stripPx);
    }

    /** A new text, look or width: the strips are dropped and painted again as they come into view. */
    public void setDocument(@NonNull DocPage page) {
        release();
        this.page = page;
        this.strips = new DocStrips(stripPx, page.layout.height);
    }

    @Nullable
    public DocPage page() {
        return page;
    }

    /** Heading looks on or off (null): the strips are painted again. */
    public void setHeadingPictures(@Nullable HeadingPictures pictures) {
        this.pictures = pictures;
        invalidate();
    }

    /**
     * DOC-1b trial: on a hardware-drawn canvas, hand each strip to the GPU once, as it is painted (a hardware bitmap),
     * instead of leaving the upload to the frame that first shows it. A software canvas (an export, a still) keeps
     * ordinary strips. Off by default until the Note 9 frame-time check picks it.
     */
    public void setGpuStrips(boolean on) {
        if (gpuStrips != on) { gpuStrips = on; invalidate(); }
    }

    /** Paint every strip again as it comes into view (a heading picture arrived). The drawing thread only. */
    public void invalidate() {
        for (Bitmap b : cache.values()) b.recycle();
        cache.clear();
    }

    /** Draw the window whose top is document y {@code scroll} and {@code viewportPx} tall, at the canvas's (0, 0). */
    public void draw(@NonNull Canvas canvas, float scroll, float viewportPx) {
        if (page == null || strips == null) return;
        int[] keep = strips.keep(scroll, viewportPx);
        int[] vis = strips.visible(scroll, viewportPx);
        if (keep == null || vis == null) return;
        boolean onGpu = gpuStrips && canvas.isHardwareAccelerated() && android.os.Build.VERSION.SDK_INT >= 26;
        if (onGpu != cacheOnGpu) { invalidate(); cacheOnGpu = onGpu; }
        for (Iterator<Map.Entry<Integer, Bitmap>> it = cache.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Bitmap> e = it.next();
            if (e.getKey() < keep[0] || e.getKey() > keep[1]) { e.getValue().recycle(); it.remove(); }
        }
        canvas.save();
        canvas.clipRect(0, 0, page.layout.width, viewportPx);
        int s = Math.round(scroll);
        for (int i = vis[0]; i <= vis[1]; i++) {
            Bitmap b = strip(i);
            int top = (int) strips.top(i) - s;
            src.set(0, OVERLAP_PX, b.getWidth(), OVERLAP_PX + stripPx);
            dst.set(0, top, b.getWidth(), top + stripPx);
            canvas.drawBitmap(b, src, dst, blit);                                          // same size: a plain copy
        }
        canvas.restore();
    }

    /** Strips painted since the document was set (a test reads it: scrolling inside the kept strips paints none). */
    public int stripsPainted() {
        return painted;
    }

    public void release() {
        for (Bitmap b : cache.values()) b.recycle();
        cache.clear();
        painted = 0;
    }

    @NonNull
    private Bitmap strip(int i) {
        Bitmap b = cache.get(i);
        if (b != null) return b;
        DocPage p = page;
        int w = Math.max(1, (int) Math.ceil(p.layout.width));
        b = Bitmap.createBitmap(w, stripPx + 2 * OVERLAP_PX, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float top = strips.top(i) - OVERLAP_PX;
        c.translate(0, -top);
        paintRange(c, p, pictures, top, top + stripPx + 2 * OVERLAP_PX);
        if (cacheOnGpu && android.os.Build.VERSION.SDK_INT >= 26) {
            Bitmap g = b.copy(Bitmap.Config.HARDWARE, false);                             // uploaded here, once
            if (g != null) { b.recycle(); b = g; }
        }
        cache.put(i, b);
        painted++;
        return b;
    }

    // ── painting ─────────────────────────────────────────────────────────────

    /** Paint the part of {@code page} between document y {@code top} and {@code bottom}, in document coordinates (the caller translates). */
    public static void paintRange(@NonNull Canvas c, @NonNull DocPage page, float top, float bottom) {
        paintRange(c, page, null, top, bottom);
    }

    /** As above, with heading looks: a heading line that has a picture draws it instead of its text. */
    public static void paintRange(@NonNull Canvas c, @NonNull DocPage page, @Nullable HeadingPictures pics, float top, float bottom) {
        DocLayout lay = page.layout;
        DocLook look = page.look;
        DocStyle st = page.style;
        AndroidTextMeasurer m = page.measurer;
        float em = st.base;
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);   // per call: a strip or an export frame, not per letter
        RectF r = new RectF();
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(look.background);
        c.drawRect(0, top, lay.width, bottom, fill);

        fill.setColor(look.codeBg);
        for (float[] box : page.codeBoxes) {
            if (box[1] <= top || box[0] >= bottom) continue;
            r.set(st.margin, box[0], lay.width - st.margin, box[1]);
            c.drawRoundRect(r, em * 0.3f, em * 0.3f, fill);
        }

        // a look's glow may reach past its line: take lines a little beyond the range so a strip seam never cuts a heading
        // picture (each strip clips to itself; both sides draw the same picture)
        float reach = pics != null ? em * 3f : 0f;
        List<DocLayout.Line> lines = lay.lines;
        int from = Math.max(0, DocScroll.lineAt(lay, top - reach));
        Paint pic = pics != null ? new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG) : null;
        for (int li = from; li < lines.size(); li++) {
            DocLayout.Line line = lines.get(li);
            if (line.y >= bottom + reach) break;
            DocLayout.Line next = li + 1 < lines.size() ? lines.get(li + 1) : null;
            int level = page.headingLevel(line);
            if (pics != null && level > 0 && !line.runs.isEmpty() && drawPicture(c, lay, st, pics, line, level, pic, r)) continue;
            if (line.quote > 0 && line.y < bottom) quoteBars(c, line, next, look, st, em, fill);   // a bar runs on past its line, into the gap
            if (line.y >= bottom || line.y + line.h <= top) continue;
            if (line.kind == DocLayout.LineKind.RULE) {
                fill.setColor(look.rule);
                float t = Math.max(1f, em * 0.05f), cy = line.y + line.h / 2f;
                c.drawRect(line.x, cy - t / 2f, lay.width - st.margin, cy + t / 2f, fill);
                continue;
            }
            if (line.kind == DocLayout.LineKind.TABLE_ROW) tableRow(c, line, next, look, em, fill);
            if (line.marker != null) marker(c, line, look, m, em, fill, r);
            int base = level > 0 ? look.heading : line.quote > 0 ? look.quoteText
                    : line.kind == DocLayout.LineKind.CODE ? look.codeText : look.text;
            for (DocLayout.Run run : line.runs) drawRun(c, line, run, base, look, m, fill, r);
        }
    }

    /** One run on its baseline: the line's own (text, code) or its table cell's (a row's runs carry a dy into the row). */
    private static void drawRun(Canvas c, DocLayout.Line line, DocLayout.Run run, int base, DocLook look, AndroidTextMeasurer m,
                                Paint fill, RectF r) {
        TextMeasurer.Font f = run.font;
        float asc = m.ascent(f), desc = m.descent(f);
        float y;
        if (line.kind == DocLayout.LineKind.TABLE_ROW) {
            float lh = (asc + desc) * look.lineSpacing;                                  // the cell line's height, as laid out
            y = line.y + run.dy + (lh - asc - desc) / 2f + asc;
        } else {
            y = baseline(line, m);
        }
        Paint p = m.paint(f);
        Span sp = run.span;
        int colour = base;
        boolean link = sp != null && sp.link != null && !sp.image;
        if (link) colour = look.link;
        if (sp != null && sp.image) colour = look.muted;
        if (sp != null && sp.code && line.kind != DocLayout.LineKind.CODE && !run.text.trim().isEmpty()) {
            float pad = f.size * 0.2f;
            r.set(run.x - pad, y - asc - pad * 0.5f, run.x + m.width(run.text, f) + pad, y + desc + pad * 0.5f);
            fill.setColor(look.codeBg);
            c.drawRoundRect(r, pad, pad, fill);
            colour = look.codeText;
        }
        p.setColor(colour);
        p.setUnderlineText(link);
        p.setStrikeThruText(sp != null && sp.strike);
        c.drawText(run.text, run.x, y, p);
    }

    /** A text line's baseline: its tallest run's ascent, the spare height (line spacing) shared above and below. */
    private static float baseline(DocLayout.Line line, AndroidTextMeasurer m) {
        float asc = 0, desc = 0;
        for (DocLayout.Run run : line.runs) {
            asc = Math.max(asc, m.ascent(run.font));
            desc = Math.max(desc, m.descent(run.font));
        }
        if (asc == 0 && desc == 0) return line.y + line.h * 0.8f;
        return line.y + (line.h - asc - desc) / 2f + asc;
    }

    private static void tableRow(Canvas c, DocLayout.Line row, @Nullable DocLayout.Line next, DocLook look, float em, Paint fill) {
        float[] cols = row.cols;
        if (cols == null || cols.length < 2) return;
        float left = cols[0], right = cols[cols.length - 1], t = Math.max(1f, em * 0.04f);
        if (row.header) {
            fill.setColor(look.tableHeaderBg);
            c.drawRect(left, row.y, right, row.y + row.h, fill);
        }
        fill.setColor(look.tableLine);
        c.drawRect(left, row.y, right, row.y + t, fill);                                   // top edge
        boolean last = next == null || next.block != row.block || next.kind != DocLayout.LineKind.TABLE_ROW;
        if (last) c.drawRect(left, row.y + row.h - t, right, row.y + row.h, fill);
        for (float x : cols) c.drawRect(x - t / 2f, row.y, x + t / 2f, row.y + row.h, fill);
    }

    /** Bars left of a quote, carried across to the next line when it is quoted at least as deep (no break in the bar). */
    private static void quoteBars(Canvas c, DocLayout.Line line, @Nullable DocLayout.Line next, DocLook look, DocStyle st, float em, Paint fill) {
        fill.setColor(look.quoteBar);
        float w = Math.max(2f, em * 0.1f);
        for (int k = 0; k < line.quote; k++) {
            float x = st.margin + st.quoteIndent * k + st.quoteIndent * 0.2f;
            float bottom = line.y + line.h;
            if (next != null && next.quote > k) bottom = next.y;
            c.drawRect(x, line.y, x + w, bottom, fill);
        }
    }

    /** A bullet or number right of the gutter's middle, or a task box drawn as a box (with a tick when done). */
    private static void marker(Canvas c, DocLayout.Line line, DocLook look, AndroidTextMeasurer m, float em, Paint fill, RectF r) {
        TextMeasurer.Font f = line.runs.isEmpty() ? new TextMeasurer.Font(em, false, false, false) : line.runs.get(0).font;
        float y = baseline(line, m), asc = m.ascent(f), gap = em * 0.4f;
        boolean box = "☐".equals(line.marker), done = "☑".equals(line.marker);
        if (box || done) {
            float s = asc * 0.82f, right = line.x - gap, cy = y - asc * 0.38f;
            r.set(right - s, cy - s / 2f, right, cy + s / 2f);
            fill.setColor(done ? look.checkboxOn : look.checkbox);
            if (done) {
                c.drawRoundRect(r, s * 0.18f, s * 0.18f, fill);
                tick(c, r, look.background, em);
            } else {
                fill.setStyle(Paint.Style.STROKE);
                fill.setStrokeWidth(Math.max(1f, em * 0.08f));
                c.drawRoundRect(r, s * 0.18f, s * 0.18f, fill);
                fill.setStyle(Paint.Style.FILL);
            }
            return;
        }
        Paint p = m.paint(f);
        p.setColor(look.muted);
        p.setUnderlineText(false);
        p.setStrikeThruText(false);
        c.drawText(line.marker, line.x - gap - m.width(line.marker, f), y, p);
    }

    /** Draw a heading line's look picture: its em matched to the heading's size, centred on the line, kept on the page. */
    private static boolean drawPicture(Canvas c, DocLayout lay, DocStyle st, HeadingPictures pics, DocLayout.Line line, int level,
                                       Paint paint, RectF r) {
        DocLayout.Run first = line.runs.get(0);
        float size = first.font.size;
        StringBuilder text = new StringBuilder();
        for (DocLayout.Run run : line.runs) text.append(run.text);
        Picture p = pics.picture(level, text.toString().trim(), size);
        if (p == null || p.bitmap.isRecycled() || p.em <= 0f) return false;
        float k = size / p.em;
        float w = p.bitmap.getWidth() * k, h = p.bitmap.getHeight() * k;
        float room = lay.width - st.margin - first.x;
        if (w > room && room > 0f) { float s = room / w; w *= s; h *= s; }
        float cy = line.y + line.h / 2f;
        r.set(first.x, cy - h / 2f, first.x + w, cy + h / 2f);
        c.drawBitmap(p.bitmap, null, r, paint);
        return true;
    }

    private static void tick(Canvas c, RectF box, int colour, float em) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(Math.max(1.5f, em * 0.1f));
        p.setColor(colour);
        Path t = new Path();
        float w = box.width(), h = box.height();
        t.moveTo(box.left + w * 0.22f, box.top + h * 0.52f);
        t.lineTo(box.left + w * 0.42f, box.top + h * 0.72f);
        t.lineTo(box.left + w * 0.78f, box.top + h * 0.3f);
        c.drawPath(t, p);
    }
}
