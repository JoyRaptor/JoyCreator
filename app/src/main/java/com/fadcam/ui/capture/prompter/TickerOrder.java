package com.fadcam.ui.capture.prompter;

import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.TextMeasurer;

import java.text.Bidi;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * DOC-1v: the script cut into the pieces the ticker draws, in reading order, each knowing which way it reads. A piece is a
 * word, or part of one where the letters change direction or font ("(" and a Hebrew word, half a word in bold); a part
 * that belongs to the piece before it has no space in front. Directions come from Unicode's own rules, paragraph by
 * paragraph; a paragraph runs right to left when its first letter does, as in the column ({@link DocLayout}). Pure Java.
 */
final class TickerOrder {

    static final class Piece {
        final String text;
        final TextMeasurer.Font font;
        /** Odd reads right to left; higher is deeper inside text of the other direction. */
        final int level;
        final int paragraph;
        /** The line of the column it is on. */
        final int line;
        /** A space stands before it, and the space's own level (it moves with the words around it). */
        final boolean spaced;
        final int spaceLevel;

        Piece(String text, TextMeasurer.Font font, int level, int paragraph, int line, boolean spaced, int spaceLevel) {
            this.text = text;
            this.font = font;
            this.level = level;
            this.paragraph = paragraph;
            this.line = line;
            this.spaced = spaced;
            this.spaceLevel = spaceLevel;
        }
    }

    final List<Piece> pieces = new ArrayList<>();
    /** Most of the script reads right to left: its ticker runs from left to right. */
    final boolean flowsRight;

    private final float size;
    /** The paragraph being gathered, and of each of its letters the font and the line. */
    private final StringBuilder text = new StringBuilder();
    private final List<TextMeasurer.Font> fonts = new ArrayList<>();
    private final List<Integer> lines = new ArrayList<>();
    private int paragraph;
    private long rightLetters, leftLetters;
    private final BitSet leftParagraphs = new BitSet();

    TickerOrder(DocLayout layout, float bodySize) {
        size = bodySize;
        int block = -1, cell = -1, was = -1;
        float dy = 0f;
        for (int li = 0; li < layout.lines.size(); li++) {
            DocLayout.Line line = layout.lines.get(li);
            if (line.block != block || line.cols != null) finish();
            block = line.block;
            for (DocLayout.Run r : line.runs) {
                int in = cellOf(line, r.x);
                if (in != cell) finish();                                       // every cell of a table is a paragraph of its own
                add(r, li, li != was || r.dy != dy);
                cell = in;
                was = li;
                dy = r.dy;
            }
        }
        finish();
        flowsRight = rightLetters > leftLetters;
    }

    private static int cellOf(DocLayout.Line line, float x) {
        if (line.cols == null) return -1;
        int c = 0;
        while (c + 2 < line.cols.length && x >= line.cols[c + 1]) c++;
        return c;
    }

    private void add(DocLayout.Run r, int line, boolean wrapped) {
        TextMeasurer.Font f = new TextMeasurer.Font(size, r.font.bold, r.font.italic, r.font.mono, r.font.face);
        if (wrapped) letter(' ', f, line);                                      // the space a wrapped line lost
        for (int i = 0; i < r.text.length(); i++) {
            char c = r.text.charAt(i);
            letter(Character.isWhitespace(c) ? ' ' : c, f, line);
        }
    }

    private void letter(char c, TextMeasurer.Font f, int line) {
        if (c == ' ' && (text.length() == 0 || text.charAt(text.length() - 1) == ' ')) return;
        text.append(c);
        fonts.add(f);
        lines.add(line);
    }

    /** The paragraph is whole: give every piece its direction. */
    private void finish() {
        if (text.length() > 0) {
            String s = text.toString();
            boolean right = startsRight(s);
            Bidi bidi = new Bidi(s, right ? Bidi.DIRECTION_RIGHT_TO_LEFT : Bidi.DIRECTION_LEFT_TO_RIGHT);
            int letters = 0;
            for (int i = 0; i < s.length(); ) {
                if (s.charAt(i) == ' ') {
                    i++;
                    continue;
                }
                int to = i + 1, level = bidi.getLevelAt(i);
                while (to < s.length() && s.charAt(to) != ' ' && bidi.getLevelAt(to) == level
                        && fonts.get(to).equals(fonts.get(i)) && lines.get(to).equals(lines.get(i))) to++;
                boolean spaced = i > 0 && s.charAt(i - 1) == ' ';
                pieces.add(new Piece(s.substring(i, to), fonts.get(i), level, paragraph, lines.get(i), spaced,
                        spaced ? bidi.getLevelAt(i - 1) : 0));
                letters += to - i;
                i = to;
            }
            if (right) {
                rightLetters += letters;
            } else {
                leftLetters += letters;
                leftParagraphs.set(paragraph);
            }
            paragraph++;
        }
        text.setLength(0);
        fonts.clear();
        lines.clear();
    }

    private static boolean startsRight(String s) {
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            byte d = Character.getDirectionality(cp);
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
            if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
            i += Character.charCount(cp);
        }
        return false;
    }

    // ── one line of them ─────────────────────────────────────────────────────

    /** Where every piece goes along the ticker, measured the way the ticker runs. */
    static final class Places {
        /** The piece's turn at the reading point (always growing in reading order), its width, and its near edge as drawn. */
        final float[] turn, width, near;
        /** The first piece of the phrase it stands in (itself, outside a phrase). */
        final int[] phrase;
        float length;

        Places(int n) {
            turn = new float[n];
            width = new float[n];
            near = new float[n];
            phrase = new int[n];
        }
    }

    /**
     * Words that read the way the ticker runs follow one another. A phrase that reads the other way takes the same room, its
     * words turned round inside it; one longer than {@code room} is folded into parts that can be seen whole, with a wider
     * gap between, like the lines of a page.
     */
    Places place(TextMeasurer m, float room) {
        int n = pieces.size(), flow = flowsRight ? 1 : 0;
        Places p = new Places(n);
        for (int i = 0; i < n; i++) p.width[i] = m.width(pieces.get(i).text, pieces.get(i).font);
        float at = 0f;
        for (int i = 0; i < n; ) {
            if (i > 0 && (pieces.get(i).spaced || pieces.get(i).paragraph != pieces.get(i - 1).paragraph)) at += space(m, i);
            int end = i + 1;
            boolean folded = false;
            if (level(i) > flow) {
                float w = p.width[i];
                int word = i;                                                    // where the word being added begins
                while (end < n && inPhrase(end, flow)) {
                    if (pieces.get(end).spaced) {
                        word = end;
                        w += space(m, end);
                    }
                    w += p.width[end];
                    if (w > room && word > i) {
                        folded = true;
                        end = word;
                        break;
                    }
                    end++;
                }
            }
            at = phrase(p, m, i, end, at);
            if (folded) at += 2f * space(m, end);
            i = end;
        }
        p.length = at;
        return p;
    }

    /** How deep a piece is, counted from the ticker's own direction. */
    private int level(int i) {
        return deep(pieces.get(i).level, pieces.get(i).paragraph);
    }

    private int deep(int level, int par) {
        return flowsRight && leftParagraphs.get(par) ? level + 2 : level;
    }

    /** Piece {@code i} goes on with the phrase the piece before it is in. */
    private boolean inPhrase(int i, int flow) {
        Piece a = pieces.get(i);
        return a.paragraph == pieces.get(i - 1).paragraph && level(i) > flow && (!a.spaced || deep(a.spaceLevel, a.paragraph) > flow);
    }

    /** The width of the space before piece {@code i}. */
    private float space(TextMeasurer m, int i) {
        return m.width(" ", pieces.get(i - 1).font);
    }

    /** Place pieces {@code from..to} (a phrase, or one word) from {@code at}; returns where they end. */
    private float phrase(Places p, TextMeasurer m, int from, int to, float at) {
        if (to == from + 1) {
            p.phrase[from] = from;
            p.turn[from] = p.near[from] = at;
            return at + p.width[from];
        }
        List<Integer> what = new ArrayList<>(), deep = new ArrayList<>();        // pieces and the spaces between them (-1)
        List<Float> wide = new ArrayList<>();
        float end = at;
        for (int i = from; i < to; i++) {
            Piece a = pieces.get(i);
            if (i > from && a.spaced) {
                float s = space(m, i);
                what.add(-1);
                wide.add(s);
                deep.add(deep(a.spaceLevel, a.paragraph));
                end += s;
            }
            p.phrase[i] = from;
            p.turn[i] = end;
            what.add(i);
            wide.add(p.width[i]);
            deep.add(level(i));
            end += p.width[i];
        }
        int n = what.size();
        byte[] levels = new byte[n];
        Object[] order = new Object[n];
        for (int k = 0; k < n; k++) {
            levels[k] = (byte) (int) deep.get(k);
            order[k] = k;
        }
        Bidi.reorderVisually(levels, 0, order, 0, n);
        float x = at;
        for (int k = 0; k < n; k++) {                                            // from the edge that comes into sight first
            int o = (Integer) order[flowsRight ? n - 1 - k : k];
            if (what.get(o) >= 0) p.near[what.get(o)] = x;
            x += wide.get(o);
        }
        return end;
    }
}
