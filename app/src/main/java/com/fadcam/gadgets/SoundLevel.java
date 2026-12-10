package com.fadcam.gadgets;

/**
 * Sound-meter sums for the capture sound meter (P090). Plain Java, tested on the PC.
 *
 * <p>The number shown is the same rough sound-pressure guess the watermark's "Noise" line uses
 * ({@code NoiseMonitor}: full scale counted as 90 dB), so the two never disagree by much. A phone
 * microphone is not calibrated, which the gadget's hover label says.</p>
 */
public final class SoundLevel {

    private SoundLevel() {}

    /** Silence floor in dBFS (an all-zero buffer). */
    public static final float FLOOR_DBFS = -90f;
    /** Full scale counted as this many dB, as {@code NoiseMonitor.DB_REFERENCE}. */
    public static final float FULL_SCALE_DB = 90f;
    /** The meter's bar spans this range of the shown dB. */
    public static final float BAR_LOW_DB = 30f, BAR_HIGH_DB = 90f;
    /** How fast the bar falls back, dB per second (it rises at once). */
    public static final float FALL_DB_PER_S = 24f;

    /** RMS level of 16-bit little-endian PCM in dBFS, at least {@link #FLOOR_DBFS}. */
    public static float rmsDbfs(byte[] pcm, int length) {
        int samples = Math.max(0, Math.min(length, pcm == null ? 0 : pcm.length)) / 2;
        if (samples == 0) return FLOOR_DBFS;
        double sum = 0;
        for (int i = 0; i < samples; i++) {
            int lo = pcm[2 * i] & 0xFF;
            int hi = pcm[2 * i + 1];          // signed
            int s = (hi << 8) | lo;
            sum += (double) s * s;
        }
        double rms = Math.sqrt(sum / samples) / 32768.0;
        if (rms <= 0) return FLOOR_DBFS;
        return (float) Math.max(FLOOR_DBFS, 20.0 * Math.log10(rms));
    }

    /** The shown dB for a dBFS level (the watermark's scale), clamped to 0..120. */
    public static float shownDb(float dbfs) {
        return Math.max(0f, Math.min(120f, dbfs + FULL_SCALE_DB));
    }

    /** The bar's fill, 0..1, for a shown dB. */
    public static float barFill(float shownDb) {
        float f = (shownDb - BAR_LOW_DB) / (BAR_HIGH_DB - BAR_LOW_DB);
        return Math.max(0f, Math.min(1f, f));
    }

    /** Meter ballistics: jump up to a louder reading, fall back slowly. */
    public static float ballistic(float shown, float reading, float dtSeconds) {
        if (reading >= shown) return reading;
        return Math.max(reading, shown - FALL_DB_PER_S * Math.max(0f, dtSeconds));
    }
}
