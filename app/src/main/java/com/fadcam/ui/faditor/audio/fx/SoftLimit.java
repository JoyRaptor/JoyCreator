package com.fadcam.ui.faditor.audio.fx;

/**
 * Headroom for effects that ADD sound (echo, reverb): the dry clip may already sit near full
 * scale, and an echo on top of it would otherwise wrap or hard-clip. Below the knee the sample
 * is untouched; above it a tanh curve bends the excess smoothly towards, never past, full scale.
 */
final class SoftLimit {

    private SoftLimit() {}

    /** Knee in -1..1 units, about -0.9 dBFS. */
    static final float KNEE = 0.9f;

    /** The curve itself, -1..1 in, strictly inside -1..1 out. */
    static float apply(float y) {
        float a = Math.abs(y);
        if (a <= KNEE) return y;
        float s = KNEE + (1f - KNEE) * (float) Math.tanh((a - KNEE) / (1f - KNEE));
        return y < 0 ? -s : s;
    }

    /**
     * Limit and convert to a 16-bit sample. Scales by 32768, the inverse of the {@code s/32768f}
     * the processors read with, so a sample below the knee comes back exactly as it went in.
     */
    static short toPcm16(float y) {
        int v = Math.round(apply(y) * 32768f);
        return (short) Math.max(-32768, Math.min(32767, v));
    }
}
