package com.fadcam.ui.dialogkit;

import android.app.Activity;

/** Keeps the banner it was asked to show; the same call as the app's own. */
public final class JoyBanner {
    public enum Kind { INFO }

    public static final long LONG_MS = 3500L;

    public static CharSequence words, button;
    public static long stays;
    public static Runnable press;

    public static void show(Activity a, CharSequence says, Kind kind, long ms, CharSequence action, Runnable onAction,
                            CharSequence action2, Runnable onAction2, float liftDp) {
        words = says;
        stays = ms;
        button = action2;
        press = onAction2;
    }
}
