package com.fadcam.ui.player;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;

/**
 * Which player opens a video from the Library: Joy Creator's own (the default since REB-REC, 12-10) or the classic
 * one, kept selectable in Settings &gt; Video player while the new one proves itself (keep the old behaviour selectable).
 */
public final class PlayerChoice {

    public static final String KEY = "player_use_classic";

    private PlayerChoice() {}

    public static boolean classic(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.getBoolean(KEY, false);
    }

    public static void setClassic(@NonNull Context c, boolean on) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putBoolean(KEY, on).apply();
    }
}
