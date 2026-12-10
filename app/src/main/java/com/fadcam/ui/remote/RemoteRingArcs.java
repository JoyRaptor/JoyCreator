package com.fadcam.ui.remote;

/**
 * The Remote ring's three readout arcs (owner 12-10): this phone's battery, storage and memory as three segments of
 * ONE ring, starting at the top and going clockwise, with a small gap between them. Plain Java so the JVM harness can
 * test it; the view only draws what this says.
 */
public final class RemoteRingArcs {

    private RemoteRingArcs() {}

    public static final int BATTERY = 0, STORAGE = 1, MEMORY = 2;
    static final float GAP_DEG = 12f;
    static final float SLOT_DEG = 120f;

    /** One segment: where it starts (canvas degrees, 0 = 3 o'clock, clockwise), its full sweep, how much is filled. */
    public static final class Arc {
        public final float startDeg, fullSweepDeg, filledSweepDeg;
        /** The share that is good (battery left, storage free, memory free), 0 to 1: it picks the colour. */
        public final float good;

        Arc(float startDeg, float fullSweepDeg, float filledSweepDeg, float good) {
            this.startDeg = startDeg;
            this.fullSweepDeg = fullSweepDeg;
            this.filledSweepDeg = filledSweepDeg;
            this.good = good;
        }
    }

    /**
     * @param batteryLeft  battery level, 0 to 1
     * @param storageUsed  storage used, 0 to 1 (drawn as how full it is)
     * @param memoryUsed   memory used, 0 to 1
     */
    public static Arc[] arcs(float batteryLeft, float storageUsed, float memoryUsed) {
        float[] fill = {clamp(batteryLeft), clamp(storageUsed), clamp(memoryUsed)};
        float[] good = {fill[0], 1f - fill[1], 1f - fill[2]};
        Arc[] out = new Arc[3];
        for (int i = 0; i < 3; i++) {
            float full = SLOT_DEG - GAP_DEG;
            out[i] = new Arc(-90f + i * SLOT_DEG + GAP_DEG / 2f, full, full * fill[i], good[i]);
        }
        return out;
    }

    static float clamp(float v) {
        if (Float.isNaN(v)) return 0f;
        return Math.max(0f, Math.min(1f, v));
    }
}
