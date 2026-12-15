package com.fadcam.ui.faditor.model;

/**
 * STU-8t: which lane a NEW object goes into. The lane the user touched last comes first, if the object fits there
 * at its time for its length; if it does not, the nearest lane above that is free; if none is free, a new lane on
 * top. With no lane touched yet, the lanes are tried from the top down (what every add path did before), so a fresh
 * project behaves as it always did.
 *
 * <p>Lanes are numbered from the TOP: 0 is the top lane. "Free" is {@link LaneRules#canOccupy}: touching end to
 * start is not an overlap, an end at or before the start runs on to the end of the project. Pure Java, no side
 * effects, tested off the phone ({@code tools/jvm-harness/run-lanepick.sh}).</p>
 */
public final class LanePick {
    private LanePick() {}

    /** "No lane": as the last-touched lane it means none was touched; as the answer it means make a new lane on top. */
    public static final int NONE = -1;

    /**
     * @param lastTouchedLane the lane touched last (0 = top), or {@link #NONE}; one out of range counts as none
     * @param startMs         where the new object starts
     * @param endMs           where it ends ({@link LaneRules#OPEN_END} or an end at/before the start = to the end)
     * @param laneStartMs     per lane, the starts of the objects already in it
     * @param laneEndMs       per lane, their ends, same order
     * @return the lane to use (0 = top), or {@link #NONE} to make a new lane on top
     */
    public static int pick(int lastTouchedLane, long startMs, long endMs,
                           long[][] laneStartMs, long[][] laneEndMs) {
        final int n = Math.min(laneStartMs.length, laneEndMs.length);
        if (lastTouchedLane >= 0 && lastTouchedLane < n) {
            // the lane he touched, then the nearest one above it that is free (never one below)
            for (int i = lastTouchedLane; i >= 0; i--) {
                if (LaneRules.canOccupy(startMs, endMs, laneStartMs[i], laneEndMs[i])) return i;
            }
            return NONE;
        }
        for (int i = 0; i < n; i++) {
            if (LaneRules.canOccupy(startMs, endMs, laneStartMs[i], laneEndMs[i])) return i;
        }
        return NONE;
    }
}
