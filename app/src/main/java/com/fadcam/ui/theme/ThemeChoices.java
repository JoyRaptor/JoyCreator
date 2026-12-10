package com.fadcam.ui.theme;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Which app themes exist (P101 "Fewer themes", owner ask: cut the nine old themes down to Joy Creator plus one dark
 * alternative). The value saved under {@code Constants.PREF_APP_THEME} is one of {@link #KEPT}, or a theme
 * pack's {@code "pack:<id>"} (P094).
 *
 * <p>The seven FadCam themes that were cut are not lost silently: on the next start {@link #migrate} moves a saved
 * removed theme to the nearest kept one, once, and the app says so. Colour-accent themes go to Joy Creator (which
 * also guides with a colour); the plain grey and black themes go to Faded Night; the one light theme goes to the
 * default. Pure Java: tested on a plain JVM by {@code tools/jvm-harness/run-themes.sh}.</p>
 */
public final class ThemeChoices {

    /** The product's own theme and the default. */
    public static final String JOY = "Joy Creator";
    /**
     * The one dark alternative: FadCam's AMOLED theme. Pure black panels and grey controls with no colour accent, so
     * it is the most distinct from Joy Creator's zinc panels and cyan/aqua accents while still following "greys
     * fade"; it is also the theme the legacy screens already special-case most, so they draw right in it.
     */
    public static final String DARK = "Faded Night";

    /** The themes the picker offers, in order. */
    public static final List<String> KEPT = Collections.unmodifiableList(Arrays.asList(JOY, DARK));

    /** The themes that were cut, each with where its users go. Kept here so the mapping is one table. */
    static final String[][] REMOVED = {
            {"Crimson Bloom", JOY},   // red accent on black: Joy Creator also guides with a colour
            {"Premium Gold", JOY},
            {"Silent Forest", JOY},
            {"Pookie Pink", JOY},
            {"Snow Veil", JOY},       // the only light theme; no light theme is kept, so the default
            {"Midnight Dusk", DARK},  // plain grey dark
            {"Shadow Alloy", DARK},   // steel grey
    };

    /** Faded Night's old saved names: the same theme, so they move without a notice. */
    static final String[] DARK_ALIASES = {"AMOLED", "Amoled", "amoled"};

    private ThemeChoices() {}

    /** Names that were cut (for tests and the one-time notice). */
    public static List<String> removedNames() {
        String[] out = new String[REMOVED.length];
        for (int i = 0; i < REMOVED.length; i++) out[i] = REMOVED[i][0];
        return Collections.unmodifiableList(Arrays.asList(out));
    }

    /**
     * The theme to use for a saved value: a kept theme or a pack value stays as it is; a removed theme maps to its
     * nearest kept theme; nothing saved, or anything unknown, is the default.
     */
    public static String migrate(String saved) {
        if (saved == null || saved.trim().isEmpty()) return JOY;
        if (KEPT.contains(saved)) return saved;
        if (isPack(saved)) return saved;   // P094: a theme pack's theme (checked against the installed packs elsewhere)
        for (String[] r : REMOVED) if (r[0].equals(saved)) return r[1];
        for (String a : DARK_ALIASES) if (a.equals(saved)) return DARK;
        return JOY;
    }

    /** True when the saved value is one of the cut themes (so the person is told it moved). */
    public static boolean wasRemoved(String saved) {
        if (saved == null) return false;
        for (String[] r : REMOVED) if (r[0].equals(saved)) return true;
        return false;
    }

    /** P094: a theme pack's theme is saved as this prefix plus its shelf id ({@link ThemeShelf}). */
    public static final String PACK_PREFIX = "pack:";

    /** True when the saved value is a theme pack's theme. */
    public static boolean isPack(String saved) {
        return saved != null && saved.startsWith(PACK_PREFIX) && saved.length() > PACK_PREFIX.length();
    }
}
