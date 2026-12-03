package com.fadcam.ui.faditor.export;

/**
 * What volume work an exported piece of a clip needs: a static level and/or a volume curve read from
 * where the piece starts on the clip's own clock (STU-E3). Pure, so a transition piece and a plain
 * clip piece decide it the same way and a host test can pin it.
 */
public final class ClipVolumePlan {
    public final float base;
    public final long[] times;
    public final float[] vols;
    public final long startMs;

    private ClipVolumePlan(float base, long[] times, float[] vols, long startMs) {
        this.base = base; this.times = times; this.vols = vols; this.startMs = startMs;
    }

    public static ClipVolumePlan of(float level, long[] times, float[] vols, long clipLocalStartMs) {
        boolean ok = times != null && vols != null && times.length > 0 && times.length == vols.length;
        return new ClipVolumePlan(level, ok ? times : null, ok ? vols : null, Math.max(0L, clipLocalStartMs));
    }

    public boolean hasEnvelope() { return times != null; }

    /** True when a volume processor must be added (a curve, or a level that is not 1). */
    public boolean needed() { return hasEnvelope() || Math.abs(base - 1.0f) >= 0.01f; }
}
