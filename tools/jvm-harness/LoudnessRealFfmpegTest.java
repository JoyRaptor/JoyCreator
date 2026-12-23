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

    public static void main(String[] x) throws Exception {
        File dir = Files.createTempDirectory("loudness-real").toFile();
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
