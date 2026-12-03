package com.fadcam.ui;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.fadcam.R;

/**
 * The one check every overlay door (Library, Settings, About, Recently deleted) makes before opening. A double tap on a
 * screen that is showing is ignored; a ghost of the same screen (in the stack under a hidden container) is cleared so
 * the tap still opens it. The decision itself is {@link OverlayOpenPlan}.
 */
public final class OverlayDoor {
    private OverlayDoor() {}

    /** True when the caller should open its screen now; false when it is already showing on top. */
    public static boolean admit(@NonNull FragmentActivity activity, @NonNull String tag) {
        FragmentManager fm = activity.getSupportFragmentManager();
        Fragment old = fm.findFragmentByTag(tag);
        View box = activity.findViewById(R.id.overlay_fragment_container);
        int plan = OverlayOpenPlan.decide(old != null,
                box != null && box.getVisibility() == View.VISIBLE,
                old != null && old == fm.findFragmentById(R.id.overlay_fragment_container));
        if (plan == OverlayOpenPlan.IGNORE) return false;
        if (plan == OverlayOpenPlan.CLEAR_THEN_OPEN && !fm.isStateSaved()) {
            fm.popBackStackImmediate(tag, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }
        return true;
    }
}
