package com.fadcam.ui.faditor.sprite;

/**
 * P059: which frames of a clip become a sheet: the part of it, how many are taken evenly along that part, and the ones
 * left out by hand. The dialog shows exactly the moments the sheet is made of, because both ask here. Pure Java.
 */
public final class VideoPick {
    public long fromMs;
    /** 0: to the end of the clip. */
    public long toMs;
    public int frames = 12;
    /** By place among the {@link #frames}; null: none left out. */
    public boolean[] out;

    public VideoPick() {}

    /** Another part or another count: the frames are others, so none is left out any more. */
    public void take(long fromMs, long toMs, int frames) {
        this.fromMs = fromMs;
        this.toMs = toMs;
        this.frames = VideoFramePlan.clampCount(frames);
        out = null;
    }

    private long end(long durationMs) {
        return toMs <= fromMs ? durationMs : Math.min(toMs, durationMs);
    }

    /** All the moments, the ones left out too. */
    public long[] all(long durationMs) {
        return VideoFramePlan.timesUs(fromMs, end(durationMs), frames);
    }

    /** The moments the sheet is made of. */
    public long[] timesUs(long durationMs) {
        return VideoFramePlan.without(all(durationMs), out);
    }

    /** The speed of the clip itself; a frame left out closes the gap. */
    public float fps(long durationMs) {
        return VideoFramePlan.fps(frames, end(durationMs) - fromMs);
    }

    public boolean isOut(int i) {
        return out != null && i < out.length && out[i];
    }

    /** Leaves one out, or takes it back in. False: it is the last one, which has to stay. */
    public boolean flip(int i) {
        if (i < 0 || i >= frames) return false;
        if (out == null) out = new boolean[frames];
        if (!out[i] && kept() <= 1) return false;
        out[i] = !out[i];
        return true;
    }

    public int kept() {
        int n = frames;
        for (int i = 0; out != null && i < out.length; i++) if (out[i]) n--;
        return n;
    }

    public VideoPick copy() {
        VideoPick p = new VideoPick();
        p.fromMs = fromMs;
        p.toMs = toMs;
        p.frames = frames;
        p.out = out == null ? null : out.clone();
        return p;
    }
}
