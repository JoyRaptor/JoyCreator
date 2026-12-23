package com.fadcam.ui.faditor.export;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** AUD-late: the parts of a long film are joined at the places the timeline gives them, not a frame later each time. */
public final class JoinListTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static String run(String... a) throws Exception {
        Process p = new ProcessBuilder(a).redirectErrorStream(true).start();
        String s = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (p.waitFor() != 0) throw new IllegalStateException(String.join(" ", a) + "\n" + s);
        return s;
    }

    /** When the first frame of each part is shown, in ms, after a join. */
    static double[] joined(File dir, List<String> files, List<Long> starts, int[] frames) throws Exception {
        File list = new File(dir, "list.txt"), out = new File(dir, "out.mp4");
        Files.write(list.toPath(), JoinList.of(files, starts).getBytes(StandardCharsets.UTF_8));
        run("ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "concat", "-safe", "0", "-i", list.getPath(), "-map", "0:v:0", "-c", "copy", "-f", "mp4", out.getPath());
        String[] t = run("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "packet=pts_time", "-of", "csv=p=0", out.getPath()).trim().split("\\s+");
        double[] at = new double[frames.length];
        for (int i = 0, n = 0; i < frames.length; n += frames[i++]) at[i] = Double.parseDouble(t[n].replace(",", "")) * 1000;
        return at;
    }

    public static void main(String[] args) throws Exception {
        String s = JoinList.of(List.of("/a/one.mp4", "/a/it's.mp4", "/a/three.mp4"), List.of(5_000L, 9_123L, 12_000L));
        check(s.equals("ffconcat version 1.0\nfile '/a/one.mp4'\nduration 4.123\nfile '/a/it'\\''s.mp4'\nduration 2.877\nfile '/a/three.mp4'\n"), "each part but the last says how long its place is");
        check(!JoinList.of(List.of("a", "b"), null).contains("duration"), "with no places known it is the list it always was");
        boolean ffmpeg;
        try { run("ffmpeg", "-version"); ffmpeg = true; } catch (java.io.IOException e) { ffmpeg = false; }
        if (!ffmpeg) System.out.println("NOT CHECKED here: a real join, 2 checks (no ffmpeg on this machine)");
        else {
            File dir = Files.createTempDirectory("joinlist").toFile();
            List<String> files = new ArrayList<>();
            List<Long> starts = new ArrayList<>();
            int[] frames = new int[6];
            long at = 0;
            for (int i = 0; i < frames.length; i++) {   // parts that end part-way through a frame, 10 frames a second
                frames[i] = 13 + i;
                File f = new File(dir, "p" + i + ".mp4");
                run("ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc2=size=64x64:rate=10", "-frames:v", "" + frames[i], "-c:v", "libx264", "-bf", "0", "-pix_fmt", "yuv420p", f.getPath());
                files.add(f.getPath().replace('\\', '/'));
                starts.add(at);
                at += (frames[i] - 1) * 100 + 23;
            }
            double worst = 0, old = 0;
            double[] now = joined(dir, files, starts, frames), before = joined(dir, files, null, frames);
            for (int i = 0; i < frames.length; i++) { worst = Math.max(worst, Math.abs(now[i] - starts.get(i))); old = Math.max(old, before[i] - starts.get(i)); }
            check(worst < 1, String.format(java.util.Locale.US, "six parts joined for real: each starts in its place (worst %.2f ms)", worst));
            check(old > 300, String.format(java.util.Locale.US, "control: the old list puts the last one %.0f ms late", old));
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
        System.out.println("JoinListTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
