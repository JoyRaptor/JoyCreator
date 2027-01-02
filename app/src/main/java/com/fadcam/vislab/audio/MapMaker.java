package com.fadcam.vislab.audio;

import androidx.annotation.NonNull;

/**
 * Makes a song's {@link SongMap} from its samples as they are decoded, without keeping them: the same steps, the same
 * ear and so the same map as {@link HitCounts#scan} makes in Studio. Plain Java: {@code tools/jvm-harness/run-songmap.sh}.
 */
final class MapMaker {

    /** Samples a second it listens at (Studio's). */
    static final int RATE = 22050;
    private static final int FFT = 2048;
    private static final double STEP = 1.0 / 60.0;

    private final SpectrumAnalyzer spectrum = new SpectrumAnalyzer(FFT);
    private final FeatureExtractor ear = new FeatureExtractor(RATE, FFT);
    private final float[] ring = new float[FFT], mono = new float[FFT], wave = new float[FFT];
    private final SongMap map = new SongMap(true);
    private long count, step = 1, next = end(1);

    // The source's own samples, averaged into each of these (a slower source's are repeated).
    private double perOut = 1, phase, sum;
    private int summed;

    private static long end(long step) {
        return Math.round(step * STEP * RATE);
    }

    /** The samples that follow come at this rate. */
    void sourceRate(int rate) {
        perOut = Math.max(1, rate) / (double) RATE;
    }

    /** One sample of the source, -1..1. */
    void add(float s) {
        sum += s;
        summed++;
        phase += 1;
        if (phase < perOut) return;
        float v = (float) (sum / summed);
        while (phase >= perOut) {
            phase -= perOut;
            put(v);
        }
        sum = 0;
        summed = 0;
    }

    private void put(float v) {
        ring[(int) (count % FFT)] = v;
        count++;
        if (count < next) return;
        for (int i = 0; i < FFT; i++) {
            long s = count - FFT + i;
            wave[i] = mono[i] = s >= 0 ? ring[(int) (s % FFT)] : 0f;   // the spectrum may window its input in place
        }
        map.hear(ear.update(spectrum.analyze(mono), wave, null, STEP), STEP);
        next = end(++step);
    }

    @NonNull
    SongMap done() {
        return map.finish();
    }
}
