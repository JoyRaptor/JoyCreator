package com.fadcam.ui.library;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.OverlayNavUtil;
import com.guardanis.applock.AppLock;
import com.guardanis.applock.dialogs.UnlockDialogBuilder;

/**
 * App lock on the Library (12-09). The classic Records screen asked for the app lock before showing
 * recordings; when every door moved to the Library the lock was left behind, so a locked phone's
 * recordings were open to anyone. Same rule as before: once unlocked, the rest of this app session
 * stays unlocked; Cancel closes the Library.
 */
final class LibraryLock {

    private boolean asking;

    /** True when the Library may show now; otherwise hides it and asks. */
    boolean admit(@NonNull Fragment f, @NonNull Runnable onUnlocked) {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(f.requireContext());
        View root = f.getView();
        if (!prefs.isAppLockEnabled() || prefs.isAppLockSessionUnlocked()
                || !AppLock.isEnrolled(f.requireContext())) {
            if (root != null) root.setVisibility(View.VISIBLE);
            return true;
        }
        if (root != null) root.setVisibility(View.INVISIBLE);
        if (asking) return false;
        asking = true;
        new UnlockDialogBuilder(f.requireActivity())
                .onUnlocked(() -> {
                    asking = false;
                    prefs.setAppLockSessionUnlocked(true);
                    if (!f.isAdded()) return;
                    View v = f.getView();
                    if (v != null) v.setVisibility(View.VISIBLE);
                    onUnlocked.run();
                })
                .onCanceled(() -> {
                    asking = false;
                    if (f.isAdded()) OverlayNavUtil.dismiss(f.requireActivity());
                })
                .show();
        return false;
    }
}
