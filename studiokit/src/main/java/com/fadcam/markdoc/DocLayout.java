package com.fadcam.markdoc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * DOC-1a: blocks laid out at a width into line boxes, top to bottom, with y offsets the drawer paints and the scroll math reads.
 * Words wrap greedily; a word wider than the column breaks by character; a kept line break ({@code \n} in a span) always breaks.
 * Tables take their natural column widths when they fit, else every column keeps at least its widest word and the rest of the
 * width is shared in proportion to what each column would like; cells wrap and a row is as tall as its tallest cell.
 * Same blocks, width, style and measurer give the same boxes, every time. Pure Java.
 */
public final class DocLayout {

    public enum LineKind { TEXT, CODE, RULE, TABLE_ROW, PICTURE,
        /** A strip of a page that is a picture already (a saved web page): {@link Line#block} says which. */
        STRIP }

    /** How big a picture is, in its own px ({width, height}); null when it is not there (its words show instead). */
    public interface Pictures {
        float[] size(String src);
    }

    /** One piece of text at an x (and a dy inside its line, for table cells that wrap), in one font with one span's marks. */
    public static final class Run {
        public final float x, dy;
        public final String text;
        public final TextMeasurer.Font font;
        public final Span span;
        /** Drawn right to left (Hebrew, Arabic). A line's runs stay in reading order; {@link #x} says where each stands. */
        public final boolean rtl;

        Run(float x, float dy, String text, TextMeasurer.Font font, Span span) {
            this(x, dy, text, font, span, false);
        }

        Run(float x, float dy, String text, TextMeasurer.Font font, Span span, boolean rtl) {
            this.rtl = rtl;
            this.x = x;
            this.dy = dy;
            this.text = text;
            this.font = font;
            this.span = span;
        }
    }

    /** One line box. */
    public static final class Line {
        public final LineKind kind;
        public final int block;
        public float y, h;
        /** Where the line's content starts (after indent), in px from the page's left edge. */
        public float x;
        public final List<Run> runs = new ArrayList<>();
        /** Where the line's room ends. A right-to-left line (Hebrew, Arabic) begins here: its marker and quote bars stand right of it. */
        public float end;
        public boolean rtl;
        /** A list marker ("•", "3.", a task box "☐" / "☑") drawn left of {@link #x} (right of {@link #end} when {@link #rtl}), or null. */
        public String marker;
        /** Quote depth (bars drawn before the text), 0 for none. */
        public int quote;
        /** Table rows: column left edges and the right edge (n+1 values); whether this is the header row. */
        public float[] cols;
        public boolean header;
        /** The left and right edges the line's block was given (a callout's are inside its box). */
        public float left, right;
        /** The edges a quote's bars stand at: the block's own, before the quote moved its words in. */
        public float barLeft, barRight;
        /** A callout inside quotes: how many bars run beside its box, and the page's edges they stand at. */
        public int outside;
        public float outLeft, outRight;
        public boolean outRtl;
        /** Inside a callout: its type and box number; whether this is its title. */
        public String callout;
        public int box;
        public boolean calloutTitle;
        /** A picture: its source as written and the width it is drawn at (its height is {@link #h}). */
        public String src;
        public float w;
        /** First line of its block (block decorations such as a code box start here). */
        public boolean first;

        Line(LineKind kind, int block) {
            this.kind = kind;
            this.block = block;
        }
    }

    /** A heading's place, for "jump to heading" and the Outline tab. */
    public static final class Heading {
        public final int block, level;
        public final String text;
        public final float y;

        Heading(int block, int level, String text, float y) {
            this.block = block;
            this.level = level;
            this.text = text;
            this.y = y;
        }
    }

    public final float width;
    public final List<Line> lines;
    public final List<Heading> headings;
    public final float height;

    private DocLayout(float width, List<Line> lines, List<Heading> headings, float height) {
        this.width = width;
        this.lines = Collections.unmodifiableList(lines);
        this.headings = Collections.unmodifiableList(headings);
        this.height = height;
    }

    /**
     * A page that is a picture already, cut into strips {@code strip} tall: scrolled, glided and drawn as any other. Its
     * headings, top to bottom: {@code levels}, {@code titles} and where each stands ({@code ys}).
     */
    public static DocLayout ofStrips(float width, float height, float strip, int[] levels, String[] titles, float[] ys) {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i * strip < height; i++) {
            Line l = new Line(LineKind.STRIP, i);
            l.y = i * strip;
            l.h = Math.min(strip, height - l.y);
            l.w = l.right = l.end = width;
            l.first = true;
            lines.add(l);
        }
        List<Heading> heads = new ArrayList<>();
        for (int i = 0; i < titles.length; i++) heads.add(new Heading(lines.size() + i, levels[i], titles[i], ys[i]));
        return new DocLayout(width, lines, heads, height);
    }

    public static DocLayout of(List<Block> blocks, float width, DocStyle st, TextMeasurer m) {
        return of(blocks, width, st, m, null);
    }

    public static DocLayout of(List<Block> blocks, float width, DocStyle st, TextMeasurer m, Pictures pictures) {
        List<Line> out = new ArrayList<>();
        List<Heading> heads = new ArrayList<>();
        float edge = blocks.isEmpty() ? 0 : st.margin * 0.75f;                          // room above the first line and below the last
        float y = edge;
        float pageLeft = st.margin, pageRight = Math.max(st.margin + 1, width - st.margin);
        boolean boxRtl = false;
        for (int bi = 0; bi < blocks.size(); bi++) {
            Block b = blocks.get(bi);
            boolean boxed = b.box > 0;
            int outside = b.outside > 0 ? quoteDepth(b.outside, pageRight - pageLeft, st) : 0;
            if (boxed && (bi == 0 || blocks.get(bi - 1).box != b.box)) boxRtl = startsRtl(b.spans);
            float out0 = Math.min(st.quoteIndent * outside, (pageRight - pageLeft) / 2f);
            float left = pageLeft + (boxRtl ? 0 : out0) + (boxed ? st.codePad * 1.4f : 0);
            float right = Math.max(left + 1, pageRight - (boxRtl ? out0 : 0) - (boxed ? st.codePad : 0));
            float barLeft = left, barRight = right;
            int within = 0;
            if (b.within > 0) {                                                                  // a list, a table, a title in a quote
                within = quoteDepth(b.within, right - left, st);
                float in = Math.min(st.quoteIndent * within, (right - left) / 2f);
                if (startsRtl(b.spans)) right -= in;
                else left += in;
            }
            if (boxed && (bi == 0 || blocks.get(bi - 1).box != b.box)) y += st.codePad;
            if (b.kind == Block.Kind.HEADING && bi > 0) y += st.base * st.headingGapAbove;
            int start = out.size();
            switch (b.kind) {
                case HEADING: {
                    heads.add(new Heading(bi, b.level, b.text().replace('\n', ' '), y));
                    y = flow(out, bi, b.spans, left, right, y, m, sp -> st.heading(b.level, sp), null, 0);
                    break;
                }
                case PARAGRAPH:
                    y = flow(out, bi, b.spans, left, right, y, m, st::body, null, 0);
                    break;
                case QUOTE: {
                    int deep = quoteDepth(b.level, right - left, st);
                    float in = Math.min(st.quoteIndent * deep, (right - left) / 2f);
                    boolean rtl = startsRtl(b.spans);
                    y = flow(out, bi, b.spans, rtl ? left : left + in, rtl ? right - in : right, y, m, sp -> st.body(new Span("", sp != null && sp.bold, true, sp != null && sp.code,
                            sp != null && sp.strike, sp == null ? null : sp.link, false)), null, deep);
                    break;
                }
                case BULLET_ITEM:
                case ORDERED_ITEM: {
                    float in = Math.min(st.listIndent * (b.level + 1), (right - left) / 2f);
                    boolean rtl = startsRtl(b.spans);
                    String marker = b.checked != null ? (b.checked ? "☑" : "☐")
                            : b.kind == Block.Kind.ORDERED_ITEM ? (rtl ? "." + b.number : b.number + ".") : (b.level % 2 == 0 ? "•" : "◦");
                    List<Span> spans = b.spans.isEmpty() ? Collections.singletonList(Span.plain(" ")) : b.spans;
                    y = flow(out, bi, spans, rtl ? left : left + in, rtl ? right - in : right, y, m, st::body, marker, 0);
                    break;
                }
                case CODE: {
                    TextMeasurer.Font f = st.codeBlock();
                    float lh = m.lineHeight(f);
                    y += st.codePad;
                    List<String> ls = b.lines.isEmpty() ? Collections.singletonList("") : b.lines;
                    for (String l : ls) {
                        for (String piece : breakChars(l, f, right - left - 2 * st.codePad, m)) {   // code wraps by character, never by word
                            Line line = new Line(LineKind.CODE, bi);
                            line.y = y;
                            line.h = lh;
                            line.x = left + st.codePad;
                            line.runs.add(new Run(line.x, 0, piece, f, new Span(piece, false, false, true, false, null, false)));
                            out.add(line);
                            y += lh;
                        }
                    }
                    y += st.codePad;
                    break;
                }
                case RULE: {
                    Line line = new Line(LineKind.RULE, bi);
                    line.y = y;
                    line.h = st.rule;
                    line.x = left;
                    out.add(line);
                    y += st.rule;
                    break;
                }
                case PICTURE: {
                    float[] size = pictures == null ? null : pictures.size(b.src);
                    if (size == null || size[0] <= 0 || size[1] <= 0) {                    // not there: its words, as a link would show
                        y = flow(out, bi, b.spans, left, right, y, m, st::body, null, 0);
                        break;
                    }
                    float room = right - left;
                    float w = b.askedWidth > 0 ? b.askedWidth * st.base / 16f : Math.max(size[0], room);
                    w = Math.min(w, room);
                    float h = w * size[1] / size[0], tallest = width * 1.25f;                 // a tall picture never fills a whole screen
                    if (h > tallest) { w *= tallest / h; h = tallest; }
                    Line line = new Line(LineKind.PICTURE, bi);
                    line.y = y;
                    line.h = h;
                    line.w = w;
                    line.x = left + (room - w) / 2f;
                    line.src = b.src;
                    out.add(line);
                    y += h;
                    break;
                }
                case TABLE:
                    y = table(out, bi, b, left, right, y, st, m);
                    break;
            }
            if (out.size() > start) out.get(start).first = true;
            for (int k = start; k < out.size(); k++) {
                Line l = out.get(k);
                l.left = left;
                l.right = right;
                l.barLeft = barLeft;
                l.barRight = barRight;
                if (within > 0) l.quote = within;
                l.outside = outside;
                l.outLeft = pageLeft;
                l.outRight = pageRight;
                l.outRtl = boxRtl;
                l.callout = b.callout;
                l.box = b.box;
                l.calloutTitle = b.calloutTitle;
            }
            if (boxed && (bi + 1 == blocks.size() || blocks.get(bi + 1).box != b.box)) y += st.codePad;
            y += st.base * st.blockGap;
        }
        if (!blocks.isEmpty()) y += edge - st.base * st.blockGap;                             // no gap after the last block
        return new DocLayout(width, out, heads, Math.max(0, y));
    }

    /** How deep a quote is drawn: its words keep most of the page. */
    private static int quoteDepth(int level, float room, DocStyle st) {
        return Math.max(1, Math.min(level, (int) (room * 0.4f / Math.max(1f, st.quoteIndent))));
    }

    interface FontOf {
        TextMeasurer.Font of(Span sp);
    }

    /** Wrap spans into lines between x0 and x1 from y; returns the y under the last line. */
    private static float flow(List<Line> out, int bi, List<Span> spans, float x0, float x1, float y, TextMeasurer m,
                              FontOf fonts, String marker, int quote) {
        float width = Math.max(1, x1 - x0);
        List<Line> mine = new ArrayList<>();
        Line line = newLine(bi, x0, marker, quote);
        float x = 0, tallest = 0;
        for (Span sp : spans) {
            TextMeasurer.Font f = fonts.of(sp);
            float lh = m.lineHeight(f);
            for (String tok : tokens(sp.text)) {
                if (tok.equals("\n")) {                                                   // a kept break
                    line.h = Math.max(tallest, lh);
                    mine.add(line);
                    line = newLine(bi, x0, null, quote);
                    x = 0;
                    tallest = 0;
                    continue;
                }
                boolean space = tok.trim().isEmpty();
                if (space && x == 0) continue;                                            // no space at a line's start
                float w = m.width(tok, f);
                if (!space && x + w > width && x > 0) {                                   // wrap before this word
                    line.h = Math.max(tallest, lh);
                    trimTrailingSpace(line, m);
                    mine.add(line);
                    line = newLine(bi, x0, null, quote);
                    x = 0;
                    tallest = 0;
                }
                if (!space && w > width) {                                                // one word wider than the column
                    List<String> parts = breakChars(tok, f, width - x, m);
                    for (int k = 0; k < parts.size(); k++) {
                        if (k > 0) {
                            line.h = Math.max(tallest, lh);
                            mine.add(line);
                            line = newLine(bi, x0, null, quote);
                            x = 0;
                            tallest = 0;
                        }
                        String part = parts.get(k);
                        line.runs.add(new Run(x0 + x, 0, part, f, sp));
                        x += m.width(part, f);
                        tallest = Math.max(tallest, lh);
                    }
                    continue;
                }
                line.runs.add(new Run(x0 + x, 0, tok, f, sp));
                x += w;
                tallest = Math.max(tallest, lh);
            }
        }
        if (!line.runs.isEmpty() || mine.isEmpty()) {
            line.h = tallest > 0 ? tallest : m.lineHeight(fonts.of(null));
            trimTrailingSpace(line, m);
            mine.add(line);
        }
        boolean rtl = startsRtl(spans);
        for (Line l : mine) {
            l.rtl = rtl;
            l.end = x1;
            readingOrder(l, x0, x1, rtl, m);
            l.y = y;
            y += l.h;
            out.add(l);
        }
        return y;
    }

    /** A paragraph runs right to left when its first letter does (as a browser's and Obsidian's "auto"). */
    static boolean startsRtl(List<Span> spans) {
        for (Span sp : spans) {
            for (int i = 0; i < sp.text.length(); ) {
                int cp = sp.text.codePointAt(i);
                byte d = Character.getDirectionality(cp);
                if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
                if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
                i += Character.charCount(cp);
            }
        }
        return false;
    }

    /**
     * Hebrew inside English (or the other way round) stands in its own direction: words were laid left to right one after
     * another, which put a Hebrew sentence's words in the wrong order (12-23). The runs stay in reading order; only their
     * places change. A line with no right-to-left letters is untouched.
     */
    private static void readingOrder(Line line, float x0, float x1, boolean base, TextMeasurer m) {
        StringBuilder sb = new StringBuilder();
        for (Run r : line.runs) sb.append(r.text);
        char[] all = sb.toString().toCharArray();
        if (all.length == 0 || (!base && !java.text.Bidi.requiresBidi(all, 0, all.length))) return;
        java.text.Bidi bidi = new java.text.Bidi(sb.toString(), base ? java.text.Bidi.DIRECTION_RIGHT_TO_LEFT : java.text.Bidi.DIRECTION_LEFT_TO_RIGHT);
        List<Run> pieces = new ArrayList<>();
        List<Integer> levels = new ArrayList<>();
        int at = 0;
        for (Run r : line.runs) {
            int from = 0;
            while (from < r.text.length()) {
                int level = bidi.getLevelAt(at + from), to = from + 1;
                while (to < r.text.length() && bidi.getLevelAt(at + to) == level) to++;
                pieces.add(new Run(0, r.dy, r.text.substring(from, to), r.font, r.span, (level & 1) == 1));
                levels.add(level);
                from = to;
            }
            at += r.text.length();
        }
        int n = pieces.size();
        byte[] lv = new byte[n];
        Object[] order = new Object[n];
        float[] w = new float[n];
        float total = 0;
        for (int i = 0; i < n; i++) {
            lv[i] = (byte) (int) levels.get(i);
            order[i] = i;
            w[i] = m.width(pieces.get(i).text, pieces.get(i).font);
            total += w[i];
        }
        java.text.Bidi.reorderVisually(lv, 0, order, 0, n);
        float x = base ? Math.max(x0, x1 - total) : x0;
        for (Object o : order) {
            int i = (Integer) o;
            Run p = pieces.get(i);
            pieces.set(i, new Run(x, p.dy, p.text, p.font, p.span, p.rtl));
            x += w[i];
        }
        line.runs.clear();
        line.runs.addAll(pieces);
    }

    private static Line newLine(int bi, float x0, String marker, int quote) {
        Line l = new Line(LineKind.TEXT, bi);
        l.x = x0;
        l.marker = marker;
        l.quote = quote;
        return l;
    }

    private static void trimTrailingSpace(Line line, TextMeasurer m) {
        while (!line.runs.isEmpty() && line.runs.get(line.runs.size() - 1).text.trim().isEmpty()) line.runs.remove(line.runs.size() - 1);
    }

    /** Words and the spaces between them, and "\n" for each kept break. */
    static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        Boolean inSpace = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') {
                if (cur.length() > 0) out.add(cur.toString());
                cur.setLength(0);
                out.add("\n");
                inSpace = null;
                continue;
            }
            boolean sp = c == ' ';
            if (inSpace != null && sp != inSpace) {
                out.add(inSpace && cur.length() == 1 ? " " : cur.toString());           // one space, shared: half a book's pieces are it
                cur.setLength(0);
            }
            cur.append(c);
            inSpace = sp;
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /** Break a string into pieces no wider than {@code first} for the first piece; a piece always holds at least one character. */
    static List<String> breakChars(String s, TextMeasurer.Font f, float max, TextMeasurer m) {
        List<String> out = new ArrayList<>();
        if (s.isEmpty()) { out.add(""); return out; }
        int start = 0;
        while (start < s.length()) {
            int end = letterEnd(s, start);
            while (end < s.length()) {
                int next = letterEnd(s, end);
                if (m.width(s.substring(start, next), f) > Math.max(1, max)) break;
                end = next;
            }
            out.add(s.substring(start, end));
            start = end;
        }
        return out;
    }

    /** The end of the letter at {@code i}: its accents, vowel points and second half belong to it. */
    private static int letterEnd(String s, int i) {
        int e = i + Character.charCount(s.codePointAt(i));
        while (e < s.length()) {
            int cp = s.codePointAt(e), t = Character.getType(cp);
            if (t != Character.NON_SPACING_MARK && t != Character.ENCLOSING_MARK && t != Character.COMBINING_SPACING_MARK && cp != 0x200D) break;
            e += Character.charCount(cp);
        }
        return e;
    }

    private static float table(List<Line> out, int bi, Block b, float left, float right, float y, DocStyle st, TextMeasurer m) {
        int n = b.header.size();
        if (n == 0) return y;
        float avail = right - left, pad = Math.min(st.cellPad, avail / n * 0.15f);
        List<List<List<Span>>> all = new ArrayList<>();
        all.add(b.header);
        all.addAll(b.rows);
        float[] natural = new float[n], least = new float[n];
        needs(all, natural, least, pad, 1f, st, m);
        float need = sum(least), edge = 2 * pad + HAIR;                                      // the edges keep their size, the letters give way
        final float k = need <= avail ? 1f : Math.max(SMALLEST_TABLE, (avail - n * edge) / (need - n * edge));       // too many columns: smaller letters before broken words
        if (k < 1f) needs(all, natural, least, pad, k, st, m);
        float[] cw = new float[n];
        float sumNat = sum(natural), sumLeast = sum(least);
        if (sumNat <= avail) {
            System.arraycopy(natural, 0, cw, 0, n);
        } else if (sumLeast >= avail) {                                                  // even the widest words do not fit: the wide columns give way
            float room = avail;
            int left0 = n;
            boolean[] done = new boolean[n];
            for (boolean more = true; more; ) {
                more = false;
                float fair = left0 == 0 ? 0 : room / left0;
                for (int c = 0; c < n; c++) {
                    if (done[c] || least[c] > fair) continue;
                    cw[c] = least[c];
                    room -= least[c];
                    left0--;
                    done[c] = more = true;
                }
            }
            for (int c = 0; c < n; c++) if (!done[c]) cw[c] = room / left0;
        } else {
            float spare = avail - sumLeast, want = sumNat - sumLeast;
            for (int c = 0; c < n; c++) cw[c] = least[c] + (want <= 0 ? 0 : spare * (natural[c] - least[c]) / want);
        }
        float[] cols = new float[n + 1];
        cols[0] = left;
        for (int c = 0; c < n; c++) cols[c + 1] = cols[c] + cw[c];
        for (int r = 0; r < all.size(); r++) {
            Line row = new Line(LineKind.TABLE_ROW, bi);
            row.x = left;
            row.cols = cols;
            row.header = r == 0;
            float rowH = 0;
            for (int c = 0; c < n; c++) {
                final boolean head = r == 0;
                List<Line> cellLines = new ArrayList<>();
                flow(cellLines, bi, all.get(r).get(c), cols[c] + pad, cols[c + 1] - pad, 0, m,
                        sp -> cellFont(st, sp, head, k), null, 0);
                float cellH = 0;
                Block.Align al = c < b.align.size() ? b.align.get(c) : Block.Align.LEFT;
                for (Line cl : cellLines) {
                    float used = 0;
                    for (Run run : cl.runs) used = Math.max(used, run.x - (cols[c] + pad) + m.width(run.text, run.font));
                    float inner = cols[c + 1] - cols[c] - 2 * pad;
                    float shift = al == Block.Align.RIGHT ? inner - used : al == Block.Align.CENTER ? (inner - used) / 2 : 0;
                    for (Run run : cl.runs) row.runs.add(new Run(run.x + Math.max(0, shift), pad + cl.y, run.text, run.font, run.span, run.rtl));
                    cellH = Math.max(cellH, cl.y + cl.h);
                }
                rowH = Math.max(rowH, cellH + 2 * pad);
            }
            row.y = y;
            row.h = rowH;
            out.add(row);
            y += rowH;
        }
        return y;
    }

    /** A table that does not fit is drawn with letters down to this share of the page's own. */
    private static final float SMALLEST_TABLE = 0.6f;

    /** A cell is this much wider than its widest word: sums of fractions come out a hair short, and the word was cut in two. */
    private static final float HAIR = 0.5f;

    private static TextMeasurer.Font cellFont(DocStyle st, Span sp, boolean head, float k) {
        TextMeasurer.Font f = head ? st.tableHead(sp) : st.body(sp);
        return k == 1f ? f : new TextMeasurer.Font(f.size * k, f.bold, f.italic, f.mono, f.face);
    }

    /** What each column would like (its longest line) and the least it can do with (its widest word). */
    private static void needs(List<List<List<Span>>> all, float[] natural, float[] least, float pad, float k, DocStyle st, TextMeasurer m) {
        java.util.Arrays.fill(natural, 0);
        java.util.Arrays.fill(least, 0);
        for (int r = 0; r < all.size(); r++) {
            for (int c = 0; c < natural.length; c++) {
                float w = 0, longest = 0, word = 0;
                for (Span sp : all.get(r).get(c)) {
                    TextMeasurer.Font f = cellFont(st, sp, r == 0, k);
                    for (String tok : tokens(sp.text)) {
                        if (tok.equals("\n")) { w = 0; continue; }
                        float tw = m.width(tok, f);
                        w += tw;
                        longest = Math.max(longest, w);
                        if (!tok.trim().isEmpty()) word = Math.max(word, tw);
                    }
                }
                natural[c] = Math.max(natural[c], longest + 2 * pad + HAIR);
                least[c] = Math.max(least[c], word + 2 * pad + HAIR);
            }
        }
    }

    private static float sum(float[] v) {
        float t = 0;
        for (float x : v) t += x;
        return t;
    }
}
