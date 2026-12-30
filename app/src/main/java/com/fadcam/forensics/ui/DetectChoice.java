package com.fadcam.forensics.ui;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.fadcam.SharedPreferencesManager;

/**
 * Which of Detect's pages open: Joy Creator's own or the classic ones, which stay selectable from Detect's menu until the
 * owner says they may go (keep the old behaviour selectable; the house pattern of {@code ui/player/PlayerChoice}).
 *
 * <p>Two choices, each with its usual answer in one constant: the photo wall, and the pages around it (the activity
 * summary, the export, the menu and a picture's details).</p>
 */
public final class DetectChoice {

    /** The gallery that opens when the person has not chosen: the classic one, until the owner has picked a wall (FR1-d4). */
    public static final boolean NEW_WALL_BY_DEFAULT = false;
    /** The pages around it when the person has not chosen: our own (FR1-d5, d6, d7). */
    public static final boolean CLASSIC_PAGES_BY_DEFAULT = false;

    public static final String KEY_WALL = "detect_wall_new", KEY_PAGES = "detect_pages_classic";

    private DetectChoice() {}

    public static boolean newWall(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.getBoolean(KEY_WALL, NEW_WALL_BY_DEFAULT);
    }

    public static void setNewWall(@NonNull Context c, boolean on) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putBoolean(KEY_WALL, on).apply();
    }

    public static boolean classicPages(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.getBoolean(KEY_PAGES, CLASSIC_PAGES_BY_DEFAULT);
    }

    public static void setClassicPages(@NonNull Context c, boolean on) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putBoolean(KEY_PAGES, on).apply();
    }

    /** What happened when: the page the person chose. */
    @NonNull public static Fragment activity(@NonNull Context c) {
        return classicPages(c) ? new ForensicsInsightsFragment() : new ActivityPageFragment();
    }

    /** All pictures as one file: the page the person chose. */
    @NonNull public static Fragment export(@NonNull Context c) {
        return classicPages(c) ? new ForensicsExportCenterFragment() : new MomentExportFragment();
    }
}
