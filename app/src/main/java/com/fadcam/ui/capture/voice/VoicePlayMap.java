package com.fadcam.ui.capture.voice;

import java.util.List;

/**
 * Take time to player time and back. The saved view plays a take's segments as a playlist, one
 * clipped item per segment; the player reports (item, position inside the clipped item) and the
 * screen speaks in take time. Pure.
 */
public final class VoicePlayMap {
    private final long[] starts;
    private final long[] lengths;
    private final long totalMs;

    public VoicePlayMap(List<VoiceSegment> plan) {
        starts = new long[plan.size()];
        lengths = new long[plan.size()];
        long at = 0;
        for (int i = 0; i < plan.size(); i++) {
            starts[i] = at;
            lengths[i] = plan.get(i).lengthMs();
            at += lengths[i];
        }
        totalMs = at;
    }

    public int size() { return starts.length; }

    public long lengthMs() { return totalMs; }

    /** Where item {@code i} starts in take time. */
    public long startOf(int i) { return starts[i]; }

    /** The item playing at take time {@code ms} (clamped); the end belongs to the last item. -1 when empty. */
    public int indexAt(long ms) {
        if (starts.length == 0) return -1;
        long t = Math.max(0, Math.min(ms, totalMs));
        for (int i = starts.length - 1; i > 0; i--) if (t >= starts[i]) return i;
        return 0;
    }

    /** How far into its item take time {@code ms} is. */
    public long offsetAt(long ms) {
        int i = indexAt(ms);
        if (i < 0) return 0;
        return Math.max(0, Math.min(ms, totalMs)) - starts[i];
    }

    /** Take time of the player at item {@code index}, {@code posMs} into it (kept inside that item). */
    public long toTake(int index, long posMs) {
        if (starts.length == 0) return 0;
        int i = Math.max(0, Math.min(index, starts.length - 1));
        return starts[i] + Math.max(0, Math.min(posMs, lengths[i]));
    }
}
