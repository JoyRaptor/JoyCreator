package com.fadcam.fadrec.ui.fan;

import android.content.Context;
import android.content.SharedPreferences;

/** The floating recorder's own choices: which look, and how the fan's tab behaves. */
public final class FanLook {

    public static final String FAN = "look_fan", JOYBOT_TAB = "fan_joybot_tab", SLIDE = "fan_slide_open";
    /** The fan's own memory of "small bar"; the classic menu keeps its own. */
    public static final String SMALL_BAR = "fan_small_bar";

    private FanLook() { }

    public static SharedPreferences prefs(Context c) { return c.getSharedPreferences("fadrec_ui", Context.MODE_PRIVATE); }

    /** The fan, or the classic menu. The classic one stays until the owner has used the fan and says it is better. */
    public static boolean fan(Context c) { return prefs(c).getBoolean(FAN, true); }

    /** Joybot peeks out as the tab, or the slim black sliver. */
    public static boolean joybotTab(Context c) { return prefs(c).getBoolean(JOYBOT_TAB, false); }

    /** Sliding out of the tab opens the fan and picks where you let go. Off: a tap opens it and any drag moves the tab. */
    public static boolean slide(Context c) { return prefs(c).getBoolean(SLIDE, true); }

    public static void set(Context c, String key, boolean on) { prefs(c).edit().putBoolean(key, on).apply(); }
}
