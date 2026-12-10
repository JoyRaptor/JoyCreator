package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * P074: which language Joybot talks in. Settings, Joybot's language: Automatic (the phone's language, the default) or
 * one chosen language. The chat adds {@link #promptLine(Context)} to what it tells the AI. The rules are in
 * {@link JoybotLanguageWords} (pure Java, tested off device).
 */
public final class JoybotLanguage {

    private static final String FILE = "joybot_language";
    private static final String KEY = "language";

    private JoybotLanguage() {}

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** The stored choice: {@link JoybotLanguageWords#AUTO} or a language tag. */
    @NonNull
    public static String choice(@NonNull Context c) {
        String s = prefs(c).getString(KEY, JoybotLanguageWords.AUTO);
        return s == null ? JoybotLanguageWords.AUTO : s;
    }

    public static void setChoice(@NonNull Context c, @NonNull String tag) {
        prefs(c).edit().putString(KEY, tag).apply();
    }

    /** The language Joybot talks in now. */
    @NonNull
    public static String resolved(@NonNull Context c) {
        return JoybotLanguageWords.resolve(choice(c), Locale.getDefault().toLanguageTag());
    }

    /** The system prompt's language line; empty when Joybot talks English. */
    @NonNull
    public static String promptLine(@NonNull Context c) {
        return JoybotLanguageWords.promptLine(resolved(c));
    }
}
