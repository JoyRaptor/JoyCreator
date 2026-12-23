package cc.joycreator.textlab;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * How a line of words is cut into pieces before any is drawn, and how fine a piece is drawn. Pure Java: the JVM harness
 * tests it (run-tlruns.sh).
 *
 * <ul>
 *   <li>Most lines: one piece a letter, as the look book. An accent, a flag or a joined emoji stays with its letter.</li>
 *   <li>A line in a script that runs right to left or joins and reorders its letters (Arabic, Hebrew, Hindi, Thai...) is
 *       one piece, as "Join the letters" makes it: Android then shapes it whole.</li>
 *   <li>So is a very long line: its letters are a few pixels tall, and hundreds of pieces would freeze the picture.</li>
 * </ul>
 */
final class TlRuns {

    /** A line with more letters than this is one piece. */
    static final int LONG = 240;
    /** The longest side of a piece, distance pixels: every phone's graphics take a picture this large. */
    static final int MAX_SIDE = 2048;

    private TlRuns() {}

    /** The pieces of one line (no line breaks in it). */
    @NonNull
    static List<String> of(@NonNull String line) {
        if (line.isEmpty()) return Collections.emptyList();
        if (shaped(line)) return Collections.singletonList(line);
        List<String> out = clusters(line);
        return out.size() > LONG ? Collections.singletonList(line) : out;
    }

    /** True for a line whose letters cannot be placed one by one from left to right. */
    static boolean shaped(@NonNull String line) {
        char[] c = line.toCharArray();
        if (java.text.Bidi.requiresBidi(c, 0, c.length)) return true;
        for (char x : c) {
            if (x >= 0x0900 && x <= 0x109F        // Indian scripts, Thai, Lao, Tibetan, Burmese
                    || x >= 0x1780 && x <= 0x18AF  // Khmer, Mongolian
                    || x >= 0x1900 && x <= 0x1CFF  // Limbu to Vedic
                    || x >= 0xA800 && x <= 0xABFF && !(x >= 0xAB30 && x <= 0xAB6F)) return true;
        }
        return false;
    }

    /** One string a letter; what belongs to the letter before it (an accent, a skin tone, the other half of a flag) stays with it. */
    @NonNull
    static List<String> clusters(@NonNull String s) {
        List<String> out = new ArrayList<>();
        int start = 0, last = -1, flags = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            boolean flag = cp >= 0x1F1E6 && cp <= 0x1F1FF;
            boolean joins = last >= 0 && (last == 0x200D || staysWithTheLast(cp) || flag && flags % 2 == 1);
            if (last >= 0 && !joins) {
                out.add(s.substring(start, i));
                start = i;
            }
            flags = flag ? flags + 1 : 0;
            last = cp;
            i += Character.charCount(cp);
        }
        if (start < s.length()) out.add(s.substring(start));
        return out;
    }

    private static boolean staysWithTheLast(int cp) {
        int t = Character.getType(cp);
        return t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.COMBINING_SPACING_MARK
                || cp == 0x200D || cp >= 0x1F3FB && cp <= 0x1F3FF || cp >= 0xE0020 && cp <= 0xE007F;
    }

    /** Nothing to see: spaces and invisible marks only. */
    static boolean blank(@NonNull String s) {
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i), t = Character.getType(cp);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp) && t != Character.CONTROL && t != Character.FORMAT
                    && !(cp >= 0xFE00 && cp <= 0xFE0F)) return false;
            i += Character.charCount(cp);
        }
        return true;
    }

    /** True when a character of {@code s} may be a coloured picture (an emoji) and not an outline. */
    static boolean mayBeEmoji(@NonNull String s) {
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (cp >= 0x1F000 && cp <= 0x1FAFF || cp >= 0x2190 && cp <= 0x2BFF || cp == 0xFE0F || cp == 0x20E3
                    || cp == 0xA9 || cp == 0xAE || cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x2139
                    || cp == 0x3030 || cp == 0x303D || cp == 0x3297 || cp == 0x3299) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    /**
     * Distance pixels per em for a piece whose longer side is {@code cellEm} em: {@link TlShape#GLYPH_EM}, or fewer when
     * that would pass {@link #MAX_SIDE}. A line that long is shown smaller than this anyway, so nothing is seen of it.
     */
    static double pieceEm(double cellEm) {
        return cellEm * TlShape.GLYPH_EM <= MAX_SIDE ? TlShape.GLYPH_EM : (MAX_SIDE - 8) / cellEm;
    }

    /**
     * An emoji as a shape the look can dress: its silhouette, with the parts much darker than the most of it (eyes, a
     * mouth, a line) left open, so a face still reads as a face. ARGB in, coverage 0..255 out.
     */
    @NonNull
    static int[] emojiCoverage(@NonNull int[] argb) {
        int[] many = new int[256];
        int solid = 0;
        for (int c : argb) {
            if ((c >>> 24) < 200) continue;
            many[light(c)]++;
            solid++;
        }
        int middle = 0;
        for (int seen = 0; middle < 255 && (seen += many[middle]) * 2 < solid; ) middle++;
        double full = middle - 56, open = middle - 86;
        int[] out = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int a = argb[i] >>> 24;
            if (a == 0) continue;
            double k = (light(argb[i]) - open) / (full - open);
            out[i] = (int) Math.round(a * Math.max(0, Math.min(1, k)));
        }
        return out;
    }

    /**
     * A joined line with emoji among its letters, drawn in {@code black} and again in {@code white} ink, {@code w} wide:
     * the letters (which changed) solid, each emoji (which did not) as {@link #emojiCoverage} has it when it is alone.
     */
    @NonNull
    static int[] lineCoverage(@NonNull int[] black, @NonNull int[] white, int w) {
        int h = black.length / w;
        int[] out = new int[black.length];
        boolean[] picture = new boolean[w];
        for (int i = 0; i < out.length; i++) {
            out[i] = black[i] >>> 24;
            if (out[i] >= 200 && black[i] == white[i]) picture[i % w] = true;
        }
        for (int x0 = 0; x0 < w; x0++) {
            if (!picture[x0]) continue;
            int x1 = x0;
            while (x1 < w && picture[x1]) x1++;
            int n = x1 - x0;
            int[] one = new int[n * h];
            for (int i = 0; i < one.length; i++) {
                int at = i / n * w + x0 + i % n;
                if (black[at] == white[at]) one[i] = black[at];
            }
            one = emojiCoverage(one);
            for (int i = 0; i < one.length; i++) {
                int at = i / n * w + x0 + i % n;
                if (black[at] == white[at]) out[at] = one[i];
            }
            x0 = x1;
        }
        return out;
    }

    private static int light(int c) {
        return (int) Math.round(0.2126 * ((c >> 16) & 255) + 0.7152 * ((c >> 8) & 255) + 0.0722 * (c & 255));
    }

    /**
     * How far each distance pixel is from the nearest of {@code breaks} (x, y em), em, never more than 9: into every
     * second place of {@code out}. The breaks are searched outwards from the pixel's own column, so a joined line with
     * hundreds of letters stays quick.
     */
    static void nearest(@NonNull List<double[]> breaks, int w, int h, double em, @NonNull float[] out) {
        double[][] b = breaks.toArray(new double[0][]);
        Arrays.sort(b, (p, q) -> Double.compare(p[0], q[0]));
        int at = 0;
        for (int x = 0; x < w; x++) {
            double px = (x + 0.5) / em;
            while (at < b.length && b[at][0] < px) at++;
            for (int y = 0; y < h; y++) {
                double py = (y + 0.5) / em, best = 81;
                for (int i = at; i < b.length && sq(b[i][0] - px) < best; i++) best = Math.min(best, sq(b[i][0] - px) + sq(b[i][1] - py));
                for (int i = at - 1; i >= 0 && sq(b[i][0] - px) < best; i--) best = Math.min(best, sq(b[i][0] - px) + sq(b[i][1] - py));
                out[(y * w + x) * 2 + 1] = (float) Math.sqrt(best);
            }
        }
    }

    private static double sq(double v) {
        return v * v;
    }
}
