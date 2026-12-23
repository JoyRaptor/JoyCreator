package com.fadcam.ui.faditor.audio.live;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/** How the preview plays the sound lanes: all in one mix that follows the film, or as before, a player for each piece. */
public final class LiveLanesSetting {
    private static final String PREFS = "studio_sound", ONE_MIX = "lanes_in_one_mix";
    /** What it is until somebody chooses. */
    public static final boolean BY_ITSELF = false;

    private LiveLanesSetting() { }

    private static SharedPreferences sp(@NonNull Context c) { return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    public static boolean oneMix(@NonNull Context c) { return sp(c).getBoolean(ONE_MIX, BY_ITSELF); }

    /**
     * Before a preview player is made: whether its clock is set right after a stall (the patched library reads this). By itself
     * it asks Android every ten seconds what is really heard and guesses in between: after a stall of a tenth of a second the
     * film's picture and the lanes were off by that for seconds (120 cuts, Note 9, 12-23). Asking twice a second instead made
     * it worse where the answers are noisy (2 GB emulator). As before when the setting is off.
     */
    public static void tellPlayers(@NonNull Context c) { System.setProperty("joycreator.audio.clock.after.stalls", String.valueOf(oneMix(c))); }

    public static void setOneMix(@NonNull Context c, boolean v) { sp(c).edit().putBoolean(ONE_MIX, v).apply(); }
}
