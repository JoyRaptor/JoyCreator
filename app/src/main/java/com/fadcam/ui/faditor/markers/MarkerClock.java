package com.fadcam.ui.faditor.markers;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.OverlapMigration;
import com.fadcam.ui.faditor.model.Timeline;

/**
 * STU-5h: bookmarks and regions live in their own file, at absolute editor times, so the clock change of STU-5
 * choice A (clips overlapping at a transition, {@link OverlapMigration}) left them behind: a bookmark after a
 * transition in an older project landed up to one blend late. The file now says which clock its times were written
 * on; when that differs from the project's, every time moves with the footage under it, exactly like a layer.
 *
 * <p>A file from before this field ({@code overlapClock == null}) was written on the clock the project had on disk
 * before it opened: end to end when the project only moved onto the overlapping clock as it loaded
 * ({@code projectMovedOnLoad}), otherwise the project's own clock (nothing to move). Pure:
 * tools/jvm-harness/MarkerClockTest.</p>
 */
public final class MarkerClock {

    private MarkerClock() { }

    /** The clock {@code state}'s times were written on. */
    public static boolean writtenOn(@NonNull MarkerWorkspace.State state, @NonNull Timeline tl,
                                    boolean projectMovedOnLoad) {
        if (state.overlapClock != null) return state.overlapClock;
        return projectMovedOnLoad ? false : tl.isClipsOverlapAtTransitions();
    }

    /**
     * {@code state}'s marks on {@code tl}'s current clock: a new state when anything moved or the clock was not yet
     * recorded, else null (nothing to save).
     */
    @Nullable
    public static MarkerWorkspace.State onClockOf(@NonNull MarkerWorkspace.State state, @NonNull Timeline tl,
                                                  boolean projectMovedOnLoad) {
        boolean now = tl.isClipsOverlapAtTransitions();
        boolean from = writtenOn(state, tl, projectMovedOnLoad);
        if (from == now && state.overlapClock != null) return null;
        MarkerWorkspace.State next = state.copy();
        next.overlapClock = now;
        if (from == now || true) return next;   // FAIL-FIRST
        int n = next.points.size(), m = next.regions.size();
        long[] times = new long[n + 2 * m];
        for (int i = 0; i < n; i++) times[i] = next.points.get(i).timeMs;
        for (int j = 0; j < m; j++) {
            times[n + 2 * j] = next.regions.get(j).inMs;
            times[n + 2 * j + 1] = next.regions.get(j).outMs;
        }
        long[] moved = OverlapMigration.moveTimes(tl, from, times);
        for (int i = 0; i < n; i++) next.points.get(i).timeMs = moved[i];
        for (int j = 0; j < m; j++) {
            next.regions.get(j).inMs = moved[n + 2 * j];
            next.regions.get(j).outMs = Math.max(moved[n + 2 * j], moved[n + 2 * j + 1]);
        }
        return next;
    }
}
