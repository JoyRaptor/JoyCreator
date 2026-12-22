package com.fadcam.ui.window;

import androidx.annotation.NonNull;
import androidx.core.view.WindowInsetsCompat;

/**
 * How far a bottom dock rises to clear the keyboard: the part of the keyboard the system bars do not
 * already cover. One rule for every Android version.
 *
 * <p>The Library and Settings used to work this out from the platform's "stable" inset on Android 10
 * and older. That inset arrives as 0 there, so with the keyboard DOWN the dock floated a whole
 * navigation bar above its place, with a strip of the list showing under it (edge hunt 12-22). The
 * androidx insets compare against the window's own root insets instead, and say 0.
 */
public final class KeyboardLift {
    private KeyboardLift() { }

    public static int of(@NonNull WindowInsetsCompat insets) {
        return Math.max(0, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                - insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom);
    }
}
