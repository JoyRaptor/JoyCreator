package com.fadcam.ui.faditor.tools.sound;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.BandEnvelopeShaper;
import com.fadcam.ui.faditor.waveform.ShapedTape;

/**
 * VOX-3c: the two 4-band tapes of a clean-up preview, on one scale, and the shapes between them. No Android drawing
 * here, so PreviewTapeTest checks it. {@link PreviewTapeView} draws it.
 */
final class PreviewTape {
    @NonNull final BandedWaveformData raw;
    @NonNull private final float[][] before, after;
    /** How much sound the tape shows. */
    final long lengthMs;

    PreviewTape(@NonNull BandedWaveformData b, @NonNull BandedWaveformData a, float smooth, float contrast, boolean perBand) {
        float[] pb = BandEnvelopeShaper.peaks(b), pa = BandEnvelopeShaper.peaks(a), both = new float[pb.length];
        for (int i = 0; i < both.length; i++) both[i] = Math.max(pb[i], pa[i]);
        before = BandEnvelopeShaper.shape(b, smooth, contrast, perBand, both);
        after = BandEnvelopeShaper.shape(a, smooth, contrast, perBand, both);
        raw = b;
        lengthMs = Math.max(1, Math.round(b.frameCount() * 1000.0 / b.envRate));
    }

    /** The tape {@code t} of the way from Before (0) to After (1), grown to {@code rise} (0..1) of its height. */
    @NonNull
    ShapedTape at(float t, float rise) {
        float[][] out = new float[before.length][];
        for (int b = 0; b < out.length; b++) {
            float[] p = before[b], q = after[b];
            if (p == null || q == null) continue;
            float[] o = new float[p.length];
            for (int i = 0; i < o.length; i++) o[i] = (p[i] + (BandEnvelopeShaper.at(q, i) - p[i]) * t) * rise;
            out[b] = o;
        }
        return ShapedTape.build(out);
    }

    /** Mean height of a band, 0..1 (for the test and for nothing else). */
    float height(int band, boolean isAfter) {
        float[] x = (isAfter ? after : before)[band];
        double s = 0;
        for (float v : x) s += v;
        return (float) (s / Math.max(1, x.length));
    }
}
