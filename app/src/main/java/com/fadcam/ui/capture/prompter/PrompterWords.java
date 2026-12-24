package com.fadcam.ui.capture.prompter;

import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.TextMeasurer;

import java.util.ArrayList;
import java.util.List;

/**
 * DOC-1f: the script's words in reading order, for both shapes (pure Java, PC-tested in tools/capture-tests). The column
 * is the engine's laid-out page; the top ticker is the same words on one line. Both shapes ask this class which word is
 * at their reading point and where to scroll to put a word there, so switching shapes keeps the same word in front of
 * the reader (owner pick B3: both shapes, column first).
 *
 * <p>Column: a scroll is the document y at the window's top; the reading line sits {@link PrompterPlace#READING_LINE}
 * of the window down, except near the top, where it eases up to the first line (at scroll 0 the reader is on the first
 * words, which sit above the line). Ticker: a scroll is how far along the ticker its reading point is. A script that is
 * mostly Hebrew (or Arabic) runs the other way, first word at the right; {@link TickerOrder} says where words stand, and
 * every scroll and word here stays in reading order whichever way it runs (DOC-1v).</p>
 */
public final class PrompterWords {

    /** The words, in order, each with the font it is drawn in on the ticker (the run's own, at body size). */
    public final String[] words;
    public final TextMeasurer.Font[] fonts;
    /** Lines that hold words: the first word on each, the line's top and height. */
    private final int[] lineFirst;
    private final float[] lineY, lineH;
    private final TickerOrder order;
    /** The ticker (after {@link #measure}). */
    private TickerOrder.Places at = new TickerOrder.Places(0);

    private PrompterWords(TickerOrder order, List<Integer> first, List<float[]> lines) {
        this.order = order;
        int n = order.pieces.size();
        words = new String[n];
        fonts = new TextMeasurer.Font[n];
        for (int i = 0; i < n; i++) {
            words[i] = order.pieces.get(i).text;
            fonts[i] = order.pieces.get(i).font;
        }
        lineFirst = new int[first.size()];
        lineY = new float[first.size()];
        lineH = new float[first.size()];
        for (int i = 0; i < lineFirst.length; i++) {
            lineFirst[i] = first.get(i);
            lineY[i] = lines.get(i)[0];
            lineH[i] = lines.get(i)[1];
        }
    }

    /** The words of a laid-out page; {@code bodySize} is the size the ticker draws every word at. */
    public static PrompterWords of(DocLayout layout, float bodySize) {
        TickerOrder order = new TickerOrder(layout, bodySize);
        List<Integer> first = new ArrayList<>();
        List<float[]> lines = new ArrayList<>();
        int on = -1;
        for (int i = 0; i < order.pieces.size(); i++) {
            int line = order.pieces.get(i).line;
            if (line == on) continue;
            on = line;
            first.add(i);
            lines.add(new float[]{layout.lines.get(line).y, layout.lines.get(line).h});
        }
        return new PrompterWords(order, first, lines);
    }

    public int count() {
        return words.length;
    }

    /** How many lines of words the column has (the ticker's "line" for the speed, see {@link #tickerLinePx}). */
    public int lines() {
        return lineFirst.length;
    }

    // ── the column ───────────────────────────────────────────────────────────

    /** The document y the reader is on at {@code scroll} in a window {@code windowH} tall. */
    static float readingY(float scroll, float windowH) {
        float line = windowH * PrompterPlace.READING_LINE;
        return scroll + Math.min(Math.max(0f, scroll), line);
    }

    /** The word at the column's reading line: the first word of the line the reader is on. */
    public int wordAtColumn(float scroll, float windowH) {
        if (lineFirst.length == 0) return 0;
        float y = readingY(scroll, windowH);
        int lo = 0, hi = lineY.length - 1, at = 0;
        while (lo <= hi) {                                    // the last line whose top is at or above the reading y
            int mid = (lo + hi) >>> 1;
            if (lineY[mid] <= y) {
                at = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return lineFirst[at];
    }

    /** The column scroll that puts {@code word}'s line on the reading line (0 or more; the caller keeps it in range). */
    public float columnScroll(int word, float windowH) {
        if (lineFirst.length == 0) return 0f;
        int li = lineOf(word);
        float y = lineY[li] + lineH[li] / 2f, line = windowH * PrompterPlace.READING_LINE;
        if (li == 0) return 0f;
        return y <= 2f * line ? y / 2f : y - line;            // the inverse of readingY
    }

    private int lineOf(int word) {
        int lo = 0, hi = lineFirst.length - 1, at = 0;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lineFirst[mid] <= word) {
                at = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return at;
    }

    // ── the ticker ───────────────────────────────────────────────────────────

    /**
     * Lay the words out on one line, a space apart; {@code room} is what the reader sees ahead of the reading point (a
     * longer phrase that reads the other way is folded to fit it).
     */
    public void measure(TextMeasurer m, float room) {
        at = order.place(m, room);
    }

    /** Drawn right to left. */
    public boolean rtl(int word) {
        return (order.pieces.get(word).level & 1) == 1;
    }

    /** A script that reads right to left: its words come in from the left and move to the right. */
    public boolean flowsRight() {
        return order.flowsRight;
    }

    /** The word's left edge in a view whose reading point is at {@code readX}, scrolled to {@code scroll}. */
    public float viewX(int word, float scroll, float readX) {
        float near = at.near[word] - scroll;
        return flowsRight() ? readX - near - at.width[word] : readX + near;
    }

    public float width(int word) {
        return at.width[word];
    }

    /** The first word to draw when everything up to {@code from} along the ticker is out of sight. */
    public int firstInSight(float from) {
        return at.turn.length == 0 ? 0 : at.phrase[Math.max(0, firstAtOrAfter(from) - 1)];
    }

    /** The word, and all after it, lie past {@code to} along the ticker. */
    public boolean pastSight(int word, float to) {
        return at.turn[at.phrase[word]] > to;
    }

    /** The farthest the ticker scrolls: the last word at the reading point. */
    public float tickerMax() {
        return at.turn.length == 0 ? 0f : at.turn[at.turn.length - 1];
    }

    /** Ticker px for one column line, so a speed in lines a second reads at the same pace in both shapes. */
    public float tickerLinePx() {
        return lineFirst.length == 0 ? 1f : Math.max(1f, at.length / lineFirst.length);
    }

    /** The word at the ticker's reading point. */
    public int wordAtTicker(float scroll) {
        return at.turn.length == 0 ? 0 : Math.max(0, firstAtOrAfter(scroll + 0.5f) - 1);
    }

    /** The ticker scroll that puts {@code word} at the reading point. */
    public float tickerScroll(int word) {
        return at.turn.length == 0 ? 0f : at.turn[Math.max(0, Math.min(at.turn.length - 1, word))];
    }

    /** The first word whose turn is at or past {@code tx} (as many as there are when none). */
    private int firstAtOrAfter(float tx) {
        int lo = 0, hi = at.turn.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (at.turn[mid] < tx) lo = mid + 1; else hi = mid;
        }
        return lo;
    }
}
