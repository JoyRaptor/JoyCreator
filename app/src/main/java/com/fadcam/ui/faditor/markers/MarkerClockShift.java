package com.fadcam.ui.faditor.markers;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.Timeline;

import java.util.Map;

/**
 * STU-5h: timeline marks move with the footage when the project's clock changes.
 *
 * <p>Marks live in their own sidecar at absolute editor times, so the overlap migration
 * ({@code OverlapMigration}: clips overlap at a transition, every clip after it starts a blend earlier) moved
 * every layer but left the marks where they were: a mark after a transition landed up to one blend late.
 * Each mark now travels by the same delta an unanchored layer at its time travels
 * ({@link Timeline#unanchoredDeltaAt}): the clip whose old span held it. A region's two ends move
 * separately, so one spanning a transition still covers the same footage.</p>
 *
 * <p>Pure. tools/jvm-harness/MarkerClockShiftTest.</p>
 */
public final class MarkerClockShift {

    private MarkerClockShift() { }

    /**
     * Move every mark in {@code state} from the clock described by {@code startsBefore} to the one in
     * {@code startsAfter} (clip id to start, ms). Returns true if anything moved.
     */
    public static boolean apply(@NonNull MarkerWorkspace.State state,
                                @NonNull Map<String, Long> startsBefore,
                                @NonNull Map<String, Long> startsAfter) {
        boolean moved = false;
        for (MarkerWorkspace.Point p : state.points) {
            if (p == null) continue;
            long d = Timeline.unanchoredDeltaAt(p.timeMs, startsBefore, startsAfter);
            if (d == 0L) continue;
            p.timeMs = Math.max(0L, p.timeMs + d);
            moved = true;
        }
        for (MarkerWorkspace.Region r : state.regions) {
            if (r == null) continue;
            long di = Timeline.unanchoredDeltaAt(r.inMs, startsBefore, startsAfter);
            long dout = Timeline.unanchoredDeltaAt(r.outMs, startsBefore, startsAfter);
            if (di == 0L && dout == 0L) continue;
            r.inMs = Math.max(0L, r.inMs + di);
            r.outMs = Math.max(r.inMs, r.outMs + dout);
            moved = true;
        }
        return moved;
    }
}
