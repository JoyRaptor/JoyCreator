package com.fadcam.fadrec;

/**
 * Pure maths for the screen recorder (no Android imports, so it runs in the JVM harness).
 * - recordingSize: the video size follows the screen's current orientation (width/height swap in landscape).
 * - coverCrop: a camera frame drawn into a bubble is scaled evenly and cropped, never stretched.
 * - needsConsent: Android's screen-capture consent is asked once, then the live projection is reused.
 */
public final class RecordingGeometry {
    public static final String AUTO = "auto";
    public static final String PORTRAIT = "portrait";
    public static final String LANDSCAPE = "landscape";

    private RecordingGeometry() {}

    /**
     * @param displayW current real display width in pixels (already rotated: wider than tall in landscape)
     * @param displayH current real display height
     * @param pref "auto" (follow the screen), "portrait" or "landscape" (forced); anything else = auto
     * @return {width, height}
     */
    public static int[] recordingSize(int displayW, int displayH, String pref) {
        int lo = Math.min(displayW, displayH);
        int hi = Math.max(displayW, displayH);
        if (LANDSCAPE.equals(pref)) return new int[] {hi, lo};
        if (PORTRAIT.equals(pref)) return new int[] {lo, hi};
        return new int[] {displayW, displayH};
    }

    /**
     * Scale the frame evenly to cover the box, centred.
     * @return {scaleX, scaleY, offsetX, offsetY}; scaleX == scaleY always, offsets are <= 0 (the cropped overflow)
     */
    public static float[] coverCrop(int frameW, int frameH, int boxW, int boxH) {
        float s = Math.max(boxW / (float) frameW, boxH / (float) frameH);
        float ox = (boxW - frameW * s) / 2f;
        float oy = (boxH - frameH * s) / 2f;
        return new float[] {s, s, ox, oy};
    }

    /** A film's side in whole blocks of sixteen, rounded up: what the recorder writes. */
    public static int wholeBlocks(int side) {
        return (side + 15) / 16 * 16;
    }

    /** Bits a second when the person leaves it to us: 0.07 a dot, between 2 and 16 million. */
    public static int autoBitrate(int w, int h, int rate) {
        return (int) Math.max(2_000_000d, Math.min(16_000_000d, (double) w * h * rate * 0.07d));
    }

    /** True only when there is no live, still-granted projection to reuse. */
    public static boolean needsConsent(boolean haveLiveProjection) {
        return !haveLiveProjection;
    }
}
