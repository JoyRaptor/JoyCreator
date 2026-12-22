package com.fadcam.ui.faditor.transcript;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

/**
 * Room for the transcript under a drawer that drops down over the top of the window. Those drawers are see-through, so the
 * word drawer's chips stood on the transcript's own row (Commit, search, the magnet), and its words showed through an
 * effect drawer's controls (Note 9, 12-22). While one is open the transcript starts below it; when that leaves no room to
 * read it steps aside, still open, and is back when the drawer goes.
 */
public final class WordBarRoom {

    private WordBarRoom() {}

    /** Too little of the transcript left to read. */
    public static final int STEP_ASIDE = -1;

    /**
     * How far down the panel's own content starts under drawers that reach down to {@code coveredTo} (0 = none), or
     * {@link #STEP_ASIDE} when less than {@code least} would be left of it.
     */
    public static int room(int coveredTo, int panelTop, int panelHeight, int least) {
        int down = Math.max(0, coveredTo - panelTop);
        return down > 0 && panelHeight > 0 && panelHeight - down < least ? STEP_ASIDE : down;
    }

    /** @param drawers the drawers dropped down over the top now; a null or one standing elsewhere is left out by the caller */
    public static void give(@Nullable View panel, int least, @NonNull View... drawers) {
        if (panel == null || panel.getVisibility() == View.GONE) return;
        int to = 0;
        for (View d : drawers) if (d != null) to = Math.max(to, restingTop(d) + d.getHeight());
        Object kept = panel.getTag(R.id.word_scrub_drawer);
        int own = kept instanceof Integer ? (Integer) kept : panel.getPaddingTop();
        if (kept == null) panel.setTag(R.id.word_scrub_drawer, own);
        int room = room(to, restingTop(panel), panel.getHeight(), least);
        panel.setVisibility(room == STEP_ASIDE ? View.INVISIBLE : View.VISIBLE);
        int top = own + Math.max(0, room);
        if (room != STEP_ASIDE && panel.getPaddingTop() != top)
            panel.setPadding(panel.getPaddingLeft(), top, panel.getPaddingRight(), panel.getPaddingBottom());
    }

    /** Where the view stands in the window once its slide is over. */
    private static int restingTop(@NonNull View v) {
        int[] at = new int[2];
        if (v.getParent() instanceof View) ((View) v.getParent()).getLocationInWindow(at);
        return at[1] + v.getTop();
    }
}
