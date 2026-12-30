package com.fadcam.ui.player;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;

/**
 * How the player looks, as the person set it with Joybot (PLAY-g4, owner's picks 12-29): graffiti or black around the
 * film, the film's own light spilling over it, the slanted or the round play buttons, Studio's coloured sound wave or
 * the old one, and the scissors on screen. Kept for every film. {@link #before} is the look it had until 12-29.
 */
public final class PlayerLook {

    private PlayerLook() {}

    private static SharedPreferences prefs(@NonNull Context c) { return SharedPreferencesManager.getInstance(c).sharedPreferences; }

    public static boolean on(@NonNull Context c, @NonNull LookPart p) { return prefs(c).getBoolean("player_look_" + p.word, p.usual); }

    static void set(@NonNull Context c, @NonNull LookPart p, boolean on) { prefs(c).edit().putBoolean("player_look_" + p.word, on).apply(); }

    private static final LookPart[] BEFORE = {LookPart.GRAFFITI, LookPart.AMBIENT, LookPart.OLD_WAVE};
    private static final String KEPT = "player_look_kept_";

    /**
     * The look it had before 12-29: play over the middle of the film, black around it, the old wave. Each of these can
     * still be changed on its own. Off gives back what the person had when it was turned on.
     */
    public static void before(@NonNull Context c, boolean on) {
        if (on(c, LookPart.MIDDLE) == on) return;
        SharedPreferences.Editor e = prefs(c).edit().putBoolean("player_look_" + LookPart.MIDDLE.word, on);
        for (LookPart p : BEFORE) {
            if (on) e.putBoolean(KEPT + p.word, on(c, p)).putBoolean("player_look_" + p.word, p == LookPart.OLD_WAVE);
            else e.putBoolean("player_look_" + p.word, prefs(c).getBoolean(KEPT + p.word, p.usual)).remove(KEPT + p.word);
        }
        e.apply();
    }
}
