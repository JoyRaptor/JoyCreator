package com.fadcam.gadgets;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * Which capture gadgets (P090) are on. One remembered on/off per gadget, in its own small prefs
 * file. The ids are the old "coming soon" ids, so the launch list, the side-menu rows and the
 * classic Settings cards all keep naming them the same way.
 */
public final class GadgetPrefs {

    public static final String FILE = "capture_gadgets";

    public static final String COMPASS = "compass";
    public static final String SOUND_METER = "sound_meter";
    /** The old "Clinometer" row: now the Level. */
    public static final String LEVEL = "clinometer";
    public static final String METAL = "metal_detector";

    /** Left to right on the picture. */
    public static final String[] ALL = {SOUND_METER, COMPASS, LEVEL, METAL};

    private GadgetPrefs() {}

    @NonNull
    public static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static String key(@NonNull String gadget) {
        return "on_" + gadget;
    }

    public static boolean isOn(@NonNull Context c, @NonNull String gadget) {
        return prefs(c).getBoolean(key(gadget), false);
    }

    public static void setOn(@NonNull Context c, @NonNull String gadget, boolean on) {
        prefs(c).edit().putBoolean(key(gadget), on).apply();
    }

    public static boolean anyOn(@NonNull Context c) {
        SharedPreferences p = prefs(c);
        for (String g : ALL) if (p.getBoolean(key(g), false)) return true;
        return false;
    }

    /** True for the four built gadgets (the other five old ids are still stubs). */
    public static boolean isGadget(String id) {
        if (id == null) return false;
        for (String g : ALL) if (g.equals(id)) return true;
        return false;
    }
}
