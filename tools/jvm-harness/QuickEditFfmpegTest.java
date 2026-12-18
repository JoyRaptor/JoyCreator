import com.fadcam.ui.player.edit.EditRecipe;
import com.fadcam.ui.player.edit.KeepCut;
import com.fadcam.ui.player.edit.MediaFacts;
import com.fadcam.ui.player.edit.QuickEdits;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PTK-1: every player-toolkit recipe run through a real FFmpeg (the PC's; the phone's own encoder and OpenH264 are
 * not on the PC, so this also proves the fallback to MPEG-4 works), and each copy measured: its length, picture
 * size, sound, and that picture and sound still end together after a cut.
 */
public final class QuickEditFfmpegTest {
    private static int passed, failed;
    private static File dir;

    public static void main(String[] args) throws Exception {
        dir = Files.createTempDirectory("ptk-ffmpeg").toFile();
        try {
            File src = new File(dir, "source.mp4");
            // 12 s, 1280x720, a tone with two silent stretches (3-6 s and 9-12 s)
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=12",
                    "-f", "lavfi", "-i", "sine=f=440:d=12,volume='if(between(t,3,6)+between(t,9,12),0,1)':eval=frame",
                    "-c:v", "libx264", "-b:v", "8M", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", src.getPath());
            File snd = new File(dir, "voice.m4a");
            sh("ffmpeg", "-v", "error", "-y", "-i", src.getPath(), "-vn", "-c:a", "copy", snd.getPath());
            MediaFacts v = probe(src), s = probe(snd);
            check(v.hasVideo && v.hasAudio && v.width == 1280 && Math.abs(v.seconds() - 12) < 0.1, "test clip: " + v);

            len(run("cut_before", v, src, map("at", 4.0), 0), 8.0, "delete before 4 s leaves 8 s");
            len(run("cut_after", v, src, map("at", 5.0), 0), 5.0, "delete after 5 s leaves 5 s");
            synced(len(run("cut_bit", v, src, map2("from", 2.0, "to", 5.0), 0), 9.0, "cutting 2-5 s out leaves 9 s"), "cut out a bit");
            File keep = out("silences", "mp4");
            runPlan(EditRecipe.keep(v, src.getPath(), keep.getPath(),
                    Arrays.asList(new double[]{0, 3.1}, new double[]{5.9, 9.1})), "silences");
            synced(len(keep, 6.4, "the two silences closed up (6.4 s kept)"), "silences");
            size(run("turn_right", v, src, new HashMap<>(), 0), 720, 1280, "a quarter turn makes it upright");
            size(run("turn_over", v, src, new HashMap<>(), 0), 1280, 720, "upside down keeps its size");
            size(run("straighten", v, src, map("angle", 5.0), 0), 1280, 720, "straightened keeps its size, corners trimmed");
            size(run("crop_tall", v, src, new HashMap<>(), 0), 404, 720, "9:16 crop");
            size(run("crop_square", v, src, new HashMap<>(), 0), 720, 720, "1:1 crop");
            for (String look : new String[]{"look_bw", "look_warm", "look_cool", "look_film", "look_punchy", "look_faded"})
                len(run(look, v, src, map("amount", 80.0), 0), 12.0, look + " makes a whole copy");
            File small = run("shrink", v, src, map("mb", 5.0), 0);
            check(small.length() > 0 && small.length() <= 5_000_000, "shrink to 5 MB: " + small.length() + " bytes (was " + src.length() + ")");
            File gif = run("gif", v, src, map2("from", 1.0, "to", 4.0), 0);
            check(gif.getName().endsWith(".gif") && gif.length() > 1000, "a GIF of 1-4 s: " + gif.length() + " bytes");
            len(gif, 3.0, "the GIF is 3 s");
            MediaFacts loop = probe(len(run("loop", v, src, map2("from", 1.0, "to", 3.0), 0), 4.0, "a 2 s loop plays 4 s (there and back)"));
            check(!loop.hasAudio, "a loop has no sound");
            synced(len(run("speed_fast", v, src, new HashMap<>(), 0), 6.0, "2x makes 6 s"), "2x");
            synced(len(run("slow_mo", v, src, new HashMap<>(), 0), 24.0, "slow motion makes 24 s"), "slow motion");
            MediaFacts lapse = probe(len(run("timelapse", v, src, map("times", 4.0), 0), 3.0, "a 4x time-lapse makes 3 s"));
            check(!lapse.hasAudio, "a time-lapse has no sound");
            synced(len(run("speed", v, src, map("times", 1.5), 0), 8.0, "1.5x makes 8 s"), "1.5x");
            File sc = run("cut_bit", s, snd, map2("from", 2.0, "to", 5.0), 0);
            check(sc.getName().endsWith(".m4a") && !probe(sc).hasVideo, "a cut sound stays a sound");
            len(sc, 9.0, "the sound cut leaves 9 s");
            len(run("cut_after", s, snd, map("at", 4.0), 0), 4.0, "delete after here on a sound");
            File mixed = out("clean", "mp4");
            runPlan(EditRecipe.withSound(v, src.getPath(), snd.getPath(), mixed.getPath()), "clean voice mux");
            MediaFacts m = probe(mixed);
            check(m.hasVideo && m.hasAudio && m.width == 1280, "clean voice: the picture with the new sound");
            check(src.exists() && Math.abs(probe(src).seconds() - 12) < 0.1, "the source is untouched");
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
        System.out.println("QuickEditFfmpegTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static File run(String tool, MediaFacts f, File src, Map<String, Double> values, double playhead) throws Exception {
        String ext = EditRecipe.extFor(QuickEdits.byId(tool), f);
        File o = out(tool, ext);
        runPlan(EditRecipe.plan(QuickEdits.byId(tool), values, playhead, f, src.getPath(), o.getPath()), tool);
        return o;
    }

    static File out(String tool, String ext) { return new File(dir, tool + "-" + System.nanoTime() + "." + ext); }

    /** The runner's rule: each try in turn, the first that works wins. */
    static void runPlan(EditRecipe.Plan p, String what) throws Exception {
        List<String> errors = new ArrayList<>();
        for (List<String> a : p.tries) {
            List<String> cmd = new ArrayList<>();
            cmd.add("ffmpeg");
            cmd.add("-v");
            cmd.add("error");
            cmd.addAll(a);
            String res = sh(cmd.toArray(new String[0]));
            if (res == null) return;
            errors.add(res.length() > 200 ? res.substring(res.length() - 200) : res);
        }
        check(false, what + ": no try worked " + errors);
    }

    static File len(File f, double want, String what) throws Exception {
        double got = f.exists() && f.length() > 0 ? probe(f).seconds() : -1;
        check(Math.abs(got - want) < 0.25, what + " (got " + got + " s)");
        return f;
    }

    static void size(File f, int w, int h, String what) throws Exception {
        MediaFacts m = probe(f);
        check(m.width == w && m.height == h, what + " (got " + m.width + "x" + m.height + ")");
    }

    /** Picture and sound still end together. */
    static void synced(File f, String what) throws Exception {
        String v = sh2("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=duration", "-of", "csv=p=0", f.getPath());
        String a = sh2("ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=duration", "-of", "csv=p=0", f.getPath());
        try {
            double dv = Double.parseDouble(v.trim()), da = Double.parseDouble(a.trim());
            check(Math.abs(dv - da) < 0.15, what + ": picture " + dv + " s and sound " + da + " s end together");
        } catch (NumberFormatException e) {
            check(false, what + ": no durations (" + v + " / " + a + ")");
        }
    }

    static MediaFacts probe(File f) throws Exception {
        String out = sh2("ffprobe", "-v", "error", "-show_entries", "format=duration,size:stream=codec_type,width,height,codec_name",
                "-of", "default=nw=1", f.getPath());
        double dur = 0; int w = 0, h = 0; boolean vid = false, aud = false; String ac = ""; long size = 0; String type = "";
        for (String l : out.split("\\R")) {
            String[] kv = l.split("=", 2);
            if (kv.length < 2) continue;
            switch (kv[0]) {
                case "codec_type": type = kv[1]; if ("video".equals(type)) vid = true; if ("audio".equals(type)) aud = true; break;
                case "codec_name": if ("audio".equals(type)) ac = kv[1]; break;
                case "width": try { w = Integer.parseInt(kv[1]); } catch (NumberFormatException ignored) { } break;
                case "height": try { h = Integer.parseInt(kv[1]); } catch (NumberFormatException ignored) { } break;
                case "duration": try { dur = Double.parseDouble(kv[1]); } catch (NumberFormatException ignored) { } break;
                case "size": try { size = Long.parseLong(kv[1]); } catch (NumberFormatException ignored) { } break;
                default: break;
            }
        }
        String name = f.getName();
        return new MediaFacts(Math.round(dur * 1000), w, h, 30, vid, aud, 0, ac, size, name.substring(name.lastIndexOf('.') + 1));
    }

    /** Runs it; null when it worked, else its output. */
    static String sh(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = read(p);
        return p.waitFor() == 0 ? null : out;
    }

    static String sh2(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = read(p);
        p.waitFor();
        return out;
    }

    static String read(Process p) throws Exception {
        StringBuilder b = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) b.append(l).append('\n');
        }
        return b.toString();
    }

    static Map<String, Double> map(String k, double v) { Map<String, Double> m = new HashMap<>(); m.put(k, v); return m; }

    static Map<String, Double> map2(String k, double v, String k2, double v2) { Map<String, Double> m = map(k, v); m.put(k2, v2); return m; }

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL " + what); }
    }
}
