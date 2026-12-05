package com.fadcam.ui.lobby.hero;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * What the rooms need to know about the lobby's hero card (HERO-1): its real pixel size, which the lobby remembers
 * each time it lays the card out, so a room makes its clip at exactly that size (sharp, never stretched); and the
 * person's choice of what the hero plays ({@link HeroPick.Mode}, the old behaviour kept selectable).
 */
public final class HeroPrefs {

    private static final String PREFS = "lobby_hero";
    private static final String W = "card_w", H = "card_h", MODE = "mode";
    /** Wider than this costs the encoder and the decoder without a visible gain on a phone card. */
    public static final int MAX_W = 1280;
    /** The clip's frame rate (owner's plan: smooth, 30 a second). */
    public static final int FPS = 30;

    private HeroPrefs() {}

    private static SharedPreferences p(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The lobby laid its hero card out at {@code w} x {@code h} pixels. */
    public static void rememberCard(@NonNull Context c, int w, int h) {
        if (w <= 0 || h <= 0) return;
        SharedPreferences p = p(c);
        if (p.getInt(W, 0) == w && p.getInt(H, 0) == h) return;
        p.edit().putInt(W, w).putInt(H, h).apply();
    }

    /** The clip's size: the card's real size (capped, even sides); a sensible default before the lobby has been seen. */
    @NonNull
    public static int[] clipSize(@NonNull Context c) {
        SharedPreferences p = p(c);
        return HeroPick.clipSize(p.getInt(W, 0), p.getInt(H, 0), MAX_W);
    }

    @NonNull
    public static HeroPick.Mode mode(@NonNull Context c) {
        return HeroPick.mode(p(c).getString(MODE, null));
    }

    public static void setMode(@NonNull Context c, @NonNull HeroPick.Mode m) {
        p(c).edit().putString(MODE, m.name()).apply();
    }
}
