package com.fadcam.ui.lobby;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * The person's choice of how the lobby's Recent work row is filled ({@link RecentSlots.Mode}): one of each kind first
 * (the default), or the newest ten of everything as before (DOOR-2, DR2-c). Set from Settings, Appearance.
 */
public final class RecentsPrefs {

    private static final String PREFS = "lobby_recents";
    private static final String MODE = "mode";

    private RecentsPrefs() {}

    private static SharedPreferences p(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @NonNull
    public static RecentSlots.Mode mode(@NonNull Context c) {
        return RecentSlots.mode(p(c).getString(MODE, null));
    }

    public static void setMode(@NonNull Context c, @NonNull RecentSlots.Mode m) {
        p(c).edit().putString(MODE, m.name()).apply();
    }
}
