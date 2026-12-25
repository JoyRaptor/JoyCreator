package com.fadcam.ui.faditor.export;

/**
 * How each source spreads into a 5.1 export track (W1-P019, "5.1 surround sound" in the export
 * sheet). Pure numbers, no Android: the export builds its media3 mixing matrices from
 * {@link #coefficients(int)}.
 *
 * <p>TWO ORDERS. Sources arrive in the WAVE order Android's decoders use (FL, FR, FC, LFE, BL,
 * BR). The output is handed to Android's software AAC encoder, which reads it in the order the
 * AAC file stores: FC, FL, FR, BL, BR, LFE (it never sets the library's WAVE-order option).
 * Feeding it WAVE order put the right source in front left and the left source in the centre
 * (measured on the Note 9). Every input
 * channel goes to exactly one output at unity gain, so nothing is louder than the source and
 * no output can clip from the up-mix itself:</p>
 * <ul>
 *   <li>mono: the centre (a voice sits in the middle, as it did in stereo),</li>
 *   <li>stereo: front left and right, the rest silent,</li>
 *   <li>3 channels (FL FR FC): the front three,</li>
 *   <li>4 channels (FL FR BL BR): front pair and back pair,</li>
 *   <li>5 channels (FL FR FC BL BR): everything but the LFE,</li>
 *   <li>5.1: every channel to its own speaker.</li>
 * </ul>
 * <p>6.1 and 7.1 give their extra channels to the back pair. 9 channels and up have no mapping (null): the mixing processor
 * refuses such a file, exactly as the stereo export does.</p>
 */
public final class SurroundUpmix {

    private SurroundUpmix() {}

    /** Channels in the 5.1 output. */
    public static final int OUT = 6;

    /** Output positions, in the order the AAC encoder reads them. */
    static final int FC = 0, FL = 1, FR = 2, BL = 3, BR = 4, LFE = 5;

    /** For each input channel (Android order for its count), the output it goes to. */
    static int[] targets(int inputChannels) {
        switch (inputChannels) {
            case 1: return new int[]{FC};
            case 2: return new int[]{FL, FR};
            case 3: return new int[]{FL, FR, FC};
            case 4: return new int[]{FL, FR, BL, BR};
            case 5: return new int[]{FL, FR, FC, BL, BR};
            case 6: return new int[]{FL, FR, FC, LFE, BL, BR};
            default: return null;
        }
    }

    /** Per input channel, its six output gains; null when there is no mapping. */
    static float[][] gains(int inputChannels) {
        if (inputChannels == 7 || inputChannels == 8) {   // 6.1 and 7.1: the first six as they are, the rest into the back pair
            float[][] g = java.util.Arrays.copyOf(gains(6), inputChannels);
            float h = 0.7071f;
            if (inputChannels == 7) {
                g[6] = new float[OUT];
                g[6][BL] = g[6][BR] = h;
            } else {
                for (int side = 0; side < 2; side++) {   // back and side of one side share a speaker, together as loud as they were
                    g[4 + side][BL + side] = h;
                    g[6 + side] = new float[OUT];
                    g[6 + side][BL + side] = h;
                }
            }
            return g;
        }
        int[] t = targets(inputChannels);
        if (t == null) return null;
        float[][] g = new float[t.length][OUT];
        for (int in = 0; in < t.length; in++) g[in][t[in]] = 1f;
        return g;
    }

    /**
     * The media3 {@code ChannelMixingMatrix} coefficients, input-major
     * ({@code [input * 6 + output]}), or null when there is no mapping.
     */
    public static float[] coefficients(int inputChannels) {
        float[][] g = gains(inputChannels);
        if (g == null) return null;
        float[] c = new float[g.length * OUT];
        for (int in = 0; in < g.length; in++) {
            System.arraycopy(g[in], 0, c, in * OUT, OUT);
        }
        return c;
    }

    /** The input channel counts that have a mapping (1 to 8). */
    public static int[] inputCounts() {
        return new int[]{1, 2, 3, 4, 5, 6, 7, 8};
    }

    /** AAC 5.1 bitrate asked for: 384 kbps, or the encoder's top when that is lower. */
    public static final int BITRATE = 384_000;

    /** {@link #BITRATE} capped to an encoder's maximum ({@code <= 0}: unknown, no cap). */
    public static int bitrate(int encoderMax) {
        return encoderMax > 0 ? Math.min(BITRATE, encoderMax) : BITRATE;
    }
}
