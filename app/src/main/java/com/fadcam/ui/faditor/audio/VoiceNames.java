package com.fadcam.ui.faditor.audio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;

/**
 * P073: the phone's voices in an order a person can use, with names they can read ("en-us-x-iol-local" is no name). The
 * phone's own country first, then the same language spoken elsewhere, then other languages; only voices that are on the
 * phone and need no network ({@link SpeechChunks#bestOffline}). Pure: tested by {@code run-voiceover.sh}.
 */
public final class VoiceNames {
    private VoiceNames() {}

    /** Which voices to show, in order: places in the arrays. */
    public static List<Integer> order(Locale want, Locale[] locales, boolean[] needsNetwork, boolean[] installed, String[] names) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < locales.length; i++) if (!needsNetwork[i] && installed[i] && locales[i] != null) out.add(i);
        out.sort((a, b) -> {
            int near = Integer.compare(far(want, locales[a]), far(want, locales[b]));
            if (near != 0) return near;
            int place = place(want, locales[a]).compareToIgnoreCase(place(want, locales[b]));
            return near == 0 && far(want, locales[a]) > 0 && place != 0 ? place : names[a].compareTo(names[b]);
        });
        return out;
    }

    /** A name for each of {@code order}: "Voice 1" at home, "United Kingdom 1" next door, "French 1" abroad. */
    public static List<String> names(Locale want, Locale[] locales, List<Integer> order, String home) {
        List<String> out = new ArrayList<>();
        Map<String, Integer> count = new HashMap<>();
        for (int i : order) {
            String place = far(want, locales[i]) == 0 ? home : place(want, locales[i]);
            out.add(place + " " + count.merge(place, 1, Integer::sum));
        }
        return out;
    }

    private static int far(Locale want, Locale l) {
        if (!language(l).equals(language(want))) return 2;
        return country(l).equals(country(want)) || country(want).isEmpty() || country(l).isEmpty() ? 0 : 1;
    }

    private static String place(Locale want, Locale l) {
        String s = far(want, l) == 2 ? new Locale(language(l)).getDisplayLanguage(want) : new Locale("", country(l)).getDisplayCountry(want);
        return s.isEmpty() ? l.toLanguageTag() : s;
    }

    /** Some engines say "eng" and "USA" where the phone says "en" and "US". */
    private static String language(Locale l) {
        if (l.getLanguage().length() != 3) return l.getLanguage();
        for (String two : Locale.getISOLanguages()) {
            try {
                if (new Locale(two).getISO3Language().equals(l.getLanguage())) return two;
            } catch (MissingResourceException ignored) { }
        }
        return l.getLanguage();
    }

    private static String country(Locale l) {
        if (l.getCountry().length() != 3) return l.getCountry();
        for (String two : Locale.getISOCountries()) {
            try {
                if (new Locale("", two).getISO3Country().equals(l.getCountry())) return two;
            } catch (MissingResourceException ignored) { }
        }
        return l.getCountry();
    }
}
