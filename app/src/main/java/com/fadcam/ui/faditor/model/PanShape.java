package com.fadcam.ui.faditor.model;

/**
 * AUD-1 (owner's pick E1): a clip's channel choice and its pan keys, as plain arithmetic shared
 * by the preview and the export ({@code VolumeAudioProcessor}). Pure Java, so the harness checks it.
 *
 * <p>Channel choice works on the FRONT pair (channels 0 and 1; a 5.1 file's centre, sub and
 * surrounds are left alone), before pan:</p>
 * <ul>
 *   <li>{@link #BOTH}: as recorded.</li>
 *   <li>{@link #LEFT}: the left channel on both sides (fixes a mic heard on one side only).</li>
 *   <li>{@link #RIGHT}: the right channel on both sides.</li>
 *   <li>{@link #MONO}: left and right averaged, on both sides.</li>
 *   <li>{@link #SWAP}: left and right swapped.</li>
 * </ul>
 */
public final class PanShape {

    public static final int BOTH = 0;
    public static final int LEFT = 1;
    public static final int RIGHT = 2;
    public static final int MONO = 3;
    public static final int SWAP = 4;

    private PanShape() {}

    public static int clampMode(int mode) {
        return mode < BOTH || mode > SWAP ? BOTH : mode;
    }

    /**
     * Rewrites the front pair of every frame in place. {@code ch} is the channel count; mono
     * sound (one channel) and {@link #BOTH} are left untouched.
     */
    public static void remapFront(short[] samples, int count, int ch, int mode) {
        if (ch < 2 || mode == BOTH) return;
        for (int i = 0; i + 1 < count; i += ch) {
            int l = samples[i], r = samples[i + 1];
            switch (mode) {
                case LEFT: samples[i + 1] = (short) l; break;
                case RIGHT: samples[i] = (short) r; break;
                case MONO: {
                    short m = (short) ((l + r) / 2);
                    samples[i] = m;
                    samples[i + 1] = m;
                    break;
                }
                case SWAP: samples[i] = (short) r; samples[i + 1] = (short) l; break;
                default:
            }
        }
    }

    /**
     * The pan at {@code ms} on the clip's own clock from keys {@code times} (sorted) and
     * {@code pans} (-1 left .. +1 right), straight lines between keys and held flat outside
     * them; {@code flat} when there are no keys.
     */
    public static float panAt(long[] times, float[] pans, long ms, float flat) {
        if (times == null || pans == null || times.length == 0 || times.length != pans.length) return flat;
        if (ms <= times[0]) return pans[0];
        int last = times.length - 1;
        if (ms >= times[last]) return pans[last];
        for (int i = 0; i < last; i++) {
            if (ms < times[i + 1]) {
                long span = times[i + 1] - times[i];
                if (span <= 0) return pans[i + 1];
                float t = (ms - times[i]) / (float) span;
                return pans[i] + (pans[i + 1] - pans[i]) * t;
            }
        }
        return pans[last];
    }

    /**
     * Equal-power pan gains for the front pair written into {@code out} (one entry per channel;
     * the rest stay 1). Centre = 1 on both (a true no-op), full left = (sqrt 2, 0).
     */
    public static void gainsInto(float[] out, int ch, float pan) {
        for (int i = 0; i < out.length; i++) out[i] = 1f;
        if (ch < 2 || out.length < 2) return;
        double angle = (Math.max(-1f, Math.min(1f, pan)) + 1.0) * Math.PI / 4.0;
        out[0] = (float) (Math.cos(angle) * Math.sqrt(2.0));
        out[1] = (float) (Math.sin(angle) * Math.sqrt(2.0));
    }
}
