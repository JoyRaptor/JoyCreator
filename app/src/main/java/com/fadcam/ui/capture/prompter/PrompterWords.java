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
 * words, which sit above the line). Ticker: a scroll is the ticker x at its reading point.</p>
 */
public final class PrompterWords {

    /** The words, in order, each with the font it is drawn in on the ticker (the run's own, at body size). */
    public final String[] words;
    public final TextMeasurer.Font[] fonts;
    /** Lines that hold words: the first word on each, the line's top and height. */
    private final int[] lineFirst;
    private final float[] lineY, lineH;
    /** The ticker: each word's left x, and the whole run's width (after {@link #measure}). */
    private float[] x = new float[0];
    private float[] w = new float[0];
    private float tickerWidth;

    private PrompterWords(List<String> ws, List<TextMeasurer.Font> fs, List<Integer> first, List<float[]> lines) {
        words = ws.toArray(new String[0]);
        fonts = fs.toArray(new TextMeasurer.Font[0]);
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
        List<String> ws = new ArrayList<>();
        List<TextMeasurer.Font> fs = new ArrayList<>();
        List<Integer> first = new ArrayList<>();
        List<float[]> lines = new ArrayList<>();
        for (DocLayout.Line line : layout.lines) {
            int before = ws.size();
            for (DocLayout.Run r : line.runs) {
                TextMeasurer.Font f = new TextMeasurer.Font(bodySize, r.font.bold, r.font.italic, r.font.mono, r.font.face);
                for (String word : r.text.trim().split("\\s+")) {
                    if (word.isEmpty()) continue;
                    ws.add(word);
                    fs.add(f);
                }
            }
            if (ws.size() > before) {
                first.add(before);
                lines.add(new float[]{line.y, line.h});
            }
        }
        return new PrompterWords(ws, fs, first, lines);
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

    /** Lay the words out on one line, a space apart. */
    public void measure(TextMeasurer m) {
        x = new float[words.length];
        w = new float[words.length];
        float at = 0f;
        for (int i = 0; i < words.length; i++) {
            float space = m.width(" ", fonts[i]);
            x[i] = at;
            w[i] = m.width(words[i], fonts[i]);
            at += w[i] + space;
        }
        tickerWidth = at;
    }

    public float x(int word) {
        return x[word];
    }

    public float width(int word) {
        return w[word];
    }

    /** The farthest the ticker scrolls: the last word at the reading point. */
    public float tickerMax() {
        return x.length == 0 ? 0f : x[x.length - 1];
    }

    /** Ticker px for one column line, so a speed in lines a second reads at the same pace in both shapes. */
    public float tickerLinePx() {
        return lineFirst.length == 0 ? 1f : Math.max(1f, tickerWidth / lineFirst.length);
    }

    /** The word at the ticker's reading point. */
    public int wordAtTicker(float scroll) {
        if (x.length == 0) return 0;
        return Math.max(0, firstAtOrAfter(scroll + 0.5f) - 1);
    }

    /** The ticker scroll that puts {@code word} at the reading point. */
    public float tickerScroll(int word) {
        if (x.length == 0) return 0f;
        return x[Math.max(0, Math.min(x.length - 1, word))];
    }

    /** The first word whose left edge is at or past {@code tx} (words.length when none). */
    public int firstAtOrAfter(float tx) {
        int lo = 0, hi = x.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (x[mid] < tx) lo = mid + 1; else hi = mid;
        }
        return lo;
    }
}
