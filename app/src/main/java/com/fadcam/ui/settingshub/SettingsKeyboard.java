package com.fadcam.ui.settingshub;

import android.app.Activity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;

/**
 * Keeping the search field above the keyboard, as the Library does (copied from
 * {@code LibraryFragment}, which was checked on the Note 9's Android 10): the window resizes while
 * the hub is up, and the dock is lifted by however much of the keyboard the system bars do not
 * already cover.
 */
final class SettingsKeyboard {

    interface Lift {
        /** How far the dock now sits above its resting place, in px (0 with the keyboard down). */
        void onLift(int px);
    }

    /** The window's keyboard mode before the hub took over; -1 when it has not. */
    private int previousMode = -1;

    /**
     * The search field sits at the bottom; with the host window's own mode (pan, or nothing) the
     * keyboard covered it and you typed blind. Resize while the hub is resumed.
     */
    void takeOver(@NonNull Activity a) {
        Window w = a.getWindow();
        previousMode = w.getAttributes().softInputMode;
        w.setSoftInputMode((previousMode & ~WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    /** Put the host's own mode back when the hub leaves. */
    void giveBack(Activity a) {
        if (previousMode != -1 && a != null) a.getWindow().setSoftInputMode(previousMode);
        previousMode = -1;
    }

    /**
     * Keep {@code dock} above the keyboard (KeyboardLift). */
    static void liftOver(@NonNull View root, @NonNull View dock, @NonNull Lift lift) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int px = com.fadcam.ui.window.KeyboardLift.of(insets);
            dock.setTranslationY(-px);
            lift.onLift(px);
            return insets;
        });
    }
}
