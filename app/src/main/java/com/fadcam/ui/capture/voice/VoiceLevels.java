package com.fadcam.ui.capture.voice;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * Loudness of a whole take, read from its 16-bit mono WAV parts in play order: one value (RMS,
 * 0..1) per {@link #FRAME_MS}. The saved view turns it into the waveform bar's bars
 * ({@link #bins}) and into quiet spans for skip silences ({@link #quietThreshold}). Plain java.io.
 */
public final class VoiceLevels {
    public static final long FRAME_MS = 50;
    /** Below this RMS a frame is quiet whatever the recording (room hiss). */
    public static final float QUIET_FLOOR = 0.008f;
    /** ...and below this share of the loudest frame. */
    public static final float QUIET_SHARE = 0.06f;

    /** Finds a segment's file (the recording's folder resolves names). */
    public interface Resolver {
        File resolve(String name);
    }

    private VoiceLevels() {}

    /** The take's levels; a missing or unreadable part reads as silence of its length. */
    public static float[] read(VoiceTake take, Resolver files) {
        List<Float> out = new ArrayList<>();
        long at = 0;
        for (VoiceSegment s : take.plan()) {
            // counted from the take's start, so frame i is always i * FRAME_MS (no drift across parts)
            int frames = (int) ((at + s.lengthMs()) / FRAME_MS - at / FRAME_MS);
            at += s.lengthMs();
            float[] part;
            try {
                part = readSegment(files.resolve(s.file), s.inMs, frames);
            } catch (IOException e) {
                part = new float[frames];
            }
            for (float v : part) out.add(v);
        }
        float[] a = new float[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    static float[] readSegment(File f, long inMs, int frames) throws IOException {
        float[] out = new float[frames];
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] head = new byte[VoiceParts.WAV_HEADER];
            r.readFully(head);
            int rate = (head[24] & 0xFF) | (head[25] & 0xFF) << 8 | (head[26] & 0xFF) << 16 | (head[27] & 0xFF) << 24;
            if (rate <= 0) return out;
            int perFrame = (int) (rate * FRAME_MS / 1000);
            byte[] buf = new byte[perFrame * 2];
            r.seek(VoiceParts.WAV_HEADER + inMs * rate / 1000 * 2);
            for (int i = 0; i < frames; i++) {
                int n = r.read(buf);
                if (n <= 1) break;
                double sum = 0;
                int count = n / 2;
                for (int k = 0; k < count; k++) {
                    short v = (short) ((buf[2 * k] & 0xFF) | (buf[2 * k + 1] << 8));
                    sum += (double) v * v;
                }
                out[i] = (float) (Math.sqrt(sum / count) / 32768.0);
            }
        }
        return out;
    }

    /** The quiet line for these levels: {@link #QUIET_SHARE} of the loudest, never under {@link #QUIET_FLOOR}. */
    public static float quietThreshold(float[] levels) {
        float peak = 0;
        for (float v : levels) peak = Math.max(peak, v);
        return Math.max(QUIET_FLOOR, peak * QUIET_SHARE);
    }

    /** {@code n} bars for the waveform: the loudest frame in each slice, scaled so the loudest bar is 0.95. */
    public static float[] bins(float[] levels, int n) {
        float[] out = new float[Math.max(1, n)];
        if (levels.length == 0) return out;
        float peak = 0;
        for (int i = 0; i < out.length; i++) {
            int from = (int) ((long) i * levels.length / out.length);
            int to = Math.max(from + 1, (int) ((long) (i + 1) * levels.length / out.length));
            float m = 0;
            for (int k = from; k < to && k < levels.length; k++) m = Math.max(m, levels[k]);
            out[i] = m;
            peak = Math.max(peak, m);
        }
        if (peak > 1e-6f) for (int i = 0; i < out.length; i++) out[i] = out[i] / peak * 0.95f;
        return out;
    }
}
