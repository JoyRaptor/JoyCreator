package com.fadcam.ui.faditor.audio;

import com.fadcam.ui.faditor.waveform.Fft;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * VOX-2 "Remove room echo": the 16 kHz echo model ({@link EchoModel}, LocalVQE) listens to a 16 kHz copy of
 * the voice, and what it took away becomes a gain mask on the full 48 kHz voice, so the top end above 8 kHz
 * is kept (the model alone would cut it). The bake-off (12-17) measured it after DeepFilterNet3: the stress
 * clip's echo 40-100 ms after a word fell from -10.0 to -13.4 dB, as far as the 913 MB PC dereverb model.
 *
 * <p>Mask frames share the 8 ms hop: 16 kHz STFT 512/128 (31.25 Hz bins), 48 kHz STFT 2048/384 (23.44 Hz
 * bins, the mask interpolated across); above 8 kHz each frame takes the mean mask of 5-8 kHz. Mask =
 * |model out| / |model in|, clipped to [{@link #FLOOR}, 1]. Weighted overlap-add (Hann in and out, divided by
 * the summed square window), so a mask of 1 gives back the input exactly. The mask is applied as
 * mask^alpha(f) ({@link #STRENGTH}, {@link #HIGH}).</p>
 *
 * <p>Long clips stream in chunks of {@code vox.echo.chunk} seconds (default 5); the causal model gets
 * {@code vox.echo.warm} seconds before each chunk (default 2), started on its own 256-sample grid.
 * Output has exactly the 48 kHz input's length. Raw mono f32le files in and out.</p>
 */
public final class RoomEcho {
    public static final int HOP16 = 128, WIN16 = 512, HOP48 = 384, WIN48 = 2048;
    /** -26 dB: the most any bin is turned down. */
    public static final float FLOOR = 0.05f;
    /**
     * Small chunks: the whole-buffer graph's working memory grows with its length (Note 9, 12-17: 30 s chunks
     * plus 10 s warm-up grew the native heap by 2.7 GB). 5 s + 2 s match one whole run to 40+ dB in the harness.
     */
    static int CHUNK_FRAMES = Integer.getInteger("vox.echo.chunk", 5) * 125;
    static int WARM16 = Integer.getInteger("vox.echo.warm", 2) * 16000;
    /**
     * How hard the mask is applied, as a power of it (so its dB scale): {@link #STRENGTH} up to 800 Hz, falling
     * (log frequency) to STRENGTH x {@link #HIGH} at 3.2 kHz and up. Owner 12-17: the PC chain with dereverb
     * (bake-off 24) was "excellent!"; the full mask was drier than it but dimmed the voice's highs and soft words.
     * 0.8 / 0.15 came closest to 24 on the stress clip: echo tail within 0.5 dB on average (23, no echo step,
     * 3.0 dB wetter; the full mask 1.6 dB drier), words within 0.5 dB.
     */
    static float STRENGTH = 0.8f, HIGH = 0.15f;

    private static final float[] W16 = hann(WIN16), W48 = hann(WIN48);

    private RoomEcho() {}

    /**
     * @param in16    the voice at 16 kHz (what the model hears), raw f32le
     * @param clean48 the voice at 48 kHz (what the mask is applied to), raw f32le
     * @param out48   written: the voice with the echo turned down, same length as {@code clean48}
     */
    public static void processFile(File in16, File clean48, File out48, EchoModel model,
                                   DeepFilterNet.Progress progress, DeepFilterNet.Cancel cancel) throws Exception {
        long n48 = clean48.length() / 4, n16 = in16.length() / 4;
        long frames = n48 / HOP48 + 1;
        float[] carryAcc = new float[WIN48], carryNorm = new float[WIN48];
        try (RandomAccessFile r16 = new RandomAccessFile(in16, "r");
             RandomAccessFile r48 = new RandomAccessFile(clean48, "r");
             OutputStream out = new BufferedOutputStream(new FileOutputStream(out48), 1 << 16)) {
            for (long ta = 0; ta < frames; ta += CHUNK_FRAMES) {
                if (cancel != null && cancel.cancelled()) throw new InterruptedException("cancelled");
                long tb = Math.min(frames, ta + CHUNK_FRAMES);
                boolean last = tb == frames;
                // the model: warm-up before the chunk, half a window after it, a whole number of its 256-sample hops
                long s0 = HOP16 * ta - WIN16 / 2, s1 = HOP16 * (tb - 1) + WIN16 / 2;
                // on the model's own 256-sample grid from the file's start: it is not shift-invariant, and a start
                // half a hop off gave a different answer (a 3 s warm-up matched one run at 11 dB, aligned 40+)
                long m0 = Math.max(0, Math.floorDiv(s0 - WARM16, 256L) * 256L);
                int mLen = (int) (((s1 - m0) + 255) / 256 * 256);
                float[] mic = read(r16, n16, m0, mLen);
                float[] enh = model.run(mic);
                // the 48 kHz span these frames touch, with the carried overlap at its start
                long o0 = HOP48 * ta - WIN48 / 2;
                int oLen = (int) (HOP48 * (tb - ta) + WIN48);
                float[] x = read(r48, n48, o0, oLen);
                float[] acc = new float[oLen], norm = new float[oLen];
                System.arraycopy(carryAcc, 0, acc, 0, WIN48);
                System.arraycopy(carryNorm, 0, norm, 0, WIN48);
                float[] m16 = new float[WIN16 / 2 + 1], alpha = alpha48();
                float[] re = new float[WIN48], im = new float[WIN48];
                for (long t = ta; t < tb; t++) {
                    mask(mic, enh, (int) (HOP16 * t - WIN16 / 2 - m0), m16);
                    int at = (int) (HOP48 * t - WIN48 / 2 - o0);
                    for (int i = 0; i < WIN48; i++) { re[i] = x[at + i] * W48[i]; im[i] = 0f; }
                    Fft.transform(re, im);
                    for (int k = 0; k <= WIN48 / 2; k++) {
                        float g = (float) Math.pow(gain48(m16, k), alpha[k]);
                        re[k] *= g; im[k] *= g;
                        if (k > 0 && k < WIN48 / 2) { re[WIN48 - k] *= g; im[WIN48 - k] *= g; }
                    }
                    inverse(re, im);
                    for (int i = 0; i < WIN48; i++) {
                        acc[at + i] += re[i] * W48[i];
                        norm[at + i] += W48[i] * W48[i];
                    }
                }
                // samples before the next chunk's first window are final
                long finalEnd = last ? n48 : HOP48 * tb - WIN48 / 2;
                long from = Math.max(0, o0);
                ByteBuffer b = ByteBuffer.allocate((int) Math.max(0, finalEnd - from) * 4).order(ByteOrder.LITTLE_ENDIAN);
                for (long s = from; s < finalEnd; s++) {
                    int i = (int) (s - o0);
                    b.putFloat(norm[i] > 1e-6f ? acc[i] / norm[i] : 0f);
                }
                out.write(b.array());
                if (!last) {
                    int keep = (int) (HOP48 * tb - WIN48 / 2 - o0);
                    System.arraycopy(acc, keep, carryAcc, 0, WIN48);
                    System.arraycopy(norm, keep, carryNorm, 0, WIN48);
                }
                if (progress != null) progress.at(tb, frames);
            }
        }
    }

    /** The 16 kHz mask for the window starting at {@code at} in the model's buffers. */
    static void mask(float[] mic, float[] enh, int at, float[] m) {
        float[] xr = new float[WIN16], xi = new float[WIN16], yr = new float[WIN16], yi = new float[WIN16];
        for (int i = 0; i < WIN16; i++) {
            int j = at + i;
            boolean in = j >= 0 && j < mic.length;
            xr[i] = in ? mic[j] * W16[i] : 0f;
            yr[i] = in ? enh[j] * W16[i] : 0f;
        }
        Fft.transform(xr, xi);
        Fft.transform(yr, yi);
        for (int k = 0; k <= WIN16 / 2; k++) {
            double a = Math.hypot(xr[k], xi[k]), e = Math.hypot(yr[k], yi[k]);
            m[k] = (float) Math.max(FLOOR, Math.min(1.0, e / (a + 1e-7)));
        }
    }

    /** The power each 48 kHz bin's mask is raised to (see {@link #STRENGTH}). */
    static float[] alpha48() {
        float[] a = new float[WIN48 / 2 + 1];
        for (int k = 0; k < a.length; k++) {
            double f = Math.max(1, k * 48000.0 / WIN48);
            double t = Math.max(0, Math.min(1, Math.log(f / 800.0) / Math.log(4.0)));
            a[k] = (float) (STRENGTH * ((1 - t) + t * HIGH));
        }
        return a;
    }

    /** 48 kHz bin k (23.44 Hz) from the 16 kHz mask (31.25 Hz): interpolated below 8 kHz, 5-8 kHz mean above. */
    static float gain48(float[] m16, int k) {
        double pos = k * 0.75;
        int last = m16.length - 1;
        if (pos < last) {
            int i = (int) pos;
            double f = pos - i;
            return (float) (m16[i] * (1 - f) + m16[i + 1] * f);
        }
        double s = 0;
        for (int i = 160; i <= last; i++) s += m16[i];
        return (float) (s / (last - 160 + 1));
    }

    private static void inverse(float[] re, float[] im) {
        for (int i = 0; i < im.length; i++) im[i] = -im[i];
        Fft.transform(re, im);
        float n = re.length;
        for (int i = 0; i < re.length; i++) { re[i] /= n; im[i] = -im[i] / n; }
    }

    /** {@code len} floats from sample {@code start} (silence outside the file). */
    static float[] read(RandomAccessFile f, long n, long start, int len) throws IOException {
        float[] v = new float[len];
        long a = Math.max(0, start), b = Math.min(n, start + len);
        if (b <= a) return v;
        byte[] raw = new byte[(int) (b - a) * 4];
        f.seek(a * 4);
        f.readFully(raw);
        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = (int) (a - start); i < (int) (b - start); i++) v[i] = bb.getFloat();
        return v;
    }

    private static float[] hann(int n) {
        float[] w = new float[n];
        for (int i = 0; i < n; i++) w[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / n));   // periodic
        return w;
    }
}
