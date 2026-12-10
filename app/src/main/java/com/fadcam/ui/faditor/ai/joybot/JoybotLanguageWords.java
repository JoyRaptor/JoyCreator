package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * P074, pure Java: the languages Joybot can be asked to talk in, and the line that tells the AI. The model writes the
 * replies, so a language is a sentence in the system prompt, not a translation table. Tool names, JSON and the app's
 * own button and screen names stay in English, because the app and the tools only understand those.
 * {@link JoybotLanguage} keeps the person's choice; {@code tools/jvm-harness/JoybotLanguageTest} holds these rules.
 */
public final class JoybotLanguageWords {

    /** The stored choice that follows the phone's own language. */
    public static final String AUTO = "auto";

    /** Language tag, its English name, its own name. English first; the rest by how many people speak them. */
    static final String[][] LANGUAGES = {
            {"en", "English", "English"},
            {"zh", "Chinese", "中文"},
            {"hi", "Hindi", "हिन्दी"},
            {"es", "Spanish", "Español"},
            {"fr", "French", "Français"},
            {"ar", "Arabic", "العربية"},
            {"bn", "Bengali", "বাংলা"},
            {"pt", "Portuguese", "Português"},
            {"ru", "Russian", "Русский"},
            {"ur", "Urdu", "اردو"},
            {"id", "Indonesian", "Bahasa Indonesia"},
            {"de", "German", "Deutsch"},
            {"ja", "Japanese", "日本語"},
            {"tr", "Turkish", "Türkçe"},
            {"ko", "Korean", "한국어"},
            {"vi", "Vietnamese", "Tiếng Việt"},
            {"it", "Italian", "Italiano"},
            {"pl", "Polish", "Polski"},
            {"nl", "Dutch", "Nederlands"},
            {"uk", "Ukrainian", "Українська"},
            // The app's own other languages (its values-el, -et, -ps), so Joybot speaks every one the app does.
            {"el", "Greek", "Ελληνικά"},
            {"et", "Estonian", "Eesti"},
            {"ps", "Pashto", "پښتو"},
    };

    private JoybotLanguageWords() {}

    /** Every choosable tag, AUTO first. */
    @NonNull
    public static String[] choices() {
        String[] out = new String[LANGUAGES.length + 1];
        out[0] = AUTO;
        for (int i = 0; i < LANGUAGES.length; i++) out[i + 1] = LANGUAGES[i][0];
        return out;
    }

    /** The language's own name ("Español"), or null for a tag Joybot does not offer. */
    @Nullable
    public static String ownName(@Nullable String tag) {
        String[] l = find(tag);
        return l == null ? null : l[2];
    }

    /**
     * The language Joybot talks in: the stored choice, or for AUTO (or anything unknown) the phone's language when it
     * is one Joybot offers, else English. [phone] is the phone's language tag ("es", "pt-BR", "zh-Hant-TW").
     */
    @NonNull
    public static String resolve(@Nullable String stored, @Nullable String phone) {
        if (stored != null && !AUTO.equals(stored) && find(stored) != null) return stored;
        String base = phone == null ? "" : phone.toLowerCase(Locale.ROOT).split("[-_]")[0];
        return find(base) != null ? base : "en";
    }

    /** The system prompt's language line for [tag]; empty for English (the prompt is already English). */
    @NonNull
    public static String promptLine(@NonNull String tag) {
        String[] l = find(tag);
        if (l == null || "en".equals(l[0])) return "";
        return "\nLanguage: always talk to the person in " + l[1] + " (" + l[2] + "), even though these instructions,"
                + " the project context and the app's labels are in English. Keep tool names, tool arguments and JSON"
                + " exactly as given, in English. When you name a button, room or menu, give its English name as it"
                + " appears on screen, with a short " + l[1] + " translation in brackets the first time."
                + " If the person writes to you in another language, answer in theirs.\n\n";
    }

    @Nullable
    private static String[] find(@Nullable String tag) {
        if (tag == null) return null;
        for (String[] l : LANGUAGES) if (l[0].equals(tag)) return l;
        return null;
    }
}
