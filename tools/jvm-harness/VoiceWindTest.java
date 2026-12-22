package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.util.Locale;
import java.util.Random;

/**
 * "Windy outside" (VoiceCleanChains.WIND): the app's own cache and voice bake on the PC (run-voicepreview.py VoiceWindTest). A voice in
 * gusting wind comes out with the rumble gone, the voice kept and the loudness at -16 LUFS. Compared with plain
 * "Remove background noise" on the same clip, so the low cut has to earn its place: at least 3 dB (half) less rumble left; 12-22 measured 5 dB.
 */
public final class VoiceWindTest {
    static final int SR = 48000, SECS = 24;
    static final double GUST = Double.parseDouble(System.getProperty("gust", "9"));

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        float[] voice = new float[SR * SECS], windy = new float[SR * SECS];
        make(voice, windy);
        File src = new File(dir, "wind.wav");
        writeWav(src, windy);
        BakedAudioCache cache = new BakedAudioCache(new Context());
        File project = new File(dir, "project"), previews = new File(dir, "previews");
        project.mkdirs();
        previews.mkdirs();
        String[] err = new String[1];
        float[][] out = new float[2][];
        String[] chains = {VoiceCleanChains.NOISE, VoiceCleanChains.WIND};
        for (int i = 0; i < 2; i++) {
            BakedAudioCache.Result r = cache.bakeSync(project,
                    new BakedAudioCache.Request(Uri.fromFile(src), 0, SECS * 1000L, chains[i]), null, err);
            VoicePreviewTest.check(r != null, chains[i] + " bakes (" + err[0] + ")");
            if (r == null) { VoicePreviewTest.finish(); return; }
            out[i] = VoicePreviewTest.decode(r.bakedFile);
            VoicePreviewTest.check(Math.abs(out[i].length - windy.length) < SR / 20,
                    String.format(Locale.US, "%s keeps the clip's length (%.0f ms)", chains[i], out[i].length / 48.0));
            if (i == 1) {
                double lufs = lufs(r.bakedFile);
                VoicePreviewTest.check(Math.abs(lufs + 16) <= 1.0, String.format(Locale.US, "Windy outside lands at -16 LUFS (%.1f)", lufs));
            }
        }
        // Rumble against voice, each measured in its own band, so an overall gain change cannot help.
        double before = rumble(windy), noise = rumble(out[0]), wind = rumble(out[1]);
        System.out.printf(Locale.US, "rumble under the voice: source %.1f dB, Remove background noise %.1f dB, Windy outside %.1f dB%n",
                before, noise, wind);
        VoicePreviewTest.check(wind <= before - 30, String.format(Locale.US, "the rumble drops 30 dB or more against the voice (%.1f dB)", before - wind));
        VoicePreviewTest.check(wind <= noise - 3, String.format(Locale.US, "the low cut beats the noise model alone (%.1f dB better)", noise - wind));
        // Even loudness rides the level a little, so the clean voice and the model-alone version get the same step.
        float[] ref = even(dir, voice);
        double simNoise = likeness(ref, even(dir, out[0])), simWind = likeness(ref, out[1]);
        VoicePreviewTest.check(simWind >= simNoise - 0.02 && simWind > 0.8, String.format(Locale.US,
                "the voice is kept as well as by the model alone (likeness to the clean voice %.3f, model alone %.3f, source %.3f)",
                simWind, simNoise, likeness(ref, even(dir, windy))));

        BakedAudioCache.Result p = cache.bakeSync(previews,
                BakedAudioCache.preview(Uri.fromFile(src), 12000, SECS * 1000L, VoiceCleanChains.WIND), null, err);
        VoicePreviewTest.check(p != null, "the preview renders (" + err[0] + ")");
        if (p != null) {
            float[] a = VoicePreviewTest.decode(p.bakedFile), b = VoicePreviewTest.decode(BakedAudioCache.previewBefore(p.bakedFile));
            double raw = rumble(java.util.Arrays.copyOfRange(windy, 12 * SR, 17 * SR));
            VoicePreviewTest.check(Math.abs(a.length / 48.0 - 5000) <= 30, "the preview is 5 s");
            VoicePreviewTest.check(Math.abs(rumble(b) - raw) < 1 && rumble(a) < raw - 30, String.format(Locale.US,
                    "its Before still has the wind (%.1f dB, source %.1f) and its After does not (%.1f)", rumble(b), raw, rumble(a)));
        }
        VoicePreviewTest.finish();
    }

    /** Real speech in wind: rumble below 80 Hz in slow gusts plus a lighter rush above it. */
    static void make(float[] voice, float[] windy) throws Exception {
        float[] spoken = VoicePreviewTest.decode(new File(System.getProperty("spoken")));
        if (spoken.length < voice.length) throw new IllegalStateException("speech too short: " + spoken.length / SR + " s");
        System.arraycopy(spoken, 0, voice, 0, voice.length);
        double e = 0;
        for (float v : voice) e += v * v;
        double g = 0.03 / Math.sqrt(e / voice.length);
        Random rnd = new Random(5);
        double l1 = 0, l2 = 0, m = 0;
        for (int i = 0; i < voice.length; i++) {
            voice[i] *= g;
            double t = i / (double) SR, gust = 0.35 + 0.65 * Math.pow(Math.sin(2 * Math.PI * 0.13 * t + 1), 2), n = rnd.nextGaussian();
            l1 += (n - l1) * 0.006;
            l2 += (l1 - l2) * 0.006;
            m += (n - m) * 0.06;
            windy[i] = (float) Math.max(-1, Math.min(1, voice[i] + gust * (GUST * l2 + 0.03 * m)));
        }
    }

    /** Energy below 80 Hz against energy 130 Hz to 4 kHz, dB. */
    static double rumble(float[] x) {
        return 10 * Math.log10(energy(x, 0, 80) / energy(x, 130, 4000));
    }

    static double energy(float[] x, double lo, double hi) {
        double[] y = new double[x.length];
        for (int i = 0; i < y.length; i++) y[i] = x[i];
        for (int k = 0; k < 3; k++) {
            if (lo > 0) biquad(y, lo, true);
            biquad(y, hi, false);
        }
        double e = 1e-12;
        for (int i = SR; i < y.length; i++) e += y[i] * y[i];
        return e;
    }

    static void biquad(double[] x, double f, boolean high) {
        double w = 2 * Math.PI * f / SR, c = Math.cos(w), al = Math.sin(w) / Math.sqrt(2), a0 = 1 + al;
        double b0 = (high ? 1 + c : 1 - c) / 2 / a0, b1 = (high ? -(1 + c) : 1 - c) / a0, a1 = -2 * c / a0, a2 = (1 - al) / a0;
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < x.length; i++) {
            double v = b0 * x[i] + b1 * x1 + b0 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x[i]; y2 = y1; y1 = v; x[i] = v;
        }
    }

    /** Correlation of the 130 Hz to 4 kHz loudness curves (10 ms steps): 1 = the same syllables. */
    static double likeness(float[] a, float[] b) {
        double[] x = env(a), y = env(b);
        int n = Math.min(x.length, y.length);
        double mx = 0, my = 0, xy = 0, xx = 0, yy = 0;
        for (int i = 100; i < n; i++) { mx += x[i]; my += y[i]; }
        mx /= n - 100; my /= n - 100;
        for (int i = 100; i < n; i++) { xy += (x[i] - mx) * (y[i] - my); xx += (x[i] - mx) * (x[i] - mx); yy += (y[i] - my) * (y[i] - my); }
        return xy / Math.sqrt(xx * yy);
    }

    static double[] env(float[] a) {
        double[] y = new double[a.length];
        for (int i = 0; i < y.length; i++) y[i] = a[i];
        for (int k = 0; k < 2; k++) { biquad(y, 130, true); biquad(y, 4000, false); }
        double[] e = new double[y.length / 480];
        for (int i = 0; i < e.length; i++) { double s = 0; for (int j = 0; j < 480; j++) s += y[i * 480 + j] * y[i * 480 + j]; e[i] = Math.sqrt(s / 480); }
        return e;
    }

    static float[] even(File dir, float[] x) throws Exception {
        File in = new File(dir, "even-in.wav"), out = new File(dir, "even-out.wav");
        writeWav(in, x);
        Process p = new ProcessBuilder("ffmpeg", "-nostdin", "-v", "error", "-y", "-i", in.getPath(), "-af",
                "loudnorm=I=-16:TP=-1.5:LRA=11", "-ar", "48000", out.getPath()).inheritIO().start();
        p.waitFor();
        return VoicePreviewTest.decode(out);
    }

    static double lufs(File f) throws Exception {
        Process p = new ProcessBuilder("ffmpeg", "-nostdin", "-hide_banner", "-i", f.getPath(), "-af", "ebur128", "-f", "null", "-")
                .redirectErrorStream(true).start();
        p.getOutputStream().close();
        String s = new String(p.getInputStream().readAllBytes());
        p.waitFor();
        s = s.substring(s.lastIndexOf("I:") + 2).trim();
        return Double.parseDouble(s.substring(0, s.indexOf(' ')));
    }

    static void writeWav(File f, float[] x) throws Exception {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + x.length * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + x.length * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(SR).putInt(SR * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(x.length * 2);
        for (float v : x) b.putShort((short) Math.round(v * 32767));
        java.nio.file.Files.write(f.toPath(), b.array());
    }
}
