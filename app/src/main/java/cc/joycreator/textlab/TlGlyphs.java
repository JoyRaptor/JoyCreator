package cc.joycreator.textlab;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Letters into distance pictures, and where each letter sits. The twin of
 * {@code tools/textlab-web/tl-glyphs.js}, sum for sum: the glyph is drawn at {@link #SS} times the
 * piece's size with Android's Canvas (the browser's canvas is the same Skia), coverage becomes an
 * exact distance by the same two-pass transform, and the result is averaged down, rows bottom to top.
 */
final class TlGlyphs {

    static final int GLYPH_EM = TlShape.GLYPH_EM;   // pixels per em in a piece
    static final double SPREAD = TlShape.SPREAD;    // em: the field stores no distance beyond this
    static final int SS = TlShape.SS;               // drawn this many times larger, then averaged down

    private final TlGl glw;
    private final TlFonts fonts;
    private final Map<String, TlText.Piece> cache = new HashMap<>();
    private final Map<String, TlText.Piece> tubeCache = new HashMap<>();
    @Nullable JSONObject tubefont;

    TlGlyphs(@NonNull TlGl glw, @NonNull TlFonts fonts) {
        this.glw = glw;
        this.fonts = fonts;
    }

    // ---- the distance transform and points: TlShape (shared with VisLab's Particles) ----------

    /** A distance picture: em, positive inside, rows bottom to top. */
    static final class Pic {
        final float[] d;
        final int w, h;
        /** Its pixels per em: {@link #GLYPH_EM}, or fewer for a joined line too wide for that ({@link TlRuns#pieceEm}). */
        final double em;

        Pic(float[] d, int w, int h, double em) {
            this.d = d;
            this.w = w;
            this.h = h;
            this.em = em;
        }
    }

    /** Coverage (0..255, rows top to bottom, w x h both even) to a distance picture at half that size. */
    @NonNull
    static Pic distanceFromCoverage(@NonNull int[] alpha, int w, int h, double em) {
        return new Pic(TlShape.distanceFromCoverage(alpha, w, h, em), w / SS, h / SS, em);
    }

    // ---- points for the emitter ---------------------------------------------------------------

    /** Outline (with the outward direction), inside, and CORNERS (where a made object catches a glint). */
    @NonNull
    static TlText.Points pointsOf(@NonNull Pic pic) {
        double[][] p = TlShape.pointsOf(pic.d, pic.w, pic.h, 0.6, pic.em);
        return new TlText.Points(p[0], p[1], p[2]);
    }

    /**
     * Where each loop of a letter's outline gets its BREAK (a neon outline is never an endless ring).
     * Returns pairs: distance, and the distance to the nearest break (em).
     */
    @NonNull
    static float[] withBreaks(@NonNull Pic pic) {
        float[] d = pic.d;
        int w = pic.w, h = pic.h;
        double half = 0.75 / pic.em;
        boolean[] seen = new boolean[w * h];
        List<double[]> breaks = new ArrayList<>();
        int[] stack = new int[w * h];
        int[] run = new int[w * h];
        for (int start = 0; start < w * h; start++) {
            if (seen[start] || Math.abs(d[start]) >= half) continue;
            int sp = 0, rn = 0;
            stack[sp++] = start;
            seen[start] = true;
            while (sp > 0) {
                int k = stack[--sp];
                run[rn++] = k;
                int x = k % w, y = k / w;
                for (int j = -1; j <= 1; j++) {
                    for (int i = -1; i <= 1; i++) {
                        int xx = x + i, yy = y + j, kk = yy * w + xx;
                        if (xx < 0 || yy < 0 || xx >= w || yy >= h || seen[kk] || Math.abs(d[kk]) >= half) continue;
                        seen[kk] = true;
                        stack[sp++] = kk;
                    }
                }
            }
            if (rn < 12) continue;
            int lowY = Integer.MAX_VALUE, leftX = Integer.MAX_VALUE;
            double sx = 0;
            int n = 0;
            for (int q = 0; q < rn; q++) lowY = Math.min(lowY, run[q] / w);
            for (int q = 0; q < rn; q++) if (run[q] / w <= lowY + 1) leftX = Math.min(leftX, run[q] % w);
            for (int q = 0; q < rn; q++) {
                int k = run[q];
                if (k / w <= lowY + 1 && k % w < leftX + 0.2 * pic.em) {
                    sx += k % w;
                    n++;
                }
            }
            breaks.add(new double[]{(sx / n + 0.5) / pic.em, (lowY + 0.5) / pic.em});
        }
        float[] out = new float[w * h * 2];
        for (int k = 0; k < w * h; k++) out[k * 2] = d[k];
        TlRuns.nearest(breaks, w, h, pic.em, out);
        return out;
    }

    // ---- measuring and drawing a letter -----------------------------------------------------

    /** The look book's TextMetrics, the parts it reads. */
    static final class Metrics {
        double width, ascent, descent, left, right;
    }

    @NonNull
    private Paint paintFor(@NonNull TlText.Font font) {
        TlFonts.Face f = fonts.face(font.family);
        // a face with one weight is used at that weight (never a faked bold); only a face with widths is asked for one
        return fonts.paint(f, font.weightOr700(), font.widthOr100(), GLYPH_EM * SS);
    }

    private final Map<String, Paint> paints = new HashMap<>();

    @NonNull
    private Paint paint(@NonNull TlText.Font font) {
        String k = font.key();
        Paint p = paints.get(k);
        if (p == null) {
            p = paintFor(font);
            paints.put(k, p);
        }
        return p;
    }

    private final Map<String, Paint> bigPaints = new HashMap<>();

    @NonNull
    private Paint big(@NonNull TlText.Font font) {
        String k = font.key();
        Paint p = bigPaints.get(k);
        if (p == null) {
            p = new Paint(paint(font));
            p.setTextSize(GLYPH_EM * SS * 64f);
            bigPaints.put(k, p);
        }
        return p;
    }

    /** How far the pen moves over {@code s}: {@link #measure}'s width, without the work of its outline. */
    private double advance(@NonNull TlText.Font font, @NonNull String s) {
        return s.isEmpty() ? 0 : big(font).measureText(s) / 64.0;
    }

    @NonNull
    Metrics measure(@NonNull TlText.Font font, @NonNull String s) {
        Paint p = paint(font);
        Metrics m = new Metrics();
        // Android rounds an advance to whole pixels; the look book keeps fractions. Measured 64 times
        // larger and scaled back, the rounding is gone to within 1/128 px.
        m.width = big(font).measureText(s) / 64.0;
        if (!s.isEmpty()) {
            Path path = new Path();
            p.getTextPath(s, 0, s.length(), 0, 0, path);
            RectF b = new RectF();
            path.computeBounds(b, true);
            if (!b.isEmpty()) {
                // The browser's ink box (TextMetrics.actualBoundingBox*) is the glyph's box at Skia's
                // canonical path size, 64 px, rounded OUT to whole pixels, then scaled up: every number it
                // gives at 416 px is a multiple of 6.5. The look book cuts each letter's cell from that box,
                // so the phone must cut the same box, or every distance picture is a pixel or two off.
                // (a hair of slack so a flat baseline at exactly 0 is not pushed out by float noise)
                double k = 64.0 / (GLYPH_EM * SS), e = 1e-3;
                m.ascent = -Math.floor(b.top * k + e) / k;
                m.descent = Math.ceil(b.bottom * k - e) / k;
                m.left = -Math.floor(b.left * k + e) / k;
                m.right = Math.ceil(b.right * k - e) / k;
            }
        }
        return m;
    }

    /** One letter (or a joined line) as a piece (cached; null = nothing to see). Its cell is its ink plus the spread all round. */
    @Nullable
    TlText.Piece piece(@NonNull String ch, @NonNull TlText.Font font) {
        String key = ch + "|" + font.key();
        if (cache.containsKey(key)) return cache.get(key);
        Metrics m = measure(font, ch);
        boolean outline = m.right + m.left > 0;
        if (!outline && TlRuns.blank(ch)) {
            cache.put(key, null);   // a space
            return null;
        }
        // an emoji is a coloured picture, not an outline: it is drawn, and its silhouette dressed in the look
        boolean emoji = !outline || hasEmoji(ch, font);
        double full = GLYPH_EM * SS;
        if (emoji) {
            m.left = Math.max(m.left, 0);
            m.right = Math.max(m.right, m.width);
            m.ascent = Math.max(m.ascent, 1.15 * full);
            m.descent = Math.max(m.descent, 0.4 * full);
        }
        double tall = m.ascent + m.descent, wide = m.left + m.right + Math.abs(font.slant) * tall;
        double em = TlRuns.pieceEm(Math.max(wide, tall) / full + 2 * SPREAD + 0.03);
        while (true) {
            try {
                TlText.Piece p = draw(ch, font, m, em, emoji, !outline);
                cache.put(key, p);
                return p;
            } catch (OutOfMemoryError e) {
                if (em < 26) throw e;
                em /= 2;   // half as fine takes a quarter of the memory
            }
        }
    }

    /** True when {@code s} has outlines and an emoji in it (a joined line): the emoji has to be drawn as a picture too. */
    private boolean hasEmoji(@NonNull String s, @NonNull TlText.Font font) {
        if (!TlRuns.mayBeEmoji(s)) return false;
        for (String c : TlRuns.clusters(s)) {
            if (!TlRuns.mayBeEmoji(c) || TlRuns.blank(c)) continue;
            Metrics m = measure(font, c);
            if (m.right + m.left <= 0) return true;
        }
        return false;
    }

    /** Draw a piece at {@code em} distance pixels to the em; null when nothing of it can be seen. {@code alone}: an emoji by itself. */
    @Nullable
    private TlText.Piece draw(@NonNull String ch, @NonNull TlText.Font font, @NonNull Metrics m, double em, boolean emoji,
                              boolean alone) {
        double px = em * SS, k = em / GLYPH_EM;
        double slant = font.slant;
        int pad = (int) Math.ceil(SPREAD * px) + 2;
        int asc = (int) Math.ceil(m.ascent * k) + 1, desc = (int) Math.ceil(m.descent * k) + 1;
        int left = (int) Math.ceil(m.left * k + slant * desc) + 1, right = (int) Math.ceil(m.right * k + slant * asc) + 1;
        int w = left + right + 2 * pad, h = asc + desc + 2 * pad;
        w += w % SS;
        h += h % SS;
        Bitmap bmp = Bitmap.createBitmap(w, h, emoji ? Bitmap.Config.ARGB_8888 : Bitmap.Config.ALPHA_8);
        Canvas cv = new Canvas(bmp);
        int ox = pad + left, by = pad + asc;
        Matrix mx = new Matrix();
        mx.setValues(new float[]{1, (float) -slant, (float) (slant * by), 0, 1, 0, 0, 0, 1});
        cv.setMatrix(mx);
        // The TRUE outline. Chrome on Android snaps a big letter's outline to the 64 px grid it builds it at
        // (a T's top at 286.0 px where the font says 285.8), which no Android call reproduces; drawing it as a
        // path instead of text was tried and gives the same pixels. Effect: faint speckle in fine bevel detail
        // on straight horizontal edges (dark-steel mean 0.62 of 255), nothing else.
        Paint pen = paint(font);
        if (em != GLYPH_EM || emoji) {
            pen = new Paint(pen);
            pen.setTextSize((float) px);
            if (emoji) pen.setColor(android.graphics.Color.BLACK);
        }
        cv.drawText(ch, ox, by, pen);
        int[] alpha = new int[w * h];
        if (emoji) {
            bmp.getPixels(alpha, 0, w, 0, 0, w, h);
            if (alone) alpha = TlRuns.emojiCoverage(alpha);
            else {
                // the same line again in the other colour: what stays the same is an emoji, whatever its colours
                int[] white = new int[w * h];
                pen = new Paint(pen);
                pen.setColor(android.graphics.Color.WHITE);
                bmp.eraseColor(0);
                cv.drawText(ch, ox, by, pen);
                bmp.getPixels(white, 0, w, 0, 0, w, h);
                alpha = TlRuns.lineCoverage(alpha, white, w);
            }
            boolean any = false;
            for (int i = 0; i < alpha.length && !any; i++) any = alpha[i] > 127;
            if (!any) {
                bmp.recycle();
                return null;
            }
        } else {
            ByteBuffer buf = ByteBuffer.allocate(bmp.getRowBytes() * h);
            bmp.copyPixelsToBuffer(buf);
            int stride = bmp.getRowBytes();
            byte[] raw = buf.array();
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) alpha[y * w + x] = raw[y * stride + x] & 255;
        }
        bmp.recycle();
        Pic pic = distanceFromCoverage(alpha, w, h, em);
        TlText.Piece p = new TlText.Piece();
        p.tex = glw.pairTexture(pic.w, pic.h, withBreaks(pic));
        p.cellW = pic.w / em;
        p.cellH = pic.h / em;
        p.originX = ox / px;
        p.originY = (h - by) / px;
        p.points = pointsOf(pic);
        p.pic = pic;   // kept: rivets are placed from it
        return p;
    }

    /**
     * TX-k: the person's drawing as one piece, its marks as tall as the font's capitals (null when it has none).
     * Not cached: the renderer keeps it and frees its texture ({@link TlGl#deleteTexture}) when it changes.
     *
     * @param cov the drawing's coverage ({@link TlInk#coverage}), rows top to bottom
     */
    @Nullable
    TlText.Piece inkPiece(@NonNull int[] cov, int w, int h, @NonNull TlText.Font font) {
        int px = GLYPH_EM * SS;
        double cap = measure(font, "H").ascent / px;
        int pad = (int) Math.ceil(SPREAD * px) + 2;
        TlInk.Fit f = TlInk.fit(cov, w, h, (int) Math.round(cap * px), pad);
        if (f == null) return null;
        Pic pic = distanceFromCoverage(f.alpha, f.w, f.h, GLYPH_EM);
        TlText.Piece p = new TlText.Piece();
        p.tex = glw.pairTexture(pic.w, pic.h, withBreaks(pic));
        p.cellW = (double) pic.w / GLYPH_EM;
        p.cellH = (double) pic.h / GLYPH_EM;
        p.originX = (double) f.pad / px;
        p.originY = (double) (f.h - f.pad - f.inkH) / px;     // its baseline is the bottom of the marks
        // drawn marks can have hard edges: the wider band pictures use (TlShape)
        double[][] pts = TlShape.pointsOf(pic.d, pic.w, pic.h, 0.8);
        p.points = new TlText.Points(pts[0], pts[1], pts[2]);
        p.pic = pic;
        return p;
    }

    /** TX-k: a drawing's piece laid out alone in the field, with the look's margins round it. */
    @NonNull
    TlText.Layout layoutInk(@NonNull TlText.Piece p, @NonNull TlText.Font font, @NonNull double[] margin) {
        int px = GLYPH_EM * SS;
        double cap = measure(font, "H").ascent / px;
        double inkW = Math.max(p.cellW - 2 * p.originX, 0.05);
        double ml = margin[0], mt = margin[1], mr = margin[2], mb = margin[3];
        TlText.Layout lay = new TlText.Layout();
        lay.fieldW = inkW + ml + mr;
        lay.fieldH = cap + mt + mb;
        lay.cap = cap;
        TlText.Letter l = new TlText.Letter();
        l.ch = "ink";
        l.piece = p;
        l.baseline = mb;
        l.cap = cap;
        l.x = ml - p.originX;
        l.y = mb - p.originY;
        l.pivotX = ml + inkW / 2;
        l.pivotY = mb + cap / 2;
        l.index = 0;
        l.count = 1;
        lay.letters.add(l);
        return lay;
    }

    /** Code points of a string, each as its own string (the look book's {@code Array.from}). */
    @NonNull
    static List<String> chars(@NonNull String s) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            int n = Character.charCount(cp);
            out.add(s.substring(i, i + n));
            i += n;
        }
        return out;
    }

    /** Where every letter sits, em, in a field with room round the words. margin = left, top, right, bottom. */
    @NonNull
    TlText.Layout layout(@NonNull String text, @NonNull TlText.Font font, @NonNull double[] margin) {
        if ("tube".equals(font.family) && tubefont != null && !TlTubes.strange(tubefont, text)) {
            return TlTubes.layout(glw, tubefont, tubeCache, text, font, margin);
        }
        int px = GLYPH_EM * SS;
        String[] lines = (font.caps ? text.toUpperCase(java.util.Locale.ROOT) : text).split("\n", -1);
        double cap = measure(font, "H").ascent / px;
        double pitch = cap + (Double.isNaN(font.leading) ? 0.42 : font.leading);
        double track = Double.isNaN(font.tracking) ? 0 : font.tracking;
        List<List<String>> rowChars = new ArrayList<>();
        List<double[]> rowXs = new ArrayList<>();
        double[] widths = new double[lines.length];
        double boxW = 0.5;
        for (int li = 0; li < lines.length; li++) {
            // P043 weld: the whole line is one piece, so a script face's joined letters stay joined
            List<String> cs = font.weld && !lines[li].isEmpty() ? Collections.singletonList(lines[li]) : TlRuns.of(lines[li]);
            double[] xs = new double[cs.size()];
            StringBuilder acc = new StringBuilder();
            for (int i = 0; i < cs.size(); i++) {
                xs[i] = advance(font, acc.toString()) / px + track * i;
                acc.append(cs.get(i));
            }
            widths[li] = advance(font, acc.toString()) / px + track * Math.max(cs.size() - 1, 0);
            boxW = Math.max(boxW, widths[li]);
            rowChars.add(cs);
            rowXs.add(xs);
        }
        double boxH = cap + (lines.length - 1) * pitch;
        double ml = margin[0], mt = margin[1], mr = margin[2], mb = margin[3];
        TlText.Layout lay = new TlText.Layout();
        lay.fieldW = boxW + ml + mr;
        lay.fieldH = boxH + mt + mb;
        lay.cap = cap;
        for (int li = 0; li < lines.length; li++) {
            double baseline = mb + (lines.length - 1 - li) * pitch;
            double x0 = ml + (boxW - widths[li]) / 2;
            List<String> cs = rowChars.get(li);
            for (int i = 0; i < cs.size(); i++) {
                TlText.Piece piece = piece(cs.get(i), font);
                if (piece == null) {
                    if (!TlRuns.blank(cs.get(i))) lay.missed++;
                    continue;
                }
                double penX = x0 + rowXs.get(li)[i];
                TlText.Letter l = new TlText.Letter();
                l.ch = cs.get(i);
                l.piece = piece;
                l.baseline = baseline;
                l.cap = cap;
                l.x = penX - piece.originX;
                l.y = baseline - piece.originY;
                l.pivotX = penX + (piece.cellW - 2 * piece.originX) / 2;
                l.pivotY = baseline + cap / 2;
                lay.letters.add(l);
            }
        }
        for (int i = 0; i < lay.letters.size(); i++) {
            lay.letters.get(i).index = i;
            lay.letters.get(i).count = lay.letters.size();
        }
        return lay;
    }

    /** The emitter's points, and how many of the ordered list (the rivets) are real. */
    static final class Emit {
        static final int W = 64, H = 256;
        final float[] data;
        /** Per point (same layout): its letter's index, the letter count, the letter's pivot x, y; index -1 = none (W1-P044). */
        final float[] owner;
        final int rivets;

        Emit(float[] data, float[] owner, int rivets) {
            this.data = data;
            this.owner = owner;
            this.rivets = rivets;
        }
    }

    private static void own(float[] owner, int o, @Nullable TlText.Letter l) {
        owner[o] = l != null ? l.index : -1;
        owner[o + 1] = l != null ? l.count : 1;
        owner[o + 2] = l != null ? (float) l.pivotX : 0;
        owner[o + 3] = l != null ? (float) l.pivotY : 0;
    }

    /**
     * The emitter's point list for a laid-out line of letters: 64 x 256 points. Rows 0..63 lie on the
     * outline, 64..127 inside, 128..191 on corners, 192..255 an ORDERED list (the rivets, if any; unused
     * entries x = -99). Each point: x, y (field em), outward x, y.
     *
     * @param rivets per letter (same order as {@code letters}), or null for none
     */
    @NonNull
    static Emit emitterPoints(@NonNull List<TlText.Letter> letters, @Nullable List<List<double[]>> rivets) {
        int W = Emit.W, H = Emit.H;
        float[] out = new float[W * H * 4], owner = new float[W * H * 4];
        int[] seed = {0x9e3779b9};
        for (int which = 0; which < 3; which++) {
            int row0 = which * 64;
            int[] sizes = new int[letters.size()];
            int total = 0;
            for (int i = 0; i < sizes.length; i++) {
                sizes[i] = letters.get(i).piece.points.of(which).length / 4;
                total += sizes[i];
            }
            for (int i = 0; i < W * 64; i++) {
                int o = (row0 * W + i) * 4;
                if (total == 0) {
                    out[o] = -99;
                    out[o + 1] = -99;
                    out[o + 3] = 1;
                    own(owner, o, null);
                    continue;
                }
                double pick = rnd(seed) * total;
                int li = 0;
                while (li < sizes.length - 1 && pick >= sizes[li]) {
                    pick -= sizes[li];
                    li++;
                }
                TlText.Letter l = letters.get(li);
                double[] pts = l.piece.points.of(which);
                int k = Math.min((int) Math.floor(pick), sizes[li] - 1) * 4;
                out[o] = (float) (l.x + pts[k]);
                out[o + 1] = (float) (l.y + pts[k + 1]);
                out[o + 2] = (float) pts[k + 2];
                out[o + 3] = (float) pts[k + 3];
                own(owner, o, l);
            }
        }
        int count = 0;
        for (int i = 0; i < W * 64; i++) {
            int o = (192 * W + i) * 4;
            out[o] = -99;
            out[o + 1] = -99;
            out[o + 3] = 1;
            own(owner, o, null);
        }
        if (rivets != null) {
            outer:
            for (int li = 0; li < rivets.size(); li++) {
                for (double[] r : rivets.get(li)) {
                    if (count >= W * 64) break outer;
                    int o = (192 * W + count++) * 4;
                    out[o] = (float) (letters.get(li).x + r[0]);
                    out[o + 1] = (float) (letters.get(li).y + r[1]);
                    out[o + 2] = 0;
                    out[o + 3] = 1;
                    own(owner, o, letters.get(li));
                }
            }
        }
        return new Emit(out, owner, count);
    }

    /** mulberry32, exactly as the look book rolls it. */
    private static double rnd(int[] seed) {
        seed[0] = seed[0] + 0x6d2b79f5;
        int s = seed[0];
        int t = (s ^ (s >>> 15)) * (1 | s);
        t = (t + ((t ^ (t >>> 7)) * (61 | t))) ^ t;
        return ((t ^ (t >>> 14)) & 0xffffffffL) / 4294967296.0;
    }

    void release() {
        for (TlText.Piece p : cache.values()) if (p != null) TlGl.deleteTexture(p.tex);
        for (TlText.Piece p : tubeCache.values()) if (p != null) TlGl.deleteTexture(p.tex);
        cache.clear();
        tubeCache.clear();
    }
}
