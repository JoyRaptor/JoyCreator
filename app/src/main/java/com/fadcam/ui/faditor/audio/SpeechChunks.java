package com.fadcam.ui.faditor.audio;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * P073: typed words cut into pieces the phone's speech engine takes in one go (it refuses input over its limit,
 * about 4000 characters). Cuts fall at the end of a sentence where possible, then at a comma or space, never inside a
 * word. Pure: tested by {@code tools/jvm-harness/run-voiceover.sh}.
 */
public final class SpeechChunks {

    private SpeechChunks() {}

    /** The text tidied (runs of spaces and line breaks become one space) and cut into pieces of at most {@code max}. */
    public static List<String> split(String text, int max) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String s = text.replaceAll("\\s+", " ").trim();
        if (max < 20) max = 20;
        while (s.length() > max) {
            int cut = lastBreak(s, max, ".!?");
            if (cut < max / 3) cut = lastBreak(s, max, ",;:");
            if (cut < max / 3) cut = s.lastIndexOf(' ', max);
            if (cut <= 0) cut = max;   // one enormous word: cut it, nothing else to do
            out.add(s.substring(0, cut).trim());
            s = s.substring(cut).trim();
        }
        if (!s.isEmpty()) out.add(s);
        return out;
    }

    /** Index just past the last of {@code marks} at or before {@code max} that is followed by a space (or the end). */
    private static int lastBreak(String s, int max, String marks) {
        for (int i = Math.min(max, s.length()) - 1; i > 0; i--) {
            if (marks.indexOf(s.charAt(i)) >= 0 && (i + 1 >= s.length() || s.charAt(i + 1) == ' ')) return i + 1;
        }
        return -1;
    }

    /** A short label from the first words ("Voiceover: Welcome to my channel…"), at most {@code maxChars}. */
    public static String label(String text, int maxChars) {
        String s = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        if (s.length() <= maxChars) return s;
        int sp = s.lastIndexOf(' ', maxChars - 1);
        return (sp > maxChars / 2 ? s.substring(0, sp) : s.substring(0, maxChars - 1)).trim() + "…";
    }

    /**
     * Which voice speaks: one that is installed and needs no network, in the phone's own language (same country
     * first, then same language), else -1, and the caller says no offline voice is installed rather than sending the
     * person's words to an online voice. Parallel arrays keep this free of Android's Voice class. (Rule from the
     * "Studio Voice" session's first take on P073, 12-10.)
     */
    public static int bestOffline(Locale want, Locale[] locales, boolean[] needsNetwork, boolean[] installed) {
        int sameLang = -1;
        for (int i = 0; i < locales.length; i++) {
            if (needsNetwork[i] || !installed[i] || locales[i] == null) continue;
            if (!locales[i].getLanguage().equals(want.getLanguage())) continue;
            if (locales[i].getCountry().equals(want.getCountry())) return i;
            if (sameLang < 0) sameLang = i;
        }
        return sameLang;
    }
}
