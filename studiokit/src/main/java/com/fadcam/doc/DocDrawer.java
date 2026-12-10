package com.fadcam.doc;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.joybrush.core.markdoc.DocLayout;
import cc.joycreator.joybrush.core.markdoc.DocLine;
import cc.joycreator.joybrush.core.markdoc.DocRun;
import cc.joycreator.joybrush.core.markdoc.DocShape;
import cc.joycreator.joybrush.core.markdoc.DocStrips;
import cc.joycreator.joybrush.core.markdoc.DocStyle;
import cc.joycreator.joybrush.core.markdoc.FontMetrics;
import kotlin.ranges.IntRange;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * DOC-1 A1: the one document drawer every host uses (Capture prompter, JoyBrush document board, Studio preview and
 * export). It paints a {@link DocLayout} into horizontal strips once and draws a window by placing the strips it
 * overlaps, so scrolling never lays out or repaints text. No WebView and no per-letter shader: plain Canvas text,
 * painted once per strip.
 *
 * <p>{@link #paintRange} is the same painting without the cache (an export frame, a still): parity by construction.</p>
 *
 * <p>DOC-1 E2: a heading can wear a look (a TextLab title look) through {@link HeadingPictures}: the picture is baked
 * into the strip in place of the heading's text, so a looked heading costs nothing per frame either.</p>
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
     * Pictures for headings that wear a look. Called while a strip is painted (the drawing thread): return a picture
     * already made, or null to draw the plain heading now (fetch it elsewhere, then {@link #invalidate} the drawer).
     */
    public interface HeadingPictures {
        @Nullable
        Picture picture(int level, @NonNull String text, float sizePx);
    }

    public static final int DEFAULT_STRIP_PX = 512;

    private final int stripPx;
    private final AndroidTextMeasurer measurer;
    @Nullable private DocLayout layout;
    @Nullable private DocStyle style;
    @Nullable private DocStrips strips;
    private final Map<Integer, Bitmap> cache = new HashMap<>();
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG);
    @Nullable private HeadingPictures pictures;
    private int painted;

    /** [measurer] must be the one the layout was built with (its Paints draw the text). */
    public DocDrawer(int stripPx, @NonNull AndroidTextMeasurer measurer) {
        this.stripPx = Math.max(64, stripPx);
        this.measurer = measurer;
    }

    /** A new layout or style: the strips are dropped and painted again as they come into view. */
    public void setDocument(@NonNull DocLayout layout, @NonNull DocStyle style) {
        release();
        this.layout = layout;
        this.style = style;
        this.strips = new DocStrips(stripPx, layout.getHeight());
    }

    /** Heading looks on or off (null): the strips are painted again. */
    public void setHeadingPictures(@Nullable HeadingPictures pictures) {
        this.pictures = pictures;
        invalidate();
    }

    /** Paint every strip again as it comes into view (a heading picture arrived). The drawing thread only. */
    public void invalidate() {
        for (Bitmap b : cache.values()) b.recycle();
        cache.clear();
    }

    /** Draw the window whose top is document y [scroll] and [viewportPx] tall, at the canvas's (0, 0). */
    public void draw(@NonNull Canvas canvas, float scroll, float viewportPx) {
        if (layout == null || strips == null) return;
        IntRange keep = strips.keep(scroll, viewportPx);
        for (Iterator<Map.Entry<Integer, Bitmap>> it = cache.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Bitmap> e = it.next();
            if (e.getKey() < keep.getFirst() || e.getKey() > keep.getLast()) { e.getValue().recycle(); it.remove(); }
        }
        IntRange vis = strips.visible(scroll, viewportPx);
        canvas.save();
        canvas.clipRect(0, 0, layout.getWidth(), viewportPx);
        for (int i = vis.getFirst(); i <= vis.getLast(); i++) {
            canvas.drawBitmap(strip(i), 0, strips.top(i) - scroll, blit);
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
        DocLayout lay = layout;
        int w = Math.max(1, (int) Math.ceil(lay.getWidth()));
        b = Bitmap.createBitmap(w, stripPx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float top = strips.top(i);
        c.translate(0, -top);
        paintRange(c, lay, style, measurer, pictures, top, top + stripPx);
        cache.put(i, b);
        painted++;
        return b;
    }

    // ── painting ─────────────────────────────────────────────────────────────

    /**
     * Paint the part of [lay] between document y [top] and [bottom] onto [c] in document coordinates (the caller
     * translates): the background, the shapes under the text, then the text. Background off: pass a style whose
     * background is transparent.
     */
    public static void paintRange(@NonNull Canvas c, @NonNull DocLayout lay, @NonNull DocStyle st,
                                  @NonNull AndroidTextMeasurer m, float top, float bottom) {
        paintRange(c, lay, st, m, null, top, bottom);
    }

    /** As above, with heading looks: a heading line that has a picture draws it instead of its text. */
    public static void paintRange(@NonNull Canvas c, @NonNull DocLayout lay, @NonNull DocStyle st,
                                  @NonNull AndroidTextMeasurer m, @Nullable HeadingPictures pics,
                                  float top, float bottom) {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);   // per call: a strip or an export frame, not per letter
        RectF r = new RectF();
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(st.getBackground());
        c.drawRect(0, top, lay.getWidth(), bottom, fill);
        float em = st.getEm();
        for (DocShape s : lay.shapesIn(top, bottom)) {
            fill.setColor(s.getColour());
            fill.setStyle(Paint.Style.FILL);
            r.set(s.getLeft(), s.getTop(), s.getRight(), s.getBottom());
            switch (s.getKind()) {
                case CODE_BG:
                    c.drawRoundRect(r, em * 0.3f, em * 0.3f, fill);
                    break;
                case CHECKBOX:
                    fill.setStyle(Paint.Style.STROKE);
                    fill.setStrokeWidth(Math.max(1f, em * 0.09f));
                    c.drawRoundRect(r, em * 0.15f, em * 0.15f, fill);
                    break;
                case CHECKBOX_ON:
                    c.drawRoundRect(r, em * 0.15f, em * 0.15f, fill);
                    tick(c, r, st.getBackground(), em);
                    break;
                default:
                    c.drawRect(r, fill);
            }
        }
        fill.setStyle(Paint.Style.FILL);
        // a look's glow may reach past its line: take heading lines a little beyond the range so a strip seam
        // never cuts one (each strip clips to itself; both sides draw the same picture)
        float reach = pics != null ? em * 3f : 0f;
        Paint pic = pics != null ? new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG) : null;
        for (DocLine line : lay.linesIn(top - reach, bottom + reach)) {
            if (pics != null && line.getHeading() > 0 && !line.getRuns().isEmpty()) {
                if (drawPicture(c, lay, st, pics, line, pic, r)) continue;
            }
            if (line.getY() >= bottom || line.getY() + line.getHeight() <= top) continue;
            float base = line.getBaseline();
            for (DocRun run : line.getRuns()) {
                Paint p = m.paint(run.getFont());
                int flags = run.getFlags();
                if ((flags & DocRun.CODE) != 0) {
                    FontMetrics fm = m.metrics(run.getFont());
                    float pad = run.getFont().getSizePx() * 0.2f;
                    r.set(run.getX() - pad, base - fm.getAscent() - pad * 0.5f, run.getX() + run.getWidth() + pad, base + fm.getDescent() + pad * 0.5f);
                    fill.setColor(st.getCodeBg());
                    c.drawRoundRect(r, pad, pad, fill);
                }
                p.setColor(run.getColour());
                p.setUnderlineText((flags & DocRun.UNDERLINE) != 0);
                p.setStrikeThruText((flags & DocRun.STRIKE) != 0);
                c.drawText(run.getText(), run.getX(), base, p);
            }
        }
    }

    /** Draw a heading line's look picture: its em matched to the heading's size, centred on the line, kept on the page. */
    private static boolean drawPicture(@NonNull Canvas c, @NonNull DocLayout lay, @NonNull DocStyle st,
                                       @NonNull HeadingPictures pics, @NonNull DocLine line, @NonNull Paint paint,
                                       @NonNull RectF r) {
        DocRun first = line.getRuns().get(0);
        float size = first.getFont().getSizePx();
        Picture p = pics.picture(line.getHeading(), line.getText().trim(), size);
        if (p == null || p.bitmap.isRecycled() || p.em <= 0f) return false;
        float k = size / p.em;
        float w = p.bitmap.getWidth() * k, h = p.bitmap.getHeight() * k;
        float room = lay.getWidth() - st.getMarginX() - first.getX();
        if (w > room && room > 0f) { float f = room / w; w *= f; h *= f; }
        float cy = line.getY() + line.getHeight() / 2f;
        r.set(first.getX(), cy - h / 2f, first.getX() + w, cy + h / 2f);
        c.drawBitmap(p.bitmap, null, r, paint);
        return true;
    }

    private static void tick(@NonNull Canvas c, @NonNull RectF box, int colour, float em) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(Math.max(1.5f, em * 0.12f));
        p.setColor(colour);
        Path t = new Path();
        float w = box.width(), h = box.height();
        t.moveTo(box.left + w * 0.22f, box.top + h * 0.52f);
        t.lineTo(box.left + w * 0.42f, box.top + h * 0.72f);
        t.lineTo(box.left + w * 0.78f, box.top + h * 0.3f);
        c.drawPath(t, p);
    }
}
