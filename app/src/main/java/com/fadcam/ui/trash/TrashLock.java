package com.fadcam.ui.trash;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;

import com.fadcam.SharedPreferencesManager;
import com.guardanis.applock.AppLock;
import com.guardanis.applock.dialogs.UnlockDialogBuilder;

/**
 * The app lock, kept as the classic Trash keeps it: with the lock on, nothing deleted shows until it
 * is unlocked, and cancelling the unlock closes the screen.
 */
public final class TrashLock {

    private TrashLock() {}

    /** The app lock is on and not yet opened. Same session rule as the Library (LibraryLock): one unlock opens the app until it restarts. */
    public static boolean locked(@NonNull android.content.Context c) {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(c);
        return prefs.isAppLockEnabled() && !prefs.isAppLockSessionUnlocked() && AppLock.isEnrolled(c);
    }

    static void gate(@NonNull FragmentActivity a, @NonNull View content, @NonNull Runnable onCancel) {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(a);
        if (!locked(a)) {
            content.setVisibility(View.VISIBLE);
            return;
        }
        content.setVisibility(View.INVISIBLE);
        new UnlockDialogBuilder(a)
                .onUnlocked(() -> {
                    prefs.setAppLockSessionUnlocked(true);
                    content.setVisibility(View.VISIBLE);
                })
                .onCanceled(onCancel::run)
                .show();
    }
}
