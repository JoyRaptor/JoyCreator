package com.fadcam.ui.faditor.transcript;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * A stereo recording whose sides run against each other (a microphone wired the wrong way round) is silence once they are added
 * up, and a transcript of silence has no words. Then the other sum is tried: the one side less the other. Plain Java.
 */
final class LostVoice {
    private LostVoice() { }

    /** Quieter than this, somebody talking would hardly be understood: worth a second try. */
    static final double QUIET_DB = -40;

    /** For {@code -af}, instead of adding both sides up. Of a sound with one side it makes half of it, which is never {@link #found}. */
    static final String LESS = "pan=mono|c0=0.5*c0-0.5*c1";

    /** The loudness of raw 16-bit sound, in dB below full scale; -120 for silence or nothing. */
    static double loudness(File pcm) throws IOException {
        double e = 0;
        long n = 0;
        byte[] b = new byte[1 << 16];
        try (InputStream in = new BufferedInputStream(new FileInputStream(pcm), 1 << 17)) {
            int odd = 0;
            for (int k; (k = in.read(b, odd, b.length - odd)) > 0; ) {
                int have = odd + k, i = 0;
                for (; i + 1 < have; i += 2, n++) { double v = (short) ((b[i] & 255) | b[i + 1] << 8) / 32768.0; e += v * v; }
                odd = have - i;
                if (odd > 0) b[0] = b[i];
            }
        }
        return n == 0 || e == 0 ? -120 : Math.max(-120, 10 * Math.log10(e / n));
    }

    /** Whether the voice was in what the sum took away. */
    static boolean found(double sumDb, double lessDb) { return lessDb > sumDb + 10; }
}
