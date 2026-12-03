package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/** The AI-app buttons this person kept, and the offers they said no to: on the phone only ({@link AiApps}). */
public final class AiAppStore {
    private AiAppStore() { }

    private static final String PREFS = "joybot_ai_apps";

    @NonNull public static String kept(@NonNull Context c) { return p(c).getString("kept", ""); }
    @NonNull public static String declined(@NonNull Context c) { return p(c).getString("declined", ""); }
    public static void setKept(@NonNull Context c, @NonNull String v) { p(c).edit().putString("kept", v).apply(); }
    public static void setDeclined(@NonNull Context c, @NonNull String v) { p(c).edit().putString("declined", v).apply(); }

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
