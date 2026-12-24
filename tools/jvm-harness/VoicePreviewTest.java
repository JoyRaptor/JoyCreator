package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import java.util.Random;

/**
 * VOX-3b: a clean-up preview (about 5 s from the playhead) sounds like the same seconds of the full clean-up, so what
 * the owner hears before Apply is what Apply gives him. The app's own cache and voice bake, desktop FFmpeg, the real
 * DeepFilterNet3 networks (run-voicepreview.py). Control: the same preview against a cut 250 ms off must come out far
 * apart, so the comparison can fail. The model's warm-up before the preview helps (VOICE_PREVIEW_WARM=0 to compare).
 */
public final class VoicePreviewTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        File src = new File(dir, "voicepreview-src.wav");
        writeVoiceInNoise(src, 40);
        Uri uri = Uri.fromFile(src);
        BakedAudioCache cache = new BakedAudioCache(new Context());
        File projectDir = new File(dir, "project"), previewDir = new File(dir, "previews");
        projectDir.mkdirs();
        previewDir.mkdirs();

        String[] err = new String[1];
        long began = System.nanoTime();
        java.util.List<Float> bar = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        BakedAudioCache.Result full = cache.bakeSync(projectDir,
                new BakedAudioCache.Request(uri, 0, 40000, VoiceCleanChains.NOISE), bar::add, err);
        long took = (System.nanoTime() - began) / 1_000_000;
        check(full != null, "the full clean-up bakes (" + err[0] + ")");
        if (full == null) { finish(); return; }
        boolean up = bar.size() >= 2;
        for (int i = 1; i < bar.size(); i++) up &= bar.get(i) >= bar.get(i - 1) || bar.get(i) == 1f;
        String costs = new Context().getSharedPreferences("voice_clean_costs", 0).getString("steps", "");
        check(up && costs.contains("noise="), "its bar only goes up (" + bar.size() + " steps) and what it cost here is kept: " + costs);
        long told = BakedAudioCache.takesMs(new Context(), VoiceCleanChains.NOISE, 40000);
        check(told > took / 3 && told < took * 3, "40 s: took " + took + " ms here, the next is told as " + told + " ms");
        float[] whole = decode(full.bakedFile);
        System.out.println("warm-up " + BakedAudioCache.PREVIEW_WARM_MS + " ms");

        for (long at : new long[]{3000, 22000, 34500}) {
            long t0 = System.nanoTime();
            BakedAudioCache.Result r = cache.bakeSync(previewDir,
                    BakedAudioCache.preview(uri, at, 40000, VoiceCleanChains.NOISE), null, err);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            check(r != null, "preview at " + at + " ms bakes (" + err[0] + ")");
            if (r == null) continue;
            float[] p = decode(r.bakedFile);
            long expectMs = Math.min(BakedAudioCache.PREVIEW_MS, 40000 - at);
            check(Math.abs(p.length / 48.0 - expectMs) <= 30, String.format(Locale.US,
                    "preview at %d ms is %d ms long, from 0 (%.1f ms)", at, expectMs, p.length / 48.0));
            int off = (int) (at * 48);
            int n = Math.min(p.length, whole.length - off);
            double sig = 0, diff = 0;
            for (int i = 0; i < n; i++) {
                double a = whole[off + i], b = p[i];
                sig += a * a;
                diff += (a - b) * (a - b);
            }
            double snr = 10 * Math.log10(sig / Math.max(1e-12, diff));
            check(snr >= 20, String.format(Locale.US,
                    "preview at %d ms sounds like the same seconds of the full clean-up (%.1f dB apart, need 20; %d ms to render)",
                    at, snr, ms));
            if (at == 22000) {
                double sig2 = 0, diff2 = 0;
                int off2 = off + 250 * 48;
                for (int i = 0; i < n && off2 + i < whole.length; i++) {
                    double a = whole[off2 + i], b = p[i];
                    sig2 += a * a;
                    diff2 += (a - b) * (a - b);
                }
                double wrong = 10 * Math.log10(sig2 / Math.max(1e-12, diff2));
                check(wrong < 10, String.format(Locale.US,
                        "control: the same preview against a cut 250 ms later is told apart (%.1f dB)", wrong));
            }
            File before = BakedAudioCache.previewBefore(r.bakedFile);
            float[] untouched = decode(before);
            check(Math.abs(untouched.length - p.length) <= 48 * 25, String.format(Locale.US,
                    "preview at %d ms has its untouched before, as long (%.1f ms)", at, untouched.length / 48.0));
            r.bakedFile.delete();
            before.delete();
        }
        doItAll(cache, uri, projectDir, previewDir);
        finish();
    }

    /** VOX-3e: Do it all previews through all five steps, and its Before is the source untouched. */
    static void doItAll(BakedAudioCache cache, Uri uri, File projectDir, File previewDir) throws Exception {
        String[] err = new String[1];
        BakedAudioCache.Result full = cache.bakeSync(projectDir,
                new BakedAudioCache.Request(uri, 0, 40000, VoiceCleanChains.ALL), null, err);
        BakedAudioCache.Result r = cache.bakeSync(previewDir, BakedAudioCache.preview(uri, 22000, 40000, VoiceCleanChains.ALL), null, err);
        check(full != null && r != null, "Do it all bakes whole and as a preview (" + err[0] + ")");
        if (full == null || r == null) return;
        float[] whole = decode(full.bakedFile), p = decode(r.bakedFile), src = decode(new File(uri.getPath()));
        float[] before = decode(BakedAudioCache.previewBefore(r.bakedFile));
        check(Math.abs(p.length / 48.0 - 5000) <= 30 && r.workMs > 0, String.format(Locale.US,
                "Do it all's preview is 5 s (%.1f ms) and says how long it took (%d ms)", p.length / 48.0, r.workMs));
        double same = snr(whole, 22000 * 48, p), off = snr(whole, 22250 * 48, p);
        check(same >= 10 && off < 3, String.format(Locale.US,
                "it sounds like the same seconds of the full Do it all, level matched (%.1f dB apart, need 10; 250 ms off: %.1f)", same, off));
        check(snr(src, 22000 * 48, before) >= 20, String.format(Locale.US, "its Before is the source untouched (%.1f dB)", snr(src, 22000 * 48, before)));
        // two previews near the end of a short clip share a span and must not share a file
        check(!cache.fileFor(previewDir, BakedAudioCache.preview(uri, 8000, 9000, VoiceCleanChains.ALL))
                .equals(cache.fileFor(previewDir, BakedAudioCache.preview(uri, 6000, 9000, VoiceCleanChains.ALL))),
                "two spots near a short clip's end are two files");
    }

    /** dB between x from {@code off} and y, after the best single gain. */
    static double snr(float[] x, int off, float[] y) {
        double xy = 0, yy = 0, xx = 0;
        for (int i = 0; i < y.length && off + i < x.length; i++) { xy += x[off + i] * y[i]; yy += y[i] * y[i]; xx += x[off + i] * x[off + i]; }
        double g = xy / Math.max(1e-12, yy);
        return 10 * Math.log10(xx / Math.max(1e-12, xx - 2 * g * xy + g * g * yy));
    }

    static void finish() {
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail > 0 ? 1 : 0);   // the voice worker thread would keep the JVM alive
    }

    /** f32 mono 48 kHz samples of an audio file, by the desktop ffmpeg. */
    static float[] decode(File f) throws Exception {
        Process p = new ProcessBuilder("ffmpeg", "-nostdin", "-v", "error", "-i", f.getPath(), "-ac", "1", "-ar", "48000",
                "-f", "f32le", "-").redirectError(ProcessBuilder.Redirect.DISCARD).start();
        p.getOutputStream().close();
        byte[] b;
        try (InputStream in = p.getInputStream()) { b = in.readAllBytes(); }
        p.waitFor();
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        float[] x = new float[b.length / 4];
        for (int i = 0; i < x.length; i++) x[i] = bb.getFloat();
        return x;
    }

    /** Hiss and hum under a wobbling, syllable-like tone (about 0.25 s on, 0.15 s off). */
    static void writeVoiceInNoise(File f, int seconds) throws Exception {
        int rate = 48000, n = rate * seconds;
        Random rnd = new Random(11);
        ByteArrayOutputStream data = new ByteArrayOutputStream(n * 2);
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) rate;
            double f0 = 160 + 60 * Math.sin(2 * Math.PI * 0.7 * t);
            phase += 2 * Math.PI * f0 / rate;
            double on = (t % 0.4) < 0.25 ? Math.sin(Math.PI * (t % 0.4) / 0.25) : 0;
            double voice = on * (Math.sin(phase) + 0.5 * Math.sin(2 * phase) + 0.3 * Math.sin(3 * phase)) * 6000;
            double v = voice + rnd.nextGaussian() * 700 + 500 * Math.sin(2 * Math.PI * 50 * t);
            int s = (int) Math.max(-32768, Math.min(32767, v));
            data.write(s & 255);
            data.write((s >> 8) & 255);
        }
        byte[] pcm = data.toByteArray();
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(f))) {
            out.writeBytes("RIFF"); out.writeInt(Integer.reverseBytes(36 + pcm.length));
            out.writeBytes("WAVEfmt "); out.writeInt(Integer.reverseBytes(16));
            out.writeShort(Short.reverseBytes((short) 1)); out.writeShort(Short.reverseBytes((short) 1));
            out.writeInt(Integer.reverseBytes(rate)); out.writeInt(Integer.reverseBytes(rate * 2));
            out.writeShort(Short.reverseBytes((short) 2)); out.writeShort(Short.reverseBytes((short) 16));
            out.writeBytes("data"); out.writeInt(Integer.reverseBytes(pcm.length)); out.write(pcm);
        }
    }
}
