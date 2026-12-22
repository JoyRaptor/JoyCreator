package com.fadcam.ui.faditor.transcript;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

/**
 * Room for the word drawer above the transcript. The drawer drops down over the top of the window and is see-through, so
 * its chips stood on the transcript's own row (Commit, search, the magnet) and neither could be read or tapped (Note 9,
 * 12-22). While it is open the transcript starts below it; its words scroll as before.
 */
public final class WordBarRoom {

    private WordBarRoom() {}

    /** How far down the panel's own content must start: 0 when the drawer is shut or does not reach it. */
    public static int needed(boolean open, int drawerBottom, int panelTop) { return open ? Math.max(0, drawerBottom - panelTop) : 0; }

    /** @param open the drawer is dropped down over the top (not standing beside the picture on a wide window) */
    public static void give(@Nullable View drawer, @Nullable View panel, boolean open) {
        if (drawer == null || panel == null) return;
        Object kept = panel.getTag(R.id.word_scrub_drawer);
        int own = kept instanceof Integer ? (Integer) kept : panel.getPaddingTop();
        if (kept == null) panel.setTag(R.id.word_scrub_drawer, own);
        int top = own + needed(open, restingTop(drawer) + drawer.getHeight(), restingTop(panel));
        if (panel.getPaddingTop() == top) return;
        panel.setPadding(panel.getPaddingLeft(), top, panel.getPaddingRight(), panel.getPaddingBottom());
    }

    /** Where the view stands in the window once its slide is over. */
    private static int restingTop(@NonNull View v) {
        int[] at = new int[2];
        if (v.getParent() instanceof View) ((View) v.getParent()).getLocationInWindow(at);
        return at[1] + v.getTop();
    }
}
