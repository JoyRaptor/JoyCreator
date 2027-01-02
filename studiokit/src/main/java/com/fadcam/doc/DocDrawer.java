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
        /** How bright its letters are, 0 to 1 (measured once, when first drawn); below 0 = not measured yet. */
        private float bright = -1f;

        /** Its letters' average brightness, by how solid each part is. */
        float bright() {
            if (bright >= 0f) return bright;
            float sum = 0f, solid = 0f;
            try {
                int w = Math.min(64, bitmap.getWidth()), h = Math.min(24, bitmap.getHeight());
                Bitmap small = Bitmap.createScaledBitmap(bitmap, Math.max(1, w), Math.max(1, h), true);
                int[] px = new int[small.getWidth() * small.getHeight()];
                small.getPixels(px, 0, small.getWidth(), 0, 0, small.getWidth(), small.getHeight());
                if (small != bitmap) small.recycle();
                for (int p : px) {
                    float a = (p >>> 24) / 255f;
                    sum += a * DocLook.luminance(p);
                    solid += a;
                }
            } catch (RuntimeException e) {                                              // a picture that cannot be read back: left as it is
                solid = 0f;
            }
            bright = solid <= 0f ? 0.5f : sum / solid;
            return bright;
        }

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
    private final java.util.concurrent.atomic.AtomicInteger painted = new java.util.concurrent.atomic.AtomicInteger();
    /** Strips painted inside {@link #draw} (on the drawing thread): with paint-ahead a steady scroll keeps this still. */
    private int paintedInFrame;

    /**
     * DOC-1b: strips about to scroll into view are painted on a worker thread, so a scroll never paints on the drawing
     * thread. On the Note 9 one strip painted inside a frame took 27 ms; that missed frame knocked the display pipeline
     * out of step and every later frame waited a whole refresh (queue 1026: 2 ms -> 13-16 ms a frame, the rest of the
     * scroll). Off unless a host asks ({@link #setPaintAhead}); a strip still missing when it shows is painted at once.
     */
    private boolean ahead;
    /**
     * The canvas draw() last drew on was hardware-drawn: strips painted ahead are then also handed to the GPU on the
     * worker (a hardware bitmap), because the upload of a new strip inside a frame cost 24 ms on the Note 9 and tripped
     * the same slow state as painting did (queue 1030). A software canvas (an export, a test) keeps ordinary strips.
     */
    private boolean onGpu;
    /** One low-priority worker for every drawer (a few document views at most; strips are quick off the frame). */
    private static java.util.concurrent.ExecutorService worker;

    private static synchronized java.util.concurrent.ExecutorService worker() {
        if (worker == null) {
            worker = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "doc-strips-ahead");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY + 1);
                return t;
            });
        }
        return worker;
    }
    /** Strips the worker finished, waiting for the drawing thread to take them. Keyed by strip, tagged with {@link #generation}. */
    private final Map<Integer, Object[]> arrived = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<Integer> pending = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    /** Bumped by every change that makes painted strips stale; a worker strip of an older generation is thrown away. */
    private volatile int generation;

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

    /** Paint strips about to come into view on a worker thread (on-screen hosts: the prompter, Studio's preview). */
    public void setPaintAhead(boolean on) {
        if (ahead == on) return;
        ahead = on;
        if (!on) dropAhead();
    }

    /** Paint every strip again as it comes into view (a heading picture arrived). The drawing thread only. */
    public void invalidate() {
        dropAhead();
        for (Bitmap b : cache.values()) b.recycle();
        cache.clear();
    }

    /** Draw the window whose top is document y {@code scroll} and {@code viewportPx} tall, at the canvas's (0, 0). */
    public void draw(@NonNull Canvas canvas, float scroll, float viewportPx) {
        if (page == null || strips == null) return;
        int[] keep = strips.keep(scroll, viewportPx);
        int[] vis = strips.visible(scroll, viewportPx);
        if (keep == null || vis == null) return;
        for (Iterator<Map.Entry<Integer, Bitmap>> it = cache.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Bitmap> e = it.next();
            if (e.getKey() < keep[0] || e.getKey() > keep[1]) { e.getValue().recycle(); it.remove(); }
        }
        boolean hw = canvas.isHardwareAccelerated() && android.os.Build.VERSION.SDK_INT >= 26;
        if (hw != onGpu) { onGpu = hw; invalidate(); }       // a software canvas cannot draw a hardware strip: start over
        if (ahead) takeArrived(keep);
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
        if (ahead) {
            for (int i = keep[0]; i <= keep[1]; i++) if (!cache.containsKey(i)) queue(i);
        }
    }

    /** Where the last strip ends, in document px: {@link #draw} paints nothing below it, which may be above a tall window's end. */
    public float stripsEnd() {
        return strips == null ? 0f : strips.top(strips.count());
    }

    private void takeArrived(int[] keep) {
        if (arrived.isEmpty()) return;
        for (Iterator<Map.Entry<Integer, Object[]>> it = arrived.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Object[]> e = it.next();
            it.remove();
            Bitmap b = (Bitmap) e.getValue()[0];
            int i = e.getKey();
            if ((Integer) e.getValue()[1] != generation || cache.containsKey(i) || i < keep[0] || i > keep[1]) b.recycle();
            else cache.put(i, b);
        }
    }

    private void queue(int i) {
        DocPage p = page;
        DocStrips st = strips;
        if (p == null || st == null || !pending.add(i)) return;
        final int gen = generation;
        final HeadingPictures pics = pictures;
        final boolean upload = onGpu;
        try {
            worker().execute(() -> {
                try {
                    if (gen != generation) return;
                    Bitmap b = paintStrip(p, st, pics, i);
                    if (upload && android.os.Build.VERSION.SDK_INT >= 26) {
                        Bitmap g = b.copy(Bitmap.Config.HARDWARE, false);                 // uploaded here, off the frame
                        if (g != null) { b.recycle(); b = g; }
                    }
                    if (gen != generation) { b.recycle(); return; }
                    Object[] old = arrived.put(i, new Object[]{b, gen});
                    if (old != null) ((Bitmap) old[0]).recycle();
                } catch (RuntimeException | OutOfMemoryError e) {
                    android.util.Log.w("DocDrawer", "strip " + i + " not painted ahead; it is painted when it shows", e);
                } finally {
                    pending.remove(i);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            pending.remove(i);
        }
    }

    /** Throw away strips painted or being painted ahead (the page or its pictures changed). */
    private void dropAhead() {
        generation++;
        for (Object[] v : arrived.values()) ((Bitmap) v[0]).recycle();
        arrived.clear();
    }

    /** Strips painted since the document was set (a test reads it: scrolling inside the kept strips paints none). */
    public int stripsPainted() {
        return painted.get();
    }

    /** Strips painted inside a draw call, on the drawing thread (a test reads it: paint-ahead keeps a steady scroll at 0). */
    public int stripsPaintedInFrame() {
        return paintedInFrame;
    }

    public void release() {
        for (Bitmap b : cache.values()) b.recycle();
        cache.clear();
        dropAhead();
        painted.set(0);
        paintedInFrame = 0;
    }

    @NonNull
    private Bitmap strip(int i) {
        Bitmap b = cache.get(i);
        if (b != null) return b;
        b = paintStrip(page, strips, pictures, i);
        paintedInFrame++;
        cache.put(i, b);
        return b;
    }

    /** One strip of {@code p}; either thread. The page's measurer holds Paints that are not thread-safe: one painter at a time. */
    @NonNull
    private Bitmap paintStrip(@NonNull DocPage p, @NonNull DocStrips st, @Nullable HeadingPictures pics, int i) {
        int w = Math.max(1, (int) Math.ceil(p.layout.width));
        Bitmap b = Bitmap.createBitmap(w, stripPx + 2 * OVERLAP_PX, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float top = st.top(i) - OVERLAP_PX;
        c.translate(0, -top);
        synchronized (p.measurer) {
            paintRange(c, p, pics, top, top + stripPx + 2 * OVERLAP_PX);
        }
        painted.incrementAndGet();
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

        for (int i = 0; i < page.callouts.size(); i++) {                                    // Obsidian's callouts: a tinted box, a bar on its left
            float[] box = page.callouts.get(i);
            if (box[1] <= top || box[0] >= bottom) continue;
            int tint = look.calloutColour(page.calloutTypes.get(i));
            r.set(box[2], box[0], box[3], box[1]);
            fill.setColor((tint & 0x00FFFFFF) | 0x24000000);
            c.drawRoundRect(r, em * 0.3f, em * 0.3f, fill);
            c.save();
            c.clipRect(box[2], box[0], box[2] + Math.max(3f, em * 0.16f), box[1]);
            fill.setColor(tint);
            c.drawRoundRect(r, em * 0.3f, em * 0.3f, fill);
            c.restore();
        }

        fill.setColor(look.codeBg);
        for (float[] box : page.codeBoxes) {
            if (box[1] <= top || box[0] >= bottom) continue;
            r.set(box[2], box[0], box[3], box[1]);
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
            if (pics != null && level > 0 && !line.runs.isEmpty() && drawPicture(c, look, pics, line, level, pic, r)) continue;
            if (line.quote + line.outside > 0 && line.y < bottom) quoteBars(c, line, next, look, st, em, fill);   // a bar runs on past its line, into the gap
            if (line.y >= bottom || line.y + line.h <= top) continue;
            if (line.kind == DocLayout.LineKind.RULE) {
                fill.setColor(look.rule);
                float t = Math.max(1f, em * 0.05f), cy = line.y + line.h / 2f;
                c.drawRect(line.x, cy - t / 2f, line.right, cy + t / 2f, fill);
                continue;
            }
            if (line.kind == DocLayout.LineKind.PICTURE) {
                drawPhoto(c, page.pictures.bitmap(line.src), line, em);
                continue;
            }
            if (line.kind == DocLayout.LineKind.TABLE_ROW) tableRow(c, line, next, look, em, fill);
            if (line.marker != null) marker(c, line, look, m, em, fill, r);
            int base = level > 0 ? look.heading : line.calloutTitle ? look.calloutColour(line.callout) : line.quote > 0 ? look.quoteText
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
        if (sp != null && sp.mark) {
            fill.setColor(look.mark);
            c.drawRect(run.x, y - asc * 0.92f, run.x + m.width(run.text, f), y + desc, fill);
        }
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
        words(c, run.text, run.x, y, run.rtl, p, look);
    }

    /** One piece of text on its baseline, with the look's halo round its letters when it has one. */
    public static void words(@NonNull Canvas c, @NonNull String s, float x, float y, boolean rtl, @NonNull Paint p, @NonNull DocLook look) {
        if (look.halo != 0) {
            p.setShadowLayer(Math.max(2f, p.getTextSize() * 0.14f), 0f, 0f, look.halo);
            put(c, s, x, y, rtl, p);                                                     // twice: one soft edge is too thin on a bright face
        }
        put(c, s, x, y, rtl, p);
        if (look.halo != 0) p.clearShadowLayer();                                        // the measurer's paint is shared
    }

    private static void put(Canvas c, String s, float x, float y, boolean rtl, Paint p) {
        if (rtl) c.drawTextRun(s, 0, s.length(), 0, s.length(), x, y, true, p);
        else c.drawText(s, x, y, p);
    }

    /** A picture from the Joy folder on a line of its own, its corners a little round. */
    private static void drawPhoto(Canvas c, @Nullable Bitmap b, DocLayout.Line line, float em) {
        if (b == null || b.isRecycled()) return;
        android.graphics.BitmapShader sh = new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(line.w / b.getWidth(), line.h / b.getHeight());
        m.postTranslate(line.x, line.y);
        sh.setLocalMatrix(m);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setShader(sh);
        c.drawRoundRect(new RectF(line.x, line.y, line.x + line.w, line.y + line.h), em * 0.25f, em * 0.25f, p);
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

    /** Bars before a quote (right of a Hebrew one), carried across to the next line when it is quoted at least as deep (no break in the bar). */
    private static void quoteBars(Canvas c, DocLayout.Line line, @Nullable DocLayout.Line next, DocLook look, DocStyle st, float em, Paint fill) {
        fill.setColor(look.quoteBar);
        float w = Math.max(2f, em * 0.1f);
        for (int k = 0; k < line.quote; k++) {
            float in = st.quoteIndent * k + st.quoteIndent * 0.2f, x = line.rtl ? line.barRight - in - w : line.barLeft + in;
            float bottom = line.y + line.h;
            if (next != null && (next.box == line.box ? next.quote : line.box > 0 ? 0 : next.outside) > k && next.rtl == line.rtl) bottom = next.y;
            c.drawRect(x, line.y, x + w, bottom, fill);
        }
        for (int k = 0; k < line.outside; k++) {                                    // beside a callout's box, down to what follows it in the quote
            float in = st.quoteIndent * k + st.quoteIndent * 0.2f, x = line.outRtl ? line.outRight - in - w : line.outLeft + in;
            float bottom = line.y + line.h;
            if (next != null && (next.box > 0 ? next.outside : next.quote) > k) bottom = next.y;
            c.drawRect(x, line.y, x + w, bottom, fill);
        }
    }

    /** A bullet or number beside the text (right of a Hebrew line), or a task box drawn as a box (with a tick when done). */
    private static void marker(Canvas c, DocLayout.Line line, DocLook look, AndroidTextMeasurer m, float em, Paint fill, RectF r) {
        TextMeasurer.Font f = line.runs.isEmpty() ? new TextMeasurer.Font(em, false, false, false) : line.runs.get(0).font;
        float y = baseline(line, m), asc = m.ascent(f), gap = em * 0.4f;
        boolean box = "☐".equals(line.marker), done = "☑".equals(line.marker);
        if (box || done) {
            float s = asc * 0.82f, right = line.rtl ? line.end + gap + s : line.x - gap, cy = y - asc * 0.38f;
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
        words(c, line.marker, line.rtl ? line.end + gap : line.x - gap - m.width(line.marker, f), y, false, p, look);
    }

    /** Draw a heading line's look picture: its em matched to the heading's size, centred on the line, kept on the page. */
    private static boolean drawPicture(Canvas c, DocLook look, HeadingPictures pics, DocLayout.Line line, int level,
                                       Paint paint, RectF r) {
        DocLayout.Run first = line.runs.get(0);
        float size = first.font.size;
        StringBuilder text = new StringBuilder();
        for (DocLayout.Run run : line.runs) text.append(run.text);
        Picture p = pics.picture(level, text.toString().trim(), size);
        if (p == null || p.bitmap.isRecycled() || p.em <= 0f) return false;
        float k = size / p.em;
        float w = p.bitmap.getWidth() * k, h = p.bitmap.getHeight() * k;
        float room = line.right - first.x;
        if (w > room && room > 0f) { float s = room / w; w *= s; h *= s; }
        float cy = line.y + line.h / 2f;
        r.set(first.x, cy - h / 2f, first.x + w, cy + h / 2f);
        // Dark letters on a dark page (or pale ones on paper) all but vanished: they get an edge in the page's own heading
        // colour, as a cut-out sticker has. A page with no colour of its own (words on the video) is left alone.
        if ((look.background >>> 24) > 200 && DocLook.contrast(p.bright(), DocLook.luminance(look.background)) < MIN_CONTRAST) {
            Paint edge = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            edge.setColorFilter(new android.graphics.PorterDuffColorFilter(look.heading, android.graphics.PorterDuff.Mode.SRC_IN));
            float reach = Math.max(1.5f, size * 0.05f);
            for (int i = 0; i < 16; i++) {
                double a = Math.PI * i / 8;
                RectF e = new RectF(r);
                e.offset((float) Math.cos(a) * reach, (float) Math.sin(a) * reach);
                c.drawBitmap(p.bitmap, null, e, edge);
            }
        }
        c.drawBitmap(p.bitmap, null, r, paint);
        return true;
    }

    /** Below this a heading's letters are hard to tell from the page. */
    static final float MIN_CONTRAST = 2.6f;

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
