package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;

/** The sums behind {@link EncoderDelay}: the test burst, where it came out, and the header that lets a bare AAC packet be played. */
final class RunUp {
    /** Frames of the test sound, where its burst starts, how long the burst is, and the longest run-up looked for. */
    static final int LENGTH = 24 * 1024, BURST_AT = 9000, BURST = 1500, MOST = 8192;

    private RunUp() {}

    /** Silence, then a burst that is unlike itself at every other place, so it can only line up one way. */
    @NonNull
    static short[] burst() {
        short[] x = new short[LENGTH];
        double ph = 0;
        for (int i = 0; i < BURST; i++) {
            double u = i / (double) BURST;
            ph += 2 * Math.PI * (300 + 4700 * u) / 48000;
            x[BURST_AT + i] = (short) (14000 * Math.sin(Math.PI * u) * Math.sin(ph));
        }
        return x;
    }

    /** How far later the burst is heard than it was sent; 0 when it is not clearly there. */
    static int find(@NonNull short[] sent, @NonNull short[] heard) {
        double own = 0;
        for (int i = 0; i < BURST; i++) own += (double) sent[BURST_AT + i] * sent[BURST_AT + i];
        int best = 0;
        double most = 0;
        for (int d = 0; d <= MOST && BURST_AT + d + BURST <= heard.length; d++) {
            double same = 0, e = 0;
            for (int i = 0; i < BURST; i++) {
                double h = heard[BURST_AT + d + i];
                same += sent[BURST_AT + i] * h;
                e += h * h;
            }
            double alike = e <= 0 ? 0 : same / Math.sqrt(own * e);
            if (alike > most) { most = alike; best = d; }
        }
        return most > 0.9 ? best : 0;
    }

    private static final int[] RATES = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000};

    /** The seven bytes that let a bare AAC-LC packet be played. */
    @NonNull
    static byte[] adts(int packet, int rate, int channels) {
        int r = -1;
        for (int i = 0; i < RATES.length; i++) if (RATES[i] == rate) r = i;
        if (r < 0 || channels < 1 || channels > 6) throw new IllegalArgumentException(rate + " Hz, " + channels + " channels");
        int n = packet + 7;
        return new byte[]{(byte) 0xFF, (byte) 0xF1, (byte) (1 << 6 | r << 2 | channels >> 2), (byte) ((channels & 3) << 6 | n >> 11),
                (byte) (n >> 3), (byte) ((n & 7) << 5 | 0x1F), (byte) 0xFC};
    }
}
