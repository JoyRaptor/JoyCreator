package com.fadcam.ui.faditor.pick;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * How picking several things works for this person (UX-GRP). Kept per phone, like the snap settings. Every choice
 * starts at what the app already does: hold opens the drawer (owner 09-23), actions sit above a selection.
 */
public final class PickSettings {

    private static final String PREFS = "studio_pick";
    private static final String HOLD_PICKS = "hold_picks", BAR_BY_THUMB = "bar_by_thumb", BOX_FULL = "box_full";

    private PickSettings() { }

    private static SharedPreferences sp(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Holding something on the timeline picks it, instead of opening its drawer. */
    public static boolean holdPicks(@NonNull Context c) { return sp(c).getBoolean(HOLD_PICKS, false); }

    public static void setHoldPicks(@NonNull Context c, boolean v) { sp(c).edit().putBoolean(HOLD_PICKS, v).apply(); }

    /** The buttons for what is picked sit at the bottom by the thumb, instead of above it on the picture. */
    public static boolean barByThumb(@NonNull Context c) { return sp(c).getBoolean(BAR_BY_THUMB, false); }

    public static void setBarByThumb(@NonNull Context c, boolean v) { sp(c).edit().putBoolean(BAR_BY_THUMB, v).apply(); }

    /** A box takes only what is fully inside it, instead of everything it touches. */
    public static boolean boxFullOnly(@NonNull Context c) { return sp(c).getBoolean(BOX_FULL, false); }

    public static void setBoxFullOnly(@NonNull Context c, boolean v) { sp(c).edit().putBoolean(BOX_FULL, v).apply(); }
}
