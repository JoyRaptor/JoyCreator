package com.fadcam.ui.dialogkit;

import android.app.Activity;

/** The same calls as the app's own; what is shown is kept in JoyBanner. */
public final class JoyToast {
    public static final int LENGTH_LONG = 1;

    private CharSequence words, button;
    private Runnable press;

    public static JoyToast makeText(Activity a, CharSequence words, int duration) {
        if (duration != LENGTH_LONG) throw new AssertionError("a long one");
        JoyToast t = new JoyToast();
        t.words = words;
        return t;
    }

    public JoyToast action2(CharSequence label, Runnable tap) {
        button = label;
        press = tap;
        return this;
    }

    public void show() {
        JoyBanner.words = words;
        JoyBanner.button = button;
        JoyBanner.press = press;
        JoyBanner.stays = JoyBanner.LONG_MS;
    }
}