package com.fadcam.ui.faditor.transcript;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Bidi;

/**
 * Which piece of a line stands where, for text that reads right to left (Arabic, Hebrew) or mixes both directions.
 *
 * <p>Titles and captions are drawn piece by piece (a letter, a word, a style run), and every piece used to be placed left to
 * right in the order it was typed, so an Arabic or Hebrew line came out backwards (edge hunt 12-22). Android orders the
 * letters INSIDE one drawText call; this orders the pieces. Plain java.text, so the harness runs the real thing.</p>
 */
public final class TextOrder {

    private TextOrder() {}

    /** The direction of each char of one line (odd = right to left), or null when the whole line reads left to right. */
    @Nullable
    public static byte[] levels(@NonNull String line) {
        char[] cs = line.toCharArray();
        if (!Bidi.requiresBidi(cs, 0, cs.length)) return null;
        Bidi bidi = new Bidi(line, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT);
        byte[] out = new byte[cs.length];
        for (int i = 0; i < out.length; i++) out[i] = (byte) bidi.getLevelAt(i);
        return out;
    }

    public static boolean isRtl(int level) {
        return (level & 1) == 1;
    }

    /** Pieces in typed order, one level each: the piece index at each place from the left. */
    @NonNull
    public static int[] visual(@NonNull byte[] pieceLevels) {
        Integer[] order = new Integer[pieceLevels.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Bidi.reorderVisually(pieceLevels, 0, order, 0, order.length);
        int[] out = new int[order.length];
        for (int i = 0; i < out.length; i++) out[i] = order[i];
        return out;
    }

    /** Letters that join their neighbours (Arabic script): drawn apart they lose their shape. */
    public static boolean joins(int codePoint) {
        return Character.getDirectionality(codePoint) == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC;
    }

    /**
     * A right-to-left piece made only of signs ("(", "?!"): drawn alone it has nothing to say it reads right to left, so a
     * bracket would face the wrong way. An invisible mark in front says it.
     */
    @NonNull
    public static String marked(@NonNull String piece, boolean rtl) {
        if (!rtl) return piece;
        for (int i = 0; i < piece.length(); i++) {
            byte d = Character.getDirectionality(piece.charAt(i));
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                    || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return piece;
        }
        return (char) 0x200F + piece;
    }

    /** The word at a place in the line. */
    public interface Words { @NonNull String at(int k); }

    /** The drawn width of the word at a place in the line. */
    public interface Widths { float at(int k); }

    /**
     * How far from the line's left edge each caption word starts, or null when the words simply follow each other from the
     * left. The line is as wide either way.
     */
    @Nullable
    public static float[] wordOffsets(int n, @NonNull Words words, @NonNull Widths widths, float space) {
        StringBuilder sb = new StringBuilder();
        int[] at = new int[n];
        for (int k = 0; k < n; k++) {
            if (k > 0) sb.append(' ');
            at[k] = sb.length();
            sb.append(words.at(k));
        }
        byte[] lv = levels(sb.toString());
        if (lv == null) return null;
        byte[] each = new byte[n];
        for (int k = 0; k < n; k++) each[k] = at[k] < lv.length ? lv[at[k]] : 0;
        float[] out = new float[n];
        float x = 0f;
        for (int k : visual(each)) {
            out[k] = x;
            x += widths.at(k) + space;
        }
        return out;
    }

    /** The letters of one caption word from left to right, as {@link CaptionAnimator#splitUnits} cuts them. */
    @NonNull
    public static int[][] lettersOf(@NonNull String word) {
        int[][] u = CaptionAnimator.splitUnits(word, CaptionAnimator.Granularity.LETTER);
        byte[] lv = levels(word);
        if (lv == null) return u;
        byte[] each = new byte[u.length];
        for (int k = 0; k < u.length; k++) each[k] = lv[u[k][0]];
        int[][] out = new int[u.length][];
        int i = 0;
        for (int k : visual(each)) out[i++] = u[k];
        return out;
    }

    /** Units with no width of their own (the second half of a joined "fi") go with the unit before them. */
    @NonNull
    public static int[][] joinZeroWidth(@NonNull int[][] units, @NonNull float[] adv) {
        java.util.List<int[]> out = new java.util.ArrayList<>(units.length);
        for (int[] u : units) {
            float w = 0f;
            for (int i = u[0]; i < u[1] && i < adv.length; i++) w += adv[i];
            int[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (w <= 0f && last != null && last[1] == u[0]) last[1] = u[1];
            else out.add(new int[]{u[0], u[1]});
        }
        return out.toArray(new int[0][]);
    }
}
