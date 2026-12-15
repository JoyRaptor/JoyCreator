package com.fadcam.ui.faditor.model;

/**
 * STU-8 C-2: ONE answer to "may this object sit in that lane over that time", for every path that puts an object
 * in a lane WITHOUT a finger dragging it there: the "Up a lane" / "Down a lane" chips, the lane nudge, and anything
 * later that moves by button or by Joybot. A drag has its own resolver (it has to find the nearest free place as
 * the finger moves); the buttons had no test at all, so one tap could stack two objects on one lane, where the
 * upper one hid the lower one's handles (owner 12-13).
 *
 * <p>The rule is the timeline's own ({@code Timeline.rangesOverlap}): two half-open ranges overlap when each starts
 * before the other ends; butting end to start is not an overlap. An end at or before its start means "runs on to
 * the end of the project", as the lanes read it. Plain Java, tested off the phone
 * ({@code tools/jvm-harness/run-lanerules.sh}).</p>
 */
public final class LaneRules {
    private LaneRules() {}

    /** An end that means "runs on to the end of the project". */
    public static final long OPEN_END = Long.MAX_VALUE;

    /** Whether two objects' time ranges overlap (touching end to start does not count). */
    public static boolean overlaps(long aStartMs, long aEndMs, long bStartMs, long bEndMs) {
        return aStartMs < end(aStartMs, aEndMs) && bStartMs < end(bStartMs, bEndMs)
                && aStartMs < end(bStartMs, bEndMs) && bStartMs < end(aStartMs, aEndMs);
    }

    /**
     * The first object already in the lane that {@code startMs..endMs} would overlap.
     *
     * @param laneStartMs the starts of the objects in the lane (the moving object itself left out)
     * @param laneEndMs   their ends, same order
     * @return its index, or -1 when the lane is free over that time
     */
    public static int firstBlocker(long startMs, long endMs, long[] laneStartMs, long[] laneEndMs) {
        final int n = Math.min(laneStartMs.length, laneEndMs.length);
        for (int i = 0; i < n; i++) {
            if (overlaps(startMs, endMs, laneStartMs[i], laneEndMs[i])) return i;
        }
        return -1;
    }

    /** Whether an object over {@code startMs..endMs} may be put in a lane holding these objects. */
    public static boolean canOccupy(long startMs, long endMs, long[] laneStartMs, long[] laneEndMs) {
        return firstBlocker(startMs, endMs, laneStartMs, laneEndMs) < 0;
    }

    /**
     * The row a one-lane step lands on: the row above ({@code up}) or below the object's own, or -1 when the object
     * is not on any row, or is already on the top or bottom one. Row 0 is the top lane.
     */
    public static int neighbourRow(int row, int laneCount, boolean up) {
        if (row < 0 || row >= laneCount) return -1;
        final int target = row + (up ? -1 : 1);
        return target < 0 || target >= laneCount ? -1 : target;
    }

    private static long end(long startMs, long endMs) {
        return endMs <= startMs ? OPEN_END : endMs;
    }
}
