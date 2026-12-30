package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.util.Locale;

/**
 * Clean-ups on awkward sound: silence, very loud, 8 kHz, a voice on one side only, two sides that cancel each other out, two
 * people one on each side, music under speech, one second. run-voicepreview.py VoiceAwkwardTest: the app's own bake, desktop
 * FFmpeg, the real networks. BAKE=<a folder> only cleans the .wav files in it. SPEECH=<a file with a person talking>, a dozen seconds or more; without it only what needs no words is checked.
 */
public final class VoiceAwkwardTest {
    static void check(boolean ok, String what) { VoicePreviewTest.check(ok, what); }

    static final String[] ALL = {VoiceCleanChains.NOISE, VoiceCleanChains.ECHO, VoiceCleanChains.ROOM, VoiceCleanChains.MIC, VoiceCleanChains.WIND, VoiceCleanChains.ALL};

    /** Both sides as they are played: one channel sounds on both, at its own strength (FFmpeg's own way takes 3 dB off it). */
    static float[] sides(File f) throws Exception {
        Process p = new ProcessBuilder("ffmpeg", "-nostdin", "-v", "error", "-i", f.getPath(), "-af", one(f) ? "pan=stereo|c0=c0|c1=c0" : "anull", "-ar", "48000", "-f", "f32le", "-")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        java.nio.FloatBuffer b = java.nio.ByteBuffer.wrap(p.getInputStream().readAllBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        float[] x = new float[b.remaining()];
        b.get(x);
        return x;
    }

    static boolean one(File f) throws Exception {
        Process p = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "a", "-show_entries", "stream=channels", "-of", "csv=p=0", f.getPath()).start();
        return new String(p.getInputStream().readAllBytes()).trim().startsWith("1");
    }

    static double db(float[] x, int side) { double e = 0; int n = 0; for (int i = side; i < x.length; i += 2, n++) e += x[i] * x[i]; return 10 * Math.log10(e / Math.max(1, n) + 1e-12); }
    static double both(float[] x) { double e = 0; for (float v : x) e += v * v; return 10 * Math.log10(e / Math.max(1, x.length / 2) + 1e-12); }
    static double peak(float[] x) { double p = 0; for (float v : x) p = Math.max(p, Math.abs(v)); return p; }
    static int flat(float[] x) { int n = 0; for (float v : x) if (Math.abs(v) >= 0.999f) n++; return n; }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]), project = new File(dir, "project");
        project.mkdirs();
        BakedAudioCache cache = new BakedAudioCache(new Context());
        String said = System.getenv("SPEECH");
        String[] err = new String[1];
        String listen = System.getenv("BAKE");
        if (listen != null) {       // only this: every .wav in that folder cleaned, each result beside it, to be listened to
            for (File f : new File(listen).listFiles((d, n) -> n.endsWith(".wav"))) for (String c : new String[]{VoiceCleanChains.NOISE, VoiceCleanChains.ALL}) {
                BakedAudioCache.Result r = cache.bakeSync(project, new BakedAudioCache.Request(Uri.fromFile(f), 0, VoicePreviewTest.decode(f).length / 48, c), null, err);
                check(r != null, f.getName() + ", " + c + " " + (err[0] == null ? "" : err[0]));
                if (r != null) java.nio.file.Files.copy(r.bakedFile.toPath(), new File(listen, f.getName().replace(".wav", "-" + c + ".m4a")).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            VoicePreviewTest.finish();
        }
        File silence = new File(dir, "silence.wav"), hiss = new File(dir, "hiss.wav"), low = new File(dir, "low.wav");
        VoiceEdgesTest.ffmpeg("-f", "lavfi", "-i", "anullsrc=r=48000:cl=mono", "-t", "5", silence.getPath());
        VoiceEdgesTest.ffmpeg("-f", "lavfi", "-i", "anoisesrc=r=44100:a=0.0003:d=5", hiss.getPath());
        for (File f : new File[]{silence, hiss}) for (String c : ALL) {
            BakedAudioCache.Result r = cache.bakeSync(project, VoiceLoudnessTest.req(f, 5, c), null, err);
            float[] x = r == null ? new float[0] : sides(r.bakedFile);
            check(r != null && Math.abs(x.length / 96000.0 - 5) < 0.1 && peak(x) < 0.02, String.format(Locale.US, "%s, %s: stays quiet (peak %.4f) %s", f.getName(), c, peak(x), err[0] == null ? "" : err[0]));
        }
        if (said == null) { System.out.println("NOT RUN: spoken words, awkward sound: SPEECH is not set"); VoicePreviewTest.finish(); return; }
        File talk = new File(dir, "talk.wav");
        VoiceEdgesTest.ffmpeg("-i", said, "-t", "12", "-ac", "1", "-ar", "48000", talk.getPath());
        String[][] kinds = {
                {"plain", "anull"},
                {"peaks at full scale", "loudnorm=I=-6:TP=-0.1:LRA=3,aresample=48000"},
                {"far too loud, cut flat", "volume=30dB,aformat=sample_fmts=s16"},
                {"louder than full scale (float)", "volume=20dB"},
                {"8 kHz", "aresample=8000"},
                {"both sides the same", "pan=stereo|c0=c0|c1=c0"},
                {"left side only", "pan=stereo|c0=c0|c1=0*c0"},
                {"right side only", "pan=stereo|c0=0*c0|c1=c0"},
                {"sides that cancel out", "pan=stereo|c0=c0|c1=-1*c0"},
                {"sides that nearly cancel out", "pan=stereo|c0=c0|c1=-0.9*c0"},
        };
        for (String[] k : kinds) {
            File f = new File(dir, k[0].replaceAll("[^a-z0-9]+", "-") + ".wav");
            VoiceEdgesTest.ffmpeg("-i", talk.getPath(), "-af", k[1], "-c:a", k[0].contains("float") ? "pcm_f32le" : "pcm_s16le", f.getPath());
            float[] src = sides(f);
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < ALL.length; i++) {
                BakedAudioCache.Result r = cache.bakeSync(project, VoiceLoudnessTest.req(f, 12, ALL[i]), null, err);
                if (r == null) { check(false, k[0] + ", " + ALL[i] + ": " + err[0]); continue; }
                float[] x = sides(r.bakedFile);
                double more = both(x) - both(src), top = peak(x);
                if (k[0].startsWith("louder")) check(!ALL[i].equals(VoiceCleanChains.MIC) && !ALL[i].equals(VoiceCleanChains.ALL) || top <= 1, k[0] + ", " + ALL[i] + ": no blast (peak " + Math.round(top * 100) / 100.0 + ")");
                else if (k[0].startsWith("far")) check(top <= 2 && both(x) > -40, k[0] + ", " + ALL[i] + ": the voice is there and no blast (peak " + Math.round(top * 100) / 100.0 + ")");
                else {
                    boolean levelled = ALL[i].equals(VoiceCleanChains.WIND) || ALL[i].equals(VoiceCleanChains.ALL), mic = ALL[i].equals(VoiceCleanChains.MIC);
                    check(levelled ? Math.abs(both(x) + 14.6) < 2.5 : mic ? more > -6 && more < 0 : Math.abs(more) < 1.6, String.format(Locale.US, "%s, %s: as loud as it should be (%+.1f dB, peak %.2f)", k[0], ALL[i], more, top));
                    check(top <= Math.max(1.05, 1.35 * peak(src)), k[0] + ", " + ALL[i] + ": not over the top");
                }
                s.append(String.format(Locale.US, "  %s %+.1f dB peak %.2f flat %d;", ALL[i].substring(6), both(x) - both(src), peak(x), flat(x)));
            }
            System.out.printf(Locale.US, "%s (%.1f dB, peak %.2f, flat %d):%s%n", k[0], both(src), peak(src), flat(src), s);
        }
        VoicePreviewTest.finish();
    }
}
