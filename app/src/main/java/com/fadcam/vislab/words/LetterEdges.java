package com.fadcam.vislab.words;

import androidx.annotation.NonNull;

/**
 * W1-P040: where each letter of a word sits across the word's box, so words.frag can give every letter
 * its own entrance (Studio's letter animations: typewriter, fade, rise, beam, wipe, flicker).
 *
 * <p>A word is drawn in its atlas slot from {@code PAD} text heights in, and its box is
 * {@code aspect} text heights wide (the text's width plus the pad on both sides), so a letter's edge
 * at {@code x} pixels into the text is at {@code (PAD + x / SH) / aspect} across the box. One row of
 * {@link #MAX} numbers per word: the left edge of the first letter, then the right edge of every
 * letter, then {@link #NONE}. A word of more than {@code MAX - 1} letters folds the rest into its
 * last one. Spaces count as letters (a typed line is one word): they are simply empty.</p>
 *
 * <p>Pure maths, no Android: tools/jvm-harness/VisLetterEdgesTest.java.</p>
 */
public final class LetterEdges {

    /** Numbers per word: up to 31 letters. */
    public static final int MAX = 32;
    /** An unused edge (past the box). */
    public static final float NONE = 2f;

    private LetterEdges() {
    }

    /**
     * One word's row.
     *
     * @param advances how far each letter moves the pen, pixels (Paint.getTextWidths)
     * @param px       the text height the advances were measured at, pixels
     * @param pad      the padding before the text, text heights
     * @param aspect   the box's width, text heights
     * @param out      written from {@code at}, {@link #MAX} numbers
     */
    public static void of(@NonNull float[] advances, float px, float pad, float aspect, @NonNull float[] out, int at) {
        for (int j = 0; j < MAX; j++) out[at + j] = NONE;
        int n = advances.length;
        if (n == 0 || px <= 0 || aspect <= 0) return;
        out[at] = pad / aspect;
        float x = 0;
        for (int k = 0; k < n; k++) {
            x += Math.max(advances[k], 0f);
            out[at + 1 + Math.min(k, MAX - 2)] = (pad + x / px) / aspect;   // the rest fold into the last letter
        }
    }
}
