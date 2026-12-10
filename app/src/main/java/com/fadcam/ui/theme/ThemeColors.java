package com.fadcam.ui.theme;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What a theme holds (P101 decided it, P094 packs supply it): eight colours, the same keys for the two built-in
 * themes and for every theme pack. Each key stands for a group of the legacy screens' theme attributes (see
 * {@code ThemePackSkin}): {@code ground} the page, {@code surface} the bars, {@code panel} cards and dialogs,
 * {@code ink} text, {@code inkDim} quieter text, {@code heading} section titles, {@code accent} buttons and chosen
 * things, {@code onAccent} text on the accent. Colours are opaque ARGB ints. Pure Java.
 */
public final class ThemeColors {

    public static final String GROUND = "ground", SURFACE = "surface", PANEL = "panel", INK = "ink",
            INK_DIM = "inkDim", HEADING = "heading", ACCENT = "accent", ON_ACCENT = "onAccent";

    /** Every key, in the order a pack file lists them. */
    public static final List<String> KEYS = Collections.unmodifiableList(Arrays.asList(
            GROUND, SURFACE, PANEL, INK, INK_DIM, HEADING, ACCENT, ON_ACCENT));

    /** Readable text on the page and on panels (WCAG AA for body text). */
    public static final double TEXT_CONTRAST = 4.5;
    /** Quieter text and large shapes (WCAG AA for large text and UI parts). */
    public static final double QUIET_CONTRAST = 3.0;

    /**
     * The pairs that must read: {foreground, background, minimum contrast ratio}. Checked in this order, so the first
     * failing pair is the one named in the refusal.
     */
    static final Object[][] PAIRS = {
            {INK, GROUND, TEXT_CONTRAST},
            {INK, PANEL, TEXT_CONTRAST},
            {HEADING, GROUND, TEXT_CONTRAST},
            {INK_DIM, GROUND, QUIET_CONTRAST},
            {INK_DIM, PANEL, QUIET_CONTRAST},
            {ON_ACCENT, ACCENT, TEXT_CONTRAST},
    };

    /** Joy Creator, from studio_tokens.xml (s_ground, s_surface, s_panel, s_ink, s_ink_faint, s_ink, s_go, s_on_go). */
    public static final ThemeColors JOY = new ThemeColors(new int[]{
            0xFF000000, 0xFF0D0D10, 0xFF111114, 0xFFE4E4E7, 0xFF71717A, 0xFFE4E4E7, 0xFF35F6BF, 0xFF050507});
    /** Faded Night, from Theme.FadCam.Amoled (black, amoled_black_pure, amoled_surface, amoled_text_*, amoled_heading, #232323). */
    public static final ThemeColors DARK = new ThemeColors(new int[]{
            0xFF000000, 0xFF000000, 0xFF000000, 0xFFE0E0E0, 0xFFA0A0A0, 0xFFCCCCCC, 0xFF232323, 0xFFE0E0E0});

    private final int[] c;

    /** Colours in {@link #KEYS} order. */
    public ThemeColors(int[] colours) {
        if (colours == null || colours.length != KEYS.size()) throw new IllegalArgumentException("need " + KEYS.size() + " colours");
        this.c = colours.clone();
    }

    public int get(String key) {
        int i = KEYS.indexOf(key);
        if (i < 0) throw new IllegalArgumentException("no colour " + key);
        return c[i];
    }

    public int ground() { return c[0]; }
    public int surface() { return c[1]; }
    public int panel() { return c[2]; }
    public int ink() { return c[3]; }
    public int inkDim() { return c[4]; }
    public int heading() { return c[5]; }
    public int accent() { return c[6]; }
    public int onAccent() { return c[7]; }

    /** True when the page is light (the status bar then wants dark icons). */
    public boolean light() {
        return luminance(surface()) > 0.5;
    }

    /** The first pair that does not read, as {fg, bg}, or null when every pair reads. */
    public String[] firstUnreadable() {
        for (Object[] p : PAIRS) {
            if (contrast(get((String) p[0]), get((String) p[1])) < (Double) p[2]) {
                return new String[]{(String) p[0], (String) p[1]};
            }
        }
        return null;
    }

    /** WCAG relative luminance of an ARGB colour (alpha ignored). */
    public static double luminance(int argb) {
        return 0.2126 * lin((argb >> 16) & 0xFF) + 0.7152 * lin((argb >> 8) & 0xFF) + 0.0722 * lin(argb & 0xFF);
    }

    private static double lin(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    /** WCAG contrast ratio, 1 to 21. */
    public static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** "#RRGGBB" for a colour (alpha dropped: theme colours are opaque). */
    public static String hex(int argb) {
        return String.format("#%06X", argb & 0xFFFFFF);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ThemeColors && Arrays.equals(c, ((ThemeColors) o).c);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(c);
    }
}
