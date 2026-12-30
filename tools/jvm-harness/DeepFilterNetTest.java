package com.fadcam.ui.faditor.audio;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Random;

/**
 * VOX-1 DeepFilterNetTest: the phone's DeepFilterNet3 path off device, with the real networks
 * (desktop ONNX Runtime jar, the same assets the APK ships).
 *
 * <ol>
 *   <li>FFT/STFT: a frame round trip rebuilds the signal (libDF scaling) and the ERB bands sum to 481.</li>
 *   <li>Same clock: through a model that changes nothing, every sample comes back in place, length exact,
 *       over several chunks; the SNR estimate's silence and leave-alone limits.</li>
 *   <li>It cleans: the real networks take steady hiss in the pauses down by at least 15 dB.</li>
 *   <li>Chunks do not show: 50 s in chunks matches one long run to within 30 dB.</li>
 *   <li>Optional (DFN_REF_IN / DFN_REF_OUT set): matches a reference render to within 30 dB.</li>
 *   <li>Hum/ring finder: 60 Hz hum with overtones under a gliding voice-like tone is found as 60 Hz
 *       (not 50), its notches written; plain noise and a steady-pitched voice give no notches.</li>
 *   <li>Chains: each button runs the steps its explainer names, in that order.</li>
 * </ol>
 */
public final class DeepFilterNetTest {
    static int pass, fail;
    static final String ASSETS = "app/src/main/assets/deepfilternet3/";

    public static void main(String[] args) throws Exception {
        try (DfnModel model = new OrtDfnModel(bytes(ASSETS + "enc.onnx"), bytes(ASSETS + "erb_dec.onnx"),
                bytes(ASSETS + "df_dec.onnx"), 4)) {
            stft();
            sameClock(model);
            cleans(model);
            flatMemory();
            chunks(model);
            reference(model);
        }
        room();
        chains();
        System.out.println("DeepFilterNetTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static void check(boolean ok, String what) {
        if (ok) pass++; else fail++;
        System.out.println((ok ? "PASS " : "FAIL ") + what);
    }

    static void stft() {
        int sum = 0;
        for (int v : DfnDsp.ERB) sum += v;
        check(sum == DfnDsp.BINS && DfnDsp.ERB.length == 32, "ERB bands sum to 481 (" + sum + ")");
        check(Math.abs(DfnDsp.ALPHA - 0.99f) < 1e-6, "norm alpha 0.99 (" + DfnDsp.ALPHA + ")");
        // Overlap-add round trip on a random signal: frames analysed and resynthesised unchanged.
        Random r = new Random(1);
        int n = 20 * DfnDsp.HOP;
        float[] x = new float[n + 2 * DfnDsp.HOP];
        for (int i = DfnDsp.HOP; i < n + DfnDsp.HOP; i++) x[i] = (float) r.nextGaussian() * 0.1f;
        float[] out = new float[x.length + DfnDsp.FFT];
        DfnDsp.Stft s = new DfnDsp.Stft();
        float[] re = new float[DfnDsp.BINS], im = new float[DfnDsp.BINS], y = new float[DfnDsp.FFT], f = new float[DfnDsp.FFT];
        for (int t = 0; (t + 2) * DfnDsp.HOP <= x.length; t++) {
            System.arraycopy(x, t * DfnDsp.HOP, f, 0, DfnDsp.FFT);
            s.analyse(f, re, im);
            s.synthesise(re, im, y);
            for (int i = 0; i < DfnDsp.FFT; i++) out[t * DfnDsp.HOP + i] += y[i];
        }
        double err = 0, sig = 0;
        for (int i = 2 * DfnDsp.HOP; i < n; i++) { err += sq(out[i] - x[i]); sig += sq(x[i]); }
        check(10 * Math.log10(sig / err) > 80, "STFT round trip " + fmt(10 * Math.log10(sig / err)) + " dB");
        // DFT check of one bin against the slow sum.
        float[] frame = new float[DfnDsp.FFT];
        for (int i = 0; i < DfnDsp.FFT; i++) frame[i] = (float) Math.sin(i * 0.37) + (i % 7) * 0.01f;
        s.analyse(frame, re, im);
        double worst = 0;
        for (int k : new int[]{0, 1, 17, 96, 333, 480}) {
            double sr = 0, si = 0;
            for (int i = 0; i < DfnDsp.FFT; i++) {
                double v = frame[i] * DfnDsp.WINDOW[i];
                sr += v * Math.cos(-2 * Math.PI * k * i / DfnDsp.FFT);
                si += v * Math.sin(-2 * Math.PI * k * i / DfnDsp.FFT);
            }
            worst = Math.max(worst, Math.hypot(sr / DfnDsp.FFT - re[k], si / DfnDsp.FFT - im[k]));
        }
        check(worst < 1e-5, "960-point FFT matches the slow DFT (worst " + worst + ")");
    }

    /**
     * VOX-1g (owner's Note 20, 12-21, a 54-minute clip): the noise step reads and writes files in chunks, so its memory
     * does not grow with the clip. Six minutes through it holds within 32 MB of one minute (live memory measured at every chunk).
     */
    static void flatMemory() throws Exception {
        long one = peakHeapMb(60), six = peakHeapMb(360);
        check(six - one < 32, "noise step memory does not grow with the clip (1 min peak " + one + " MB, 6 min " + six + " MB)");
    }

    static long peakHeapMb(int seconds) throws Exception {
        java.io.File in = java.io.File.createTempFile("dfnmem-in", ".f32"), out = java.io.File.createTempFile("dfnmem-out", ".f32");
        try {
            try (java.io.OutputStream os = new java.io.BufferedOutputStream(new java.io.FileOutputStream(in), 1 << 16)) {
                java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(4 * 4800).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                java.util.Random r = new java.util.Random(3);
                for (int s = 0; s < seconds * 10; s++) {
                    b.clear();
                    for (int i = 0; i < 4800; i++) b.putFloat((float) (r.nextGaussian() * 0.05));
                    os.write(b.array());
                }
            }
            Runtime rt = Runtime.getRuntime();
            final long[] peak = {0};
            // live memory at every chunk (after a collection), so the figure is what the step holds, not GC timing
            DeepFilterNet.processFile(in, out, passThrough(10f), false, (d, total) -> {
                System.gc();
                peak[0] = Math.max(peak[0], rt.totalMemory() - rt.freeMemory());
            }, null);
            return peak[0] >> 20;
        } finally {
            in.delete();
            out.delete();
        }
    }

    /** A model that changes nothing: gains 1, one deep-filter tap of 1 on the frame itself. */
    static DfnModel passThrough(float lsnr) {
        return new DfnModel() {
            @Override public Out run(float[] fe, float[] fs, int frames) {
                float[] l = new float[frames], g = new float[frames * 32], c = new float[frames * 960];
                java.util.Arrays.fill(l, lsnr);
                java.util.Arrays.fill(g, 1f);
                for (int k = 0; k < frames; k++) for (int f = 0; f < 96; f++)
                    c[k * 960 + (f * 5 + (DfnDsp.ORDER - 1 - DfnDsp.LOOKAHEAD)) * 2] = 1f;
                return new Out(l, g, c);
            }
            @Override public void close() { }
        };
    }

    /** Through a model that changes nothing, every sample comes back on its own place (no delay). */
    static void sameClock(DfnModel model) throws Exception {
        int n = 48000 * 47 + 123; // three chunks and a ragged end
        float[] x = noise(n, 0.1f, 2);
        float[] y = run(passThrough(0f), x);
        check(y.length == n, "length exact (" + y.length + " of " + n + ")");
        check(snr(x, y) > 80, "pass-through comes back on the same samples (" + fmt(snr(x, y)) + " dB)");
        float[] mute = run(passThrough(-20f), x);
        double peak = 0;
        for (float v : mute) peak = Math.max(peak, Math.abs(v));
        check(peak < 1e-6, "SNR estimate under -15 dB gives silence (peak " + peak + ")");
        check(snr(x, run(passThrough(40f), x)) > 80, "SNR estimate over 35 dB leaves the frame as it was");
    }

    /** The real networks on steady hiss with a gliding hum-free tone: the hiss in the pauses drops a lot. */
    static void cleans(DfnModel model) throws Exception {
        int n = 48000 * 8;
        float[] x = noise(n, 0.01f, 3);
        boolean[] on = new boolean[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            on[i] = (i / 24000) % 2 == 1;
            ph += 2 * Math.PI * (140 + 30 * Math.sin(i / 9000.0)) / 48000;
            if (on[i]) {
                double v = 0;
                for (int h = 1; h <= 25; h++) v += Math.sin(h * ph) / h;
                x[i] += (float) (0.15 * v);
            }
        }
        float[] y = run(model, x);
        double pauseIn = 0, pauseOut = 0;
        for (int i = 48000; i < n - 4800; i++) {
            int inBurst = i % 24000;
            if (inBurst < 4800 || inBurst > 19200 || on[i]) continue;
            pauseIn += sq(x[i]);
            pauseOut += sq(y[i]);
        }
        double drop = 10 * Math.log10(pauseIn / Math.max(1e-30, pauseOut));
        check(drop > 15, "real networks: hiss in the pauses down " + fmt(drop) + " dB");
    }

    /** 50 s in chunks against a single network run over everything. */
    static void chunks(DfnModel model) throws Exception {
        int n = 48000 * 50;
        float[] x = noise(n, 0.01f, 4);
        double ph = 0;
        for (int i = 0; i < n; i++) {
            ph += 2 * Math.PI * (180 + 40 * Math.sin(i / 20000.0)) / 48000;
            if ((i / 30000) % 3 != 0) x[i] += (float) (0.1 * (Math.sin(ph) + 0.5 * Math.sin(2 * ph) + 0.3 * Math.sin(3 * ph)));
        }
        float[] chunked = run(model, x);
        float[] whole = runWhole(model, x);
        check(snr(whole, chunked) > 30, "chunks match one long run (" + fmt(snr(whole, chunked)) + " dB)");
    }

    static void reference(DfnModel model) throws Exception {
        String in = System.getenv("DFN_REF_IN"), ref = System.getenv("DFN_REF_OUT");
        if (in == null || ref == null) { System.out.println("NOT RUN: our sound against the reference render: DFN_REF_IN and DFN_REF_OUT are not set"); return; }
        float[] x = readF32(new File(in)), r = readF32(new File(ref));
        long t0 = System.nanoTime();
        float[] y = runPf(model, x, false);
        double secs = (System.nanoTime() - t0) / 1e9;
        int n = Math.min(r.length, y.length);
        check(snr(java.util.Arrays.copyOf(r, n), java.util.Arrays.copyOf(y, n)) > 30,
                "matches the reference render (" + fmt(snr(java.util.Arrays.copyOf(r, n), java.util.Arrays.copyOf(y, n))) + " dB, "
                        + fmt(secs) + " s for " + fmt(x.length / 48000.0) + " s of audio)");
        String keep = System.getenv("DFN_REF_SAVE");
        if (keep != null) {
            writeF32(new File(keep), runPf(model, x, true));
            System.out.println("saved post-filtered render to " + keep);
        }
    }

    static void room() throws Exception {
        int n = 48000 * 20;
        float[] hum = noise(n, 0.002f, 5), plain = noise(n, 0.002f, 6);
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double t = i / 48000.0;
            float h = (float) (0.01 * Math.sin(2 * Math.PI * 60 * t) + 0.006 * Math.sin(2 * Math.PI * 120 * t)
                    + 0.004 * Math.sin(2 * Math.PI * 180 * t));
            ph += 2 * Math.PI * 155 / 48000;   // a steady-pitched speaker, the case that once looked like rings
            float v = ((i / 20000) % 2 == 1) ? (float) (0.1 * (Math.sin(ph) + 0.6 * Math.sin(2 * ph) + 0.4 * Math.sin(3 * ph))) : 0f;
            hum[i] += h + v;
            plain[i] += v;
        }
        VoiceRoomNotches.Result r = analyseArray(hum);
        check(r.humHz == 60 && r.humHarmonics.contains(1) && r.humHarmonics.contains(2)
                && r.filter().contains("bandreject=f=60:") && r.filter().contains("bandreject=f=120:"),
                "hum finder: 60 Hz hum and overtone found (" + r.describe() + ")");
        VoiceRoomNotches.Result q = analyseArray(plain);
        check(q.isEmpty() && q.filter().isEmpty(), "hum finder: no hum, no false ring on a steady voice (" + q.describe() + ")");
    }

    static VoiceRoomNotches.Result analyseArray(float[] x) throws Exception {
        File f = File.createTempFile("room", ".f32");
        try { writeF32(f, x); return VoiceRoomNotches.analyse(f); } finally { f.delete(); }
    }

    static void chains() {
        check(VoiceCleanChains.steps(VoiceCleanChains.ALL).equals(java.util.Arrays.asList(VoiceCleanChains.Step.NOISE,
                VoiceCleanChains.Step.ECHO, VoiceCleanChains.Step.ROOM, VoiceCleanChains.Step.MIC, VoiceCleanChains.Step.LOUDNESS)),
                "Do it all: noise, room echo, hum & ring, mic, loudness, in that order");
        check(VoiceCleanChains.steps(VoiceCleanChains.ECHO).equals(java.util.Arrays.asList(VoiceCleanChains.Step.NOISE,
                        VoiceCleanChains.Step.ECHO)) && VoiceCleanChains.filters(VoiceCleanChains.ECHO, "x").equals("anull"),
                "Remove room echo: noise first, then the echo model, nothing else (as its explainer says)");
        check(VoiceCleanChains.steps(VoiceCleanChains.NOISE).equals(java.util.Collections.singletonList(VoiceCleanChains.Step.NOISE))
                        && VoiceCleanChains.filters(VoiceCleanChains.NOISE, null).equals("anull"),
                "Remove background noise: the model only");
        check(VoiceCleanChains.steps(VoiceCleanChains.WIND).equals(java.util.Arrays.asList(VoiceCleanChains.Step.WIND_CUT,
                        VoiceCleanChains.Step.NOISE, VoiceCleanChains.Step.LOUDNESS))
                        && VoiceCleanChains.filters(VoiceCleanChains.WIND, "x").equals("anull")
                        && VoiceCleanChains.handles(VoiceCleanChains.WIND),
                "Windy outside: low cut, then the model, then loudness; no echo step, no hum step");
        check(VoiceCleanChains.filters(VoiceCleanChains.ROOM, "").equals("anull")
                        && VoiceCleanChains.filters(VoiceCleanChains.ROOM, "bandreject=f=60:t=q:w=10").equals("bandreject=f=60:t=q:w=10"),
                "Cut hum & room ring: only what was found, nothing when nothing was");
        check(VoiceCleanChains.filters(VoiceCleanChains.ALL, "bandreject=f=60:t=q:w=10")
                        .equals("bandreject=f=60:t=q:w=10," + VoiceCleanChains.MIC_POLISH)
                        && VoiceCleanChains.filters(VoiceCleanChains.MIC, "x").equals(VoiceCleanChains.MIC_POLISH),
                "notches before the mic polish; the mic button ignores notches");
        String polish = VoiceCleanChains.MIC_POLISH, guard = VoiceCleanChains.OVER_THE_TOP;
        int mics = polish.replace(guard, "").split(",").length;
        check(mics == 8, "the mic polish is the eight steps its explainer lists (" + mics + ")");
        check(polish.contains(guard + ",deesser="), "and a guard nobody hears, right before the de-esser, for sound over full scale");
    }

    // ── helpers ──

    static float[] run(DfnModel m, float[] x) throws Exception { return runPf(m, x, true); }

    static float[] runPf(DfnModel m, float[] x, boolean pf) throws Exception {
        File in = File.createTempFile("dfn-in", ".f32"), out = File.createTempFile("dfn-out", ".f32");
        try {
            writeF32(in, x);
            DeepFilterNet.processFile(in, out, m, pf, null, null);
            return readF32(out);
        } finally { in.delete(); out.delete(); }
    }

    /** The same maths with the whole signal in one network run (no chunks). */
    static float[] runWhole(DfnModel m, float[] x) throws Exception {
        int n = x.length, frames = (n + DfnDsp.HOP - 1) / DfnDsp.HOP + 1 + DeepFilterNet.EXTRA;
        float[] xp = new float[(frames + 1) * DfnDsp.HOP];
        System.arraycopy(x, 0, xp, DfnDsp.HOP, n);
        DfnDsp.Stft s = new DfnDsp.Stft();
        DfnDsp.Norm norm = new DfnDsp.Norm();
        float[][] sr = new float[frames + 2][DfnDsp.BINS], si = new float[frames + 2][DfnDsp.BINS];
        float[] fe = new float[frames * 32], fs = new float[2 * frames * 96], f = new float[DfnDsp.FFT];
        for (int k = 0; k < frames; k++) {
            System.arraycopy(xp, k * DfnDsp.HOP, f, 0, DfnDsp.FFT);
            s.analyse(f, sr[k + 2], si[k + 2]);
            norm.features(sr[k + 2], si[k + 2], fe, k * 32, fs, k * 96, (frames + k) * 96);
        }
        DfnModel.Out o = m.run(fe, fs, frames);
        float[] out = new float[(frames + 2) * DfnDsp.HOP];
        float[] er = new float[DfnDsp.BINS], ei = new float[DfnDsp.BINS], y = new float[DfnDsp.FFT];
        int last = frames - DeepFilterNet.EXTRA;
        for (int t = 0; t < last; t++) {
            int k = t + DfnDsp.OUT_SHIFT;
            DfnDsp.enhance(sr, si, t + 2, o.lsnr[k], o.gains, k * 32, o.coefs, k * 960, true, er, ei);
            s.synthesise(er, ei, y);
            for (int i = 0; i < DfnDsp.FFT; i++) out[t * DfnDsp.HOP + i] += y[i];
        }
        return java.util.Arrays.copyOfRange(out, DfnDsp.HOP, DfnDsp.HOP + n);
    }

    static float[] noise(int n, float amp, long seed) {
        Random r = new Random(seed);
        float[] x = new float[n];
        for (int i = 0; i < n; i++) x[i] = (float) r.nextGaussian() * amp;
        return x;
    }

    static double snr(float[] ref, float[] y) {
        double s = 0, e = 0;
        for (int i = 0; i < ref.length; i++) { s += sq(ref[i]); e += sq(ref[i] - y[i]); }
        return 10 * Math.log10(s / Math.max(1e-30, e));
    }

    static double sq(double v) { return v * v; }
    static String fmt(double v) { return String.format(java.util.Locale.US, "%.1f", v); }

    static byte[] bytes(String path) throws IOException { return Files.readAllBytes(new File(path).toPath()); }

    static void writeF32(File f, float[] x) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(x.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float v : x) b.putFloat(v);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
    }

    static float[] readF32(File f) throws IOException {
        byte[] all = Files.readAllBytes(f.toPath());
        ByteBuffer b = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        float[] x = new float[all.length / 4];
        for (int i = 0; i < x.length; i++) x[i] = b.getFloat();
        return x;
    }
}
