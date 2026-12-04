package com.fadcam.ui.library;

import java.util.function.IntPredicate;

/**
 * The sample line on a Library font tile. Pure Java so it is tested on a plain JVM.
 *
 * <p>A font only ever drew "Aa", and a symbol or capitals-only face drew boxes. This picks the longest sample the
 * font can fully draw, or none (the tile then keeps the kind's glyph and the name in the normal face).</p>
 */
public final class LibraryFontSample {

    private LibraryFontSample() {}

    private static final String[] CANDIDATES = {
            "The quick brown fox 123",
            "Aa Bb Cc 123",
            "THE QUICK BROWN FOX 123",
            "ABC abc 123",
            "ABC 123",
            "THE QUICK BROWN FOX",
            "Aa",
    };

    /** The first sample every character of which {@code has} accepts; null when the font draws none of them. */
    public static String line(IntPredicate has) {
        for (String s : CANDIDATES) {
            boolean ok = true;
            for (int i = 0; i < s.length() && ok; ) {
                int cp = s.codePointAt(i);
                i += Character.charCount(cp);
                ok = cp == ' ' || has.test(cp);
            }
            if (ok) return s;
        }
        return null;
    }

    /** The tile's text: the name (drawn in the font), then the sample on its own line when there is one. */
    public static String tileText(String name, String sample) {
        return sample == null ? name : name + "\n" + sample;
    }
}
