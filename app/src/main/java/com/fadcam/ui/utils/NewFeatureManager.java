package com.fadcam.ui.utils;

import android.content.Context;

import com.fadcam.SharedPreferencesManager;

/** The "new" mark on a button: there until the person has opened what is behind it. */
public final class NewFeatureManager {

    private NewFeatureManager() { }

    public static boolean shouldShowBadge(Context c, String what) { return !SharedPreferencesManager.getInstance(c).getBoolean(key(what), false); }

    public static void markFeatureAsSeen(Context c, String what) { SharedPreferencesManager.getInstance(c).putBoolean(key(what), true); }

    /** Saved on people's phones under this name. */
    private static String key(String what) { return "badge_" + what + "_seen"; }
}
