package com.fadcam.ui.faditor.audio;

import java.util.Locale;

/**
 * The plain rules behind a voiceover made from typed words (P073), free of Android so the
 * harness holds them: what gets spoken, what the clip is called, which voice speaks.
 */
public final class SpokenWords {

    private SpokenWords() {}

    /** Android's limit for one utterance ({@code TextToSpeech.getMaxSpeechInputLength()}). */
    public static final int MAX_CHARS = 4000;

    /**
     * The words to speak: whitespace runs become one space, ends trimmed, cut to
     * {@link #MAX_CHARS} at a word break when one is near.
     */
    public static String clean(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("\\s+", " ").trim();
        if (s.length() <= MAX_CHARS) return s;
        int cut = s.lastIndexOf(' ', MAX_CHARS);
        return (cut > MAX_CHARS - 200 ? s.substring(0, cut) : s.substring(0, MAX_CHARS)).trim();
    }

    /** A short clip label from the words: the first few, with an ellipsis when cut. */
    public static String label(String words, int maxChars) {
        String s = clean(words);
        if (s.length() <= maxChars) return s;
        int cut = s.lastIndexOf(' ', maxChars);
        return (cut > maxChars / 2 ? s.substring(0, cut) : s.substring(0, maxChars)) + "…";
    }

    /**
     * Which voice to use: one that is installed and needs no network, in the phone's own language
     * (same country first, then same language), else -1 (the caller says no offline voice is
     * installed rather than using an online one). Parallel arrays keep this free of Android's
     * Voice class.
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
