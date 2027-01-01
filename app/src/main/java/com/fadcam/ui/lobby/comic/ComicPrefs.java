package com.fadcam.ui.lobby.comic;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/** What the person chose about the lobby's page. All of it travels with the settings backup. */
public final class ComicPrefs {

    private ComicPrefs() {}

    static SharedPreferences of(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences("lobby_comic", Context.MODE_PRIVATE);
    }

    /** The page of panels, or the lobby as it was. */
    public static boolean on(@NonNull Context c) { return of(c).getBoolean("on", true); }

    public static void setOn(@NonNull Context c, boolean on) { of(c).edit().putBoolean("on", on).apply(); }

    /** The room used last stands in the big panel; otherwise every room keeps its place. */
    public static boolean lastFirst(@NonNull Context c) { return of(c).getBoolean("last_first", false); }

    public static void setLastFirst(@NonNull Context c, boolean on) { of(c).edit().putBoolean("last_first", on).apply(); }

    @NonNull public static String lastRoom(@NonNull Context c) { return of(c).getString("last_room", ""); }

    public static void entered(@NonNull Context c, @NonNull String key) { of(c).edit().putString("last_room", key).apply(); }
}
