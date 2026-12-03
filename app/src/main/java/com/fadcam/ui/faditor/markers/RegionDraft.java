package com.fadcam.ui.faditor.markers;

/**
 * A half-made region (start flag and/or end flag dropped, not yet paired). It lives outside the
 * marks popup so closing the popup or tapping elsewhere never loses it. Finishing returns ONE new
 * state, so the finished region is a single undo step.
 */
public final class RegionDraft {
    private long inMs = -1;
    private long outMs = -1;

    public void setIn(long ms) { inMs = Math.max(0L, ms); }
    public void setOut(long ms) { outMs = Math.max(0L, ms); }
    public void clear() { inMs = outMs = -1; }
    public long inMs() { return inMs; }
    public long outMs() { return outMs; }
    public boolean isPending() { return inMs >= 0 || outMs >= 0; }
    public boolean isComplete() { return inMs >= 0 && outMs >= 0; }

    /** The flag already dropped, or -1. Used for drawing it and jumping to it. */
    public long pendingMs() { return inMs >= 0 ? inMs : outMs; }

    /**
     * New state with the region added (earlier flag = start, whichever was dropped first),
     * or null when not complete or zero-length. Does not change this draft or {@code base}.
     */
    public MarkerWorkspace.State finish(MarkerWorkspace.State base, String name, int color, long durationMs) {
        if (!isComplete() || inMs == outMs) return null;
        MarkerWorkspace.State next = base.copy();
        MarkerWorkspace.Region region = new MarkerWorkspace.Region(
                name, Math.min(inMs, outMs), Math.max(inMs, outMs), color);
        region.exportEnabled = true;
        next.regions.add(region);
        next.activeRegionId = region.id;
        next.normalize(durationMs);
        return next;
    }
}
