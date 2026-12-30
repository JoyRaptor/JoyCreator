package com.fadcam.ui.faditor.audio;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Random;

/**
 * VOX-2 RoomEchoTest: the "Remove room echo" step off the phone.
 * <ul>
 *   <li>A model that changes nothing gives back the 48 kHz voice exactly, same length, in one chunk and in many.</li>
 *   <li>A model that halves its input halves the 48 kHz voice, top end included (the mask carries above 8 kHz),
 *       with the full mask; with the app's setting it is -4.8 dB at 300 Hz and -0.7 dB at 6 kHz.</li>
 *   <li>A model with a long memory: chunks with warm-up match one whole run.</li>
 *   <li>The real LocalVQE (assets/localvqe/): the app's 5 s chunks with 2 s warm-up match one whole run; 20 s runs
 *       faster than real time with finite output.</li>
 *   <li>Optional (ECHO_IN16 / ECHO_CLEAN48 / ECHO_REF set): matches the bake-off's Python render;
 *       ECHO_SAVE writes the Java render.</li>
 * </ul>
 */
public final class RoomEchoTest {
    static int pass, fail;

    public static void main(String[] args) throws Exception {
        identity();
        halves();
        memory();
        File asset = new File("app/src/main/assets/localvqe/localvqe-v1.2.onnx");
        if (asset.isFile()) {
            try (EchoModel m = new OrtEchoModel(Files.readAllBytes(asset.toPath()), 4)) {
                realChunks(m);
                realTail(m);
                reference(m);
            }
        } else check(false, "the LocalVQE model is in assets/localvqe/");
        System.out.println("RoomEchoTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static void check(boolean ok, String what) {
        if (ok) pass++; else fail++;
        System.out.println((ok ? "PASS " : "FAIL ") + what);
    }

    static EchoModel fn(java.util.function.UnaryOperator<float[]> f) {
        return new EchoModel() {
            @Override public float[] run(float[] x) { return f.apply(x); }
            @Override public void close() { }
        };
    }

    static void identity() throws Exception {
        for (int secs : new int[]{1, 7, 75}) {
            float[] x48 = noise(48000 * secs + 123, 0.2f, secs);
            float[] y = runEcho(fn(x -> x.clone()), x48, decimate(x48), 30, 10);
            float[] z = runEcho(fn(x -> x.clone()), x48, decimate(x48), 2, 1);
            check(y.length == x48.length && snr(x48, y) > 90 && snr(x48, z) > 90,
                    "a model that changes nothing gives the voice back exactly (" + secs + " s, one chunk "
                            + fmt(snr(x48, y)) + " dB, 2 s chunks " + fmt(snr(x48, z)) + " dB)");
        }
    }

    static final EchoModel HALF = fn(x -> { float[] o = new float[x.length]; for (int i = 0; i < x.length; i++) o[i] = 0.5f * x[i]; return o; });

    static void halves() throws Exception {
        float[] x48 = noise(48000 * 5, 0.2f, 3);
        float s0 = RoomEcho.STRENGTH, h0 = RoomEcho.HIGH;
        RoomEcho.STRENGTH = 1f; RoomEcho.HIGH = 1f;   // the full mask
        float[] y = runEcho(HALF, x48, decimate(x48), 30, 10);
        RoomEcho.STRENGTH = s0; RoomEcho.HIGH = h0;
        float[] half = new float[x48.length];
        for (int i = 0; i < half.length; i++) half[i] = 0.5f * x48[i];
        check(snr(half, y) > 40, "full mask: a model that halves its input halves the full-band voice (" + fmt(snr(half, y)) + " dB)");
        // The app's gentler setting (owner 12-17, bake-off 24 the bar): -6 dB from the model is -4.8 dB at 300 Hz
        // and -0.72 dB at 6 kHz and up.
        double lo = toneGain(300), hi = toneGain(6000), want = 20 * Math.log10(0.5);
        check(Math.abs(lo - 0.8 * want) < 0.3 && Math.abs(hi - 0.12 * want) < 0.3,
                "app setting: the model's -6.0 dB becomes " + fmt(lo) + " dB at 300 Hz (want " + fmt(0.8 * want) + "), "
                        + fmt(hi) + " dB at 6 kHz (want " + fmt(0.12 * want) + ")");
    }

    static double toneGain(double hz) throws Exception {
        float[] x = new float[48000 * 3];
        for (int i = 0; i < x.length; i++) x[i] = (float) (0.3 * Math.sin(2 * Math.PI * hz * i / 48000));
        float[] y = runEcho(HALF, x, decimate(x), 30, 10);
        double a = 0, b = 0;
        for (int i = 48000; i < 2 * 48000; i++) { a += x[i] * x[i]; b += y[i] * y[i]; }
        return 10 * Math.log10(b / a);
    }

    /** A causal gain that follows a slow average: chunks need their warm-up to agree with one run. */
    static void memory() throws Exception {
        EchoModel slow = fn(x -> {
            float[] o = new float[x.length];
            double avg = 0;
            for (int i = 0; i < x.length; i++) { avg = 0.99995 * avg + 0.00005 * Math.abs(x[i]); o[i] = (float) (x[i] * Math.min(1, 0.02 / (avg + 1e-4))); }
            return o;
        });
        float[] x48 = noise(48000 * 40, 0.3f, 9);
        float[] x16 = decimate(x48);
        float[] whole = runEcho(slow, x48, x16, 1000, 0);
        float[] chunked = runEcho(slow, x48, x16, 10, 5);
        check(snr(whole, chunked) > 30, "a model with memory: 10 s chunks with 5 s warm-up match one run (" + fmt(snr(whole, chunked)) + " dB)");
    }

    static void realChunks(EchoModel m) throws Exception {
        float[] x48 = reverbVoice(48000 * 70, 11);
        float[] x16 = decimate(x48);
        float[] whole = runEcho(m, x48, x16, 1000, 0);
        float[] chunked = runEcho(m, x48, x16, 5, 2);
        check(snr(whole, chunked) > 30, "LocalVQE: the app's 5 s chunks with 2 s warm-up match one run (" + fmt(snr(whole, chunked)) + " dB)");
        for (int[] cw : new int[][]{{8, 3}, {4, 2}, {3, 1}}) {
            float[] c = runEcho(m, x48, x16, cw[0], cw[1]);
            System.out.println("NOTE LocalVQE " + cw[0] + " s chunks, " + cw[1] + " s warm-up vs one run: " + fmt(snr(whole, c)) + " dB");
        }
    }

    /**
     * Speed and safety on a made-up echoey tone. (LocalVQE leaves a synthetic harmonic tone alone: it is
     * not speech, so this cannot show the echo coming down; the bake-off render below does.)
     */
    static void realTail(EchoModel m) throws Exception {
        int n = 48000 * 20;
        float[] x48 = reverbVoice(n, 5);
        long t0 = System.nanoTime();
        float[] y = runEcho(m, x48, decimate(x48), 5, 2);
        double secs = (System.nanoTime() - t0) / 1e9;
        boolean finite = true;
        for (float v : y) if (!Float.isFinite(v)) { finite = false; break; }
        check(finite && y.length == n && secs < 20, "LocalVQE: 20 s in " + fmt(secs) + " s on this PC, every sample finite, same length");
    }

    static void reference(EchoModel m) throws Exception {
        String in16 = System.getenv("ECHO_IN16"), c48 = System.getenv("ECHO_CLEAN48"), ref = System.getenv("ECHO_REF");
        if (in16 == null || c48 == null || ref == null) { System.out.println("NOT RUN: our sound against the reference render: ECHO_IN16, ECHO_CLEAN48 and ECHO_REF are not set"); return; }
        File out = File.createTempFile("echo", ".f32");
        long t0 = System.nanoTime();
        RoomEcho.CHUNK_FRAMES = 5 * 125; RoomEcho.WARM16 = 2 * 16000;
        float s0 = RoomEcho.STRENGTH, h0 = RoomEcho.HIGH;
        RoomEcho.STRENGTH = 1f; RoomEcho.HIGH = 1f;   // the Python reference used the full mask
        RoomEcho.processFile(new File(in16), new File(c48), out, m, null, null);
        RoomEcho.STRENGTH = s0; RoomEcho.HIGH = h0;
        double secs = (System.nanoTime() - t0) / 1e9;
        float[] y = readF32(out), r = readF32(new File(ref));
        int k = Math.min(y.length, r.length);
        double s = snr(java.util.Arrays.copyOf(r, k), java.util.Arrays.copyOf(y, k));
        check(y.length == new File(c48).length() / 4 && s > 20,
                "matches the bake-off's Python render (" + fmt(s) + " dB; " + fmt(y.length / 48000.0) + " s in " + fmt(secs) + " s)");
        String keep = System.getenv("ECHO_SAVE");
        if (keep != null) Files.copy(out.toPath(), new File(keep).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        out.delete();
    }

    // ── helpers ──

    static float[] runEcho(EchoModel m, float[] x48, float[] x16, int chunkS, int warmS) throws Exception {
        RoomEcho.CHUNK_FRAMES = chunkS * 125;
        RoomEcho.WARM16 = warmS * 16000;
        File a = File.createTempFile("echo16", ".f32"), b = File.createTempFile("echo48", ".f32"), o = File.createTempFile("echoout", ".f32");
        try {
            writeF32(a, x16); writeF32(b, x48);
            RoomEcho.processFile(a, b, o, m, null, null);
            return readF32(o);
        } finally { a.delete(); b.delete(); o.delete(); }
    }

    /** 48 -> 16 kHz with a plain windowed-sinc low-pass (good enough for a test drive signal). */
    static float[] decimate(float[] x) {
        int taps = 63;
        double[] h = new double[taps];
        double sum = 0;
        for (int i = 0; i < taps; i++) {
            double t = i - taps / 2;
            double s = t == 0 ? 1 : Math.sin(Math.PI * t / 3.4) / (Math.PI * t / 3.4);
            h[i] = s * (0.54 - 0.46 * Math.cos(2 * Math.PI * i / (taps - 1)));
            sum += h[i];
        }
        float[] y = new float[x.length / 3];
        for (int j = 0; j < y.length; j++) {
            double acc = 0;
            for (int i = 0; i < taps; i++) {
                int k = 3 * j + i - taps / 2;
                if (k >= 0 && k < x.length) acc += h[i] * x[k];
            }
            y[j] = (float) (acc / sum);
        }
        return y;
    }

    static float[] reverbVoice(int n, long seed) {
        Random r = new Random(seed);
        float[] dry = new float[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double t = i / 48000.0;
            boolean on = (t % 1.2) < 0.5;
            double f0 = 130 + 30 * Math.sin(2 * Math.PI * 0.7 * t);
            ph += 2 * Math.PI * f0 / 48000;
            double v = 0;
            for (int h = 1; h <= 25; h++) v += Math.sin(h * ph) / h * (1 + 2 * Math.exp(-Math.pow((h * f0 - 800) / 300, 2)));
            dry[i] = on ? (float) (0.15 * v) : 0f;
        }
        int len = 48000 / 2;
        float[] ir = new float[len];
        for (int i = 0; i < len; i++) ir[i] = (float) (r.nextGaussian() * Math.exp(-i / (0.08 * 48000)) * 0.08);
        ir[0] = 1f;
        float[] wet = new float[n];
        for (int i = 0; i < n; i++) {
            if (dry[i] == 0f) continue;
            float d = dry[i];
            for (int k = 0; k < len && i + k < n; k += 1) wet[i + k] += d * ir[k];
        }
        return wet;
    }

    /** Level 60-300 ms after each word ends (the words are 0.5 s on, 0.7 s off). */
    static double gapLevel(float[] x) { return levelWhere(x, 0.56, 0.80); }
    static double voicedLevel(float[] x) { return levelWhere(x, 0.1, 0.45); }

    static double levelWhere(float[] x, double a, double b) {
        double s = 0; long c = 0;
        for (int i = 48000 * 2; i < x.length; i++) {
            double t = (i / 48000.0) % 1.2;
            if (t >= a && t < b) { s += x[i] * (double) x[i]; c++; }
        }
        return 10 * Math.log10(s / Math.max(1, c) + 1e-20);
    }

    static float[] noise(int n, float amp, long seed) {
        Random r = new Random(seed);
        float[] x = new float[n];
        for (int i = 0; i < n; i++) x[i] = (float) (r.nextGaussian() * amp);
        return x;
    }

    static double snr(float[] ref, float[] y) {
        if (ref.length != y.length) return -999;
        double s = 0, e = 0;
        for (int i = 0; i < ref.length; i++) { s += ref[i] * (double) ref[i]; e += (ref[i] - y[i]) * (double) (ref[i] - y[i]); }
        return 10 * Math.log10(s / (e + 1e-30));
    }

    static String fmt(double v) { return String.format(java.util.Locale.US, "%.1f", v); }

    static void writeF32(File f, float[] x) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(x.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float v : x) b.putFloat(v);
        Files.write(f.toPath(), b.array());
    }

    static float[] readF32(File f) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(f.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        float[] x = new float[b.remaining() / 4];
        for (int i = 0; i < x.length; i++) x[i] = b.getFloat();
        return x;
    }
}
