package com.fadcam.ui.faditor.model;

/**
 * The fade-handle ramp: 0..1 at clip-local {@code ms} for a fade-in of {@code inMs} and a
 * fade-out of {@code outMs} over a clip that plays for {@code durMs}. Linear up over the
 * fade-in, linear down over the fade-out, 1 in between; fade-in wins where the two overlap.
 *
 * <p>One ramp for the picture ({@link Clip#masterFadeFactorAt}) and the picture-in-picture's
 * sound in the export ({@code VolumeAudioProcessor}), so the two cannot fade at different
 * rates (W1-P015). Pure Java, no Android.</p>
 */
public final class FadeRamp {

    private FadeRamp() {}

    public static float factorAt(long inMs, long outMs, long durMs, long ms) {
        if (inMs <= 0 && outMs <= 0) return 1f;
        if (inMs > 0 && ms < inMs) {
            return (float) Math.max(0, ms) / (float) inMs;
        }
        if (outMs > 0 && ms > durMs - outMs) {
            return Math.max(0f, (float) (durMs - ms) / (float) outMs);
        }
        return 1f;
    }
}
