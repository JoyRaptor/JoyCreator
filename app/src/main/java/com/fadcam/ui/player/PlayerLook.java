package com.fadcam.ui.player;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;

/**
 * How the player looks, as the person set it with Joybot (PLAY-g4, owner's picks 12-29): graffiti or black around the
 * film, the film's own light spilling over it, the slanted or the round play buttons, Studio's coloured sound wave or
 * the old one, and the scissors on screen. Kept for every film.
 */
public final class PlayerLook {

    private PlayerLook() {}

    private static SharedPreferences prefs(@NonNull Context c) { return SharedPreferencesManager.getInstance(c).sharedPreferences; }

    public static boolean on(@NonNull Context c, @NonNull LookPart p) { return prefs(c).getBoolean("player_look_" + p.word, p.usual); }

    static void set(@NonNull Context c, @NonNull LookPart p, boolean on) { prefs(c).edit().putBoolean("player_look_" + p.word, on).apply(); }
}
