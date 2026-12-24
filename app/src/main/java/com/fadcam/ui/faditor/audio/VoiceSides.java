package com.fadcam.ui.faditor.audio;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * The two sides of a stereo recording as one voice, for the clean-ups (which hear one channel). Just added up, a microphone
 * wired the wrong way round on one side takes the voice away altogether (each side is the other upside down), and a voice on
 * one side only comes out at half its loudness. So a side that runs against the other is turned over first, and the sum is
 * as loud as both sides were together. Plain Java; raw 48 kHz float files, read twice.
 */
final class VoiceSides {
    private VoiceSides() { }

    /** Below this the sides are each other's mirror image; ordinary wide stereo stays well above it. */
    private static final double AGAINST = -0.5;

    /** How many channels a raw file has that lasts {@code ms}: FFmpeg was asked for the source's own. 0 = it makes no sense. */
    static int channels(long bytes, long ms) {
        double c = bytes / (ms * 48.0 * 4);
        int n = (int) Math.round(c);
        return n >= 1 && n <= 32 && Math.abs(c - n) < 0.2 ? n : 0;
    }

    interface Stop { boolean now(); }

    /** @return the share of the second side: 1, or -1 when it was turned over. */
    static int toOne(File stereo, File mono, Stop stop) throws IOException, InterruptedException {
        double left = 0, right = 0, both = 0;
        float[] x = new float[1 << 15];
        try (InputStream in = new BufferedInputStream(new FileInputStream(stereo), 1 << 17)) {
            for (int n; (n = read(in, x)) > 0; ) {
                if (stop.now()) throw new InterruptedException("Cancelled");
                for (int i = 0; i + 1 < n; i += 2) {
                    left += (double) x[i] * x[i];
                    right += (double) x[i + 1] * x[i + 1];
                    both += (double) x[i] * x[i + 1];
                }
            }
        }
        double like = left > 0 && right > 0 ? both / Math.sqrt(left * right) : 0;
        int turn = like < AGAINST ? -1 : 1;
        double sum = (left + right + 2 * turn * both) / 4;      // of (left + right) / 2, squared
        // The voice goes out on both sides: each carries half of what the two had. Never more than 3 dB, and 0 for silence.
        float gain = sum > 0 ? (float) Math.min(Math.sqrt(2), Math.sqrt((left + right) / (2 * sum))) / 2 : 0;
        try (InputStream in = new BufferedInputStream(new FileInputStream(stereo), 1 << 17);
             OutputStream out = new BufferedOutputStream(new FileOutputStream(mono), 1 << 17)) {
            ByteBuffer b = ByteBuffer.allocate(x.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (int n; (n = read(in, x)) > 0; ) {
                if (stop.now()) throw new InterruptedException("Cancelled");
                b.clear();
                for (int i = 0; i + 1 < n; i += 2) b.putFloat((x[i] + turn * x[i + 1]) * gain);
                out.write(b.array(), 0, b.position());
            }
        }
        return turn;
    }

    /** Whole pairs only; a sample that is no number counts as silence. */
    private static int read(InputStream in, float[] x) throws IOException {
        byte[] b = new byte[x.length * 4];
        int n = 0;
        for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0; ) n += k;
        FloatBuffer f = ByteBuffer.wrap(b, 0, n / 8 * 8).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        int count = f.remaining();
        f.get(x, 0, count);
        for (int i = 0; i < count; i++) if (Float.isNaN(x[i]) || Float.isInfinite(x[i])) x[i] = 0;
        return count;
    }
}
