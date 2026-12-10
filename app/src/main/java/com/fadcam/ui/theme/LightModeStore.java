package com.fadcam.ui.theme;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.StudioMode;

/**
 * P100 light mode: where the owner's moon / sun / phone choice and the light ground (paper white or warm off-white) are kept, and
 * the one place that applies them. The app's colours are chosen once, at start ({@link #applyAtStart}, first thing in the
 * Application), because many screens compute their colours when their class first loads. So a new choice takes effect on a
 * restart, and the restart is always ASKED for: never automatic, never while a drawing might be open unsaved. In "Phone" mode the
 * phone's own dark setting is read at each start.
 */
public final class LightModeStore {

    private static final String PREFS = "studio_mode", MODE = "mode", GROUND = "ground";

    private LightModeStore() {}

    @NonNull
    static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The stored switch position: dark (the default), light or phone. */
    @NonNull
    public static String mode(@NonNull Context c) {
        return StudioMode.mode(prefs(c).getString(MODE, StudioMode.DARK));
    }

    /** The stored light ground: paper (the default) or warm. */
    @NonNull
    public static String ground(@NonNull Context c) {
        return StudioMode.warm(prefs(c).getString(GROUND, StudioMode.PAPER)) ? StudioMode.WARM : StudioMode.PAPER;
    }

    /** True when the phone itself is in its dark setting. */
    public static boolean phoneIsDark(@NonNull Context c) {
        int night = c.getApplicationContext().getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Whether the stored choices would give the light palette right now. */
    public static boolean wantsLight(@NonNull Context c) {
        return StudioMode.light(mode(c), phoneIsDark(c));
    }

    /** First thing in the Application: set the palette from the stored choices. Dark unless light was chosen. */
    public static void applyAtStart(@NonNull Context app) {
        StudioMode.apply(mode(app), ground(app), phoneIsDark(app));
    }

    /** Keep a new choice. It shows after the next start (see {@link #restart}). */
    public static void save(@NonNull Context c, @NonNull String mode, @NonNull String ground) {
        prefs(c).edit().putString(MODE, StudioMode.mode(mode))
                .putString(GROUND, StudioMode.warm(ground) ? StudioMode.WARM : StudioMode.PAPER).commit();
    }

    /** True when what is showing differs from what the stored choices would give now (a restart would change the colours). */
    public static boolean differsFromShowing(@NonNull Context c) {
        boolean light = wantsLight(c);
        if (light != com.fadcam.ui.faditor.Studio.isLight()) return true;
        return light && StudioMode.warm(ground(c)) != com.fadcam.ui.faditor.Studio.isWarm();
    }

    /** Start the app again from its front door, so every screen draws with the new colours. Only after the person said yes. */
    public static void restart(@NonNull Activity a) {
        Intent in = a.getPackageManager().getLaunchIntentForPackage(a.getPackageName());
        if (in == null) return;
        in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        a.startActivity(in);
        a.finishAffinity();
        // Colours copied into screens when their class loaded only refresh in a fresh process.
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
