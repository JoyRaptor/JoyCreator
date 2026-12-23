import com.fadcam.ui.faditor.audio.LoudnessAnalyzer;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * HYG5-b, STATE row "Loudness normalisation (EBU R128)": the REAL LoudnessAnalyzer, its ffmpeg commands run by the
 * desktop ffmpeg (stubs-ffmpeg). A quiet take with a picture is measured, normalised to -16 LUFS the way export does it
 * (out to a ".loudnorm.tmp" name), and measured again; the picture survives; the Clean chain runs too; silence is refused.
 */
public class LoudnessRealFfmpegTest {
    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) { passes++; System.out.println("ok   " + what); } else { fails++; System.out.println("FAIL " + what); }
    }

    static String ffmpeg() { return System.getProperty("harness.ffmpeg", "ffmpeg"); }

    static int run(String... a) throws Exception {
        List<String> args = new ArrayList<>();
        args.add(ffmpeg()); args.add("-hide_banner"); args.add("-loglevel"); args.add("error");
        args.addAll(Arrays.asList(a));
        Process p = new ProcessBuilder(args).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        int rc = p.waitFor();
        if (rc != 0) System.out.println(out);
        return rc;
    }

    static boolean hasVideo(File f) throws Exception {
        Process p = new ProcessBuilder(ffmpeg(), "-hide_banner", "-i", f.getAbsolutePath()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        p.waitFor();
        return out.contains("Video: ");
    }

    static String ff(String cmd) { return com.arthenica.ffmpegkit.FFmpegKit.execute(cmd).getAllLogsAsString(); }

    /** The samples of a file, two channels, 48 kHz. */
    static short[] samples(File f) throws Exception {
        File raw = new File(f.getParentFile(), f.getName() + ".pcm");
        run("-y", "-i", f.getAbsolutePath(), "-f", "s16le", "-ac", "2", "-ar", "48000", raw.getAbsolutePath());
        byte[] b = Files.readAllBytes(raw.toPath());
        short[] s = new short[b.length / 2];
        java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s);
        return s;
    }

    /** W1-P014 (H2), send just the sound: each file from the exact mix, its loudness, and the size the button said. */
    static void send(File dir) throws Exception {
        int secs = 40, n = secs * 48000;
        java.util.Random r = new java.util.Random(5);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        double low = 0;
        for (int i = 0; i < n; i++) {   // words and pauses, quietly
            double t = i / 48000.0, say = Math.max(0, Math.sin(2 * Math.PI * t / 2.3)) * (0.6 + 0.4 * Math.sin(2 * Math.PI * 3.7 * t));
            low += 0.2 * (r.nextGaussian() - low);
            double v = say * (0.05 * Math.sin(2 * Math.PI * 180 * t) + 0.03 * Math.sin(2 * Math.PI * 1100 * t) + 0.03 * low);
            b.putShort((short) Math.round(v * 32767)).putShort((short) Math.round(v * 0.9 * 32767));
        }
        File mix = new File(dir, "send-mix.s16");
        Files.write(mix.toPath(), b.array());
        String heard = LoudnessAnalyzer.applyParams(ff(com.fadcam.ui.faditor.export.SoundFile.measure(mix.getAbsolutePath(), 48000, 2)));
        check(heard != null && heard.startsWith("measured_I=-"), "the whole mix is listened to: " + heard);
        for (com.fadcam.ui.faditor.export.SoundFile.Kind k : com.fadcam.ui.faditor.export.SoundFile.Kind.values()) for (boolean podcast : new boolean[]{false, true}) {
            com.fadcam.ui.faditor.export.SoundFile f = new com.fadcam.ui.faditor.export.SoundFile(k, podcast);
            check(com.fadcam.ui.faditor.export.SoundFile.of(f.id()).id().equals(f.id()), "its name reads back: " + f.id());
            File out = new File(dir, k + (podcast ? "-p" : "") + ".exporting.made");   // the name says nothing about the kind, as in the export
            String said = ff(f.write(mix.getAbsolutePath(), 48000, 2, out.getAbsolutePath(), podcast ? heard : null));
            check(out.length() > 0, f.id() + " is written" + (out.length() > 0 ? "" : ": " + said));
            if (out.length() == 0) continue;
            double off = out.length() / (double) com.fadcam.ui.faditor.export.SoundFile.bytes(k, secs * 1000L);
            check(off > (k == com.fadcam.ui.faditor.export.SoundFile.Kind.M4A ? 0.3 : 0.93) && off < 1.07, String.format(java.util.Locale.US, "%s is as big as it was said to be, or an M4A smaller (%.2f times)", f.id(), off));
            short[] s = samples(out);
            check(Math.abs(s.length / 2 - n) <= 48000 / 10, f.id() + " is as long as the mix: " + s.length / 96 + " ms");
            LoudnessAnalyzer.Result l = LoudnessAnalyzer.measure(out);
            if (podcast) check(l != null && Math.abs(l.integratedLUFS + 16) <= 0.6, f.id() + " is as loud as a podcast: " + l);
            else {
                double same = 0;
                for (int i = 0; i < Math.min(s.length, n * 2); i++) { double d = b.getShort(i * 2) - s[i]; same += d * d; }
                if (k == com.fadcam.ui.faditor.export.SoundFile.Kind.WAV) check(same == 0 && s.length == n * 2, "a WAV is the mix, sample for sample");
                else check(l != null, f.id() + " keeps its own loudness: " + l);
            }
        }
        Files.write(mix.toPath(), new byte[48000 * 4 * 4]);
        check(LoudnessAnalyzer.applyParams(ff(com.fadcam.ui.faditor.export.SoundFile.measure(mix.getAbsolutePath(), 48000, 2))) == null, "silence has no loudness to set");
    }

    public static void main(String[] x) throws Exception {
        File dir = Files.createTempDirectory("loudness-real").toFile();
        send(dir);
        File take = new File(dir, "take.mp4");
        // A quiet take: a tone that swells and falls under a test picture.
        check(run("-f", "lavfi", "-i", "testsrc=size=160x120:rate=15:duration=8",
                "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000:duration=8",
                "-af", "volume='0.02+0.015*sin(t)':eval=frame", "-c:v", "mpeg4", "-c:a", "aac", "-shortest",
                take.getAbsolutePath()) == 0, "a quiet take with a picture is made");

        LoudnessAnalyzer.Result before = LoudnessAnalyzer.measure(take);
        check(before != null && before.integratedLUFS < -25, "measured quiet: " + before);

        File out = new File(dir, "take.mp4.loudnorm.tmp");
        check(LoudnessAnalyzer.normalize(take, out, -16.0, false),
                "normalised to -16 LUFS (written to a .loudnorm.tmp name, as export does)");
        LoudnessAnalyzer.Result after = LoudnessAnalyzer.measure(out);
        check(after != null && Math.abs(after.integratedLUFS + 16.0) <= 1.0, "measured after: " + after + " (within 1 LU of -16)");
        check(hasVideo(out), "the picture is still in the file");

        File clean = new File(dir, "clean.loudnorm.tmp");
        java.util.List<Object> told = new java.util.ArrayList<>();
        File told2 = new File(dir, "told.loudnorm.tmp");
        check(LoudnessAnalyzer.normalize(take, told2, -16.0, false, told::add) && told.size() == 2 && told2.length() == out.length(),
                "whoever asks is told of both runs, so Stop can call them off, and the sound is the same");
        check(LoudnessAnalyzer.normalize(take, clean, -14.0, true), "the Clean chain ahead of loudnorm runs");
        LoudnessAnalyzer.Result afterClean = LoudnessAnalyzer.measure(clean);
        check(afterClean != null && Math.abs(afterClean.integratedLUFS + 14.0) <= 1.5, "Clean + -14 LUFS measured: " + afterClean);

        File silent = new File(dir, "silent.mp4");
        run("-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo", "-t", "4", "-c:a", "aac", silent.getAbsolutePath());
        check(LoudnessAnalyzer.measure(silent) == null, "silence measures as null (ebur128 reports its -70 floor), so export skips the pass");
        check(!LoudnessAnalyzer.normalize(silent, new File(dir, "silent.loudnorm.tmp"), -16.0, false),
                "silence is not 'normalised'");

        System.out.println("LoudnessRealFfmpegTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
