import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * W1-P021: cleaned-up audio keeps every cut and transcript word where it was.
 *
 * <p>A clip that switches to a bake keeps its in/out points, struck-word cuts and transcript
 * word times in SOURCE milliseconds, and the bake is meant to be a drop-in on the source's clock
 * (BakedAudioCache "Timing"). Undo and Revert only swap the clip's source uri back and forth, so
 * they are exact as long as the bake itself is. This test checks the bake.</p>
 *
 * <p>Part 1 (always): the production denoise / fix filter chains compensate afftdn's output
 * delay. Part 2 (when ffmpeg is on PATH): the exact production bake command, run on a
 * tone-burst recording at 48 kHz and 44.1 kHz, puts every burst within 2 ms of its source time,
 * for an untrimmed clip, a trimmed clip and one trimmed past the coarse-seek margin.
 * Before the fix: denoise and fix bakes measured 25.1 ms late on desktop FFmpeg 7.0.2.</p>
 */
public class CleanAudioAlignTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if (ok) pass++; else fail++;
    }

    static Class<?> cache;
    static Method chainOf, bakeCommand;
    static Constructor<?> request;

    public static void main(String[] args) throws Exception {
        cache = Class.forName("com.fadcam.ui.faditor.audio.BakedAudioCache");
        chainOf = cache.getDeclaredMethod("singlePassChain", String.class);
        chainOf.setAccessible(true);
        Class<?> req = Class.forName("com.fadcam.ui.faditor.audio.BakedAudioCache$Request");
        request = req.getConstructor(Class.forName("android.net.Uri"), long.class, long.class, String.class);
        bakeCommand = cache.getDeclaredMethod("bakeCommand", String.class, req, String.class, File.class);
        bakeCommand.setAccessible(true);

        structural("afftdn");
        structural("fix");

        File dir = new File(args.length > 0 ? args[0] : System.getProperty("java.io.tmpdir"));
        if (!hasFfmpeg()) {
            System.out.println("NOT RUN: the alignment with a real ffmpeg: no ffmpeg on this machine");
        } else {
            for (int rate : new int[]{48000, 44100}) measured(dir, rate);
            shortTrack(dir);
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** afftdn must run at a fixed rate, with its delay padded at the end and trimmed at the start. */
    static void structural(String chain) throws Exception {
        String c = (String) chainOf.invoke(null, chain);
        int at = c.indexOf("afftdn=");
        check(at >= 0, chain + ": chain still denoises with afftdn");
        Matcher pad = Pattern.compile("aresample=48000,apad=pad_len=(\\d+),afftdn=").matcher(c);
        Matcher trim = Pattern.compile("afftdn=[^,]*,atrim=start_sample=(\\d+),asetpts=PTS-STARTPTS").matcher(c);
        boolean padded = pad.find(), trimmed = trim.find();
        check(padded, chain + ": afftdn runs at 48 kHz with its delay padded on the end");
        check(trimmed, chain + ": afftdn's delay is trimmed off the start");
        if (padded && trimmed) {
            check(pad.group(1).equals(trim.group(1)) && Integer.parseInt(trim.group(1)) == 1200,
                    chain + ": pad == trim == 1200 samples (afftdn's 25 ms at 48 kHz), length unchanged");
        }
    }

    static final long[] ONSETS = {3000, 9000, 12500};

    static void measured(File dir, int rate) throws Exception {
        File src = new File(dir, "cleanalign-src-" + rate + ".wav");
        writeSource(src, rate, 16);
        long[][] spans = {{0, 14000}, {2000, 14000}, {8000, 14000}};
        for (String chain : new String[]{"afftdn", "fix"}) {
            for (long[] span : spans) {
                File out = new File(dir, "cleanalign-out.m4a");
                out.delete();
                Object r = request.newInstance(null, span[0], span[1], chain);
                String cmd = (String) bakeCommand.invoke(null, src.getAbsolutePath(), r,
                        chainOf.invoke(null, chain), out);
                int rc = ffmpeg(cmd);
                String label = chain + " @" + rate + " Hz, clip " + span[0] + "-" + span[1] + " ms";
                if (rc != 0 || !out.isFile()) { check(false, label + ": bake ran (rc " + rc + ")"); continue; }
                short[] pcm = decode(out);
                double worst = 0;
                for (long o : ONSETS) {
                    if (o < span[0] || o >= span[1] - 400) continue;
                    worst = Math.max(worst, Math.abs(onsetMs(pcm, o) - o));
                }
                double lengthMs = pcm.length * 1000.0 / 48000;
                check(worst <= 2.0, String.format(Locale.US,
                        "%s: every burst within 2 ms of its source time (worst %.2f ms)", label, worst));
                check(Math.abs(lengthMs - span[1]) <= 40, String.format(Locale.US,
                        "%s: file still ends at the out-point (%.1f ms)", label, lengthMs));
            }
        }
    }

    /**
     * A source whose sound stops before the clip's out-point (a screen recording's audio track often ends ~20 s before
     * its picture; owner's Note 20, 12-21: a 3220.4 s clip with 3201 s of sound). The bake must still run to the
     * out-point, the missing stretch as silence: the cache throws away any file shorter than endMs - 500 ms, so a short
     * bake failed "no valid file" after ten minutes of noise removal. Fails on the old spanTrim (file ends at 16 s).
     */
    static void shortTrack(File dir) throws Exception {
        File src = new File(dir, "cleanalign-short-48000.wav");
        writeSource(src, 48000, 16);
        long[][] spans = {{0, 20000}, {8000, 20000}};
        for (String chain : new String[]{"afftdn", "fix"}) {
            for (long[] span : spans) {
                File out = new File(dir, "cleanalign-short-out.m4a");
                out.delete();
                Object r = request.newInstance(null, span[0], span[1], chain);
                String cmd = (String) bakeCommand.invoke(null, src.getAbsolutePath(), r, chainOf.invoke(null, chain), out);
                int rc = ffmpeg(cmd);
                String label = chain + ", 16 s of sound, clip " + span[0] + "-" + span[1] + " ms";
                if (rc != 0 || !out.isFile()) { check(false, label + ": bake ran (rc " + rc + ")"); continue; }
                short[] pcm = decode(out);
                double lengthMs = pcm.length * 1000.0 / 48000;
                check(Math.abs(lengthMs - span[1]) <= 40, String.format(Locale.US,
                        "%s: file runs to the out-point, the missing sound as silence (%.1f ms)", label, lengthMs));
                double worst = 0;
                for (long o : ONSETS) {
                    if (o < span[0]) continue;
                    worst = Math.max(worst, Math.abs(onsetMs(pcm, o) - o));
                }
                check(worst <= 2.0, String.format(Locale.US, "%s: the sound that is there stays in place (worst %.2f ms)", label, worst));
            }
        }
    }

    /** Noise floor plus 400 ms 1 kHz bursts starting exactly at ONSETS. */
    static void writeSource(File f, int rate, int seconds) throws IOException {
        Random rnd = new Random(7);
        int n = rate * seconds;
        ByteArrayOutputStream data = new ByteArrayOutputStream(n * 2);
        for (int i = 0; i < n; i++) {
            double tMs = i * 1000.0 / rate, v = rnd.nextGaussian() * 300;
            for (long o : ONSETS) {
                if (tMs >= o && tMs < o + 400) v += 12000 * Math.sin(2 * Math.PI * 1000 * (i - o * rate / 1000.0) / rate);
            }
            int s = (int) Math.max(-32768, Math.min(32767, v));
            data.write(s & 255); data.write((s >> 8) & 255);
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

    /** First sample past half the local peak, in ms, searched 150 ms either side of {@code expect}. */
    static double onsetMs(short[] s, long expect) {
        int lo = (int) Math.max(0, (expect - 150) * 48), hi = (int) Math.min(s.length, (expect + 150) * 48);
        int peak = 0;
        for (int i = lo; i < hi; i++) peak = Math.max(peak, Math.abs(s[i]));
        for (int i = lo; i < hi; i++) if (Math.abs(s[i]) > peak / 2) return i / 48.0;
        return -1e9;
    }

    static boolean hasFfmpeg() {
        try {
            Process p = new ProcessBuilder("ffmpeg", "-nostdin", "-version").redirectErrorStream(true).start();
            p.getOutputStream().close();
            p.getInputStream().readAllBytes();
            return p.waitFor() == 0;
        } catch (Exception e) { return false; }
    }

    /** Runs a production command string the way FFmpegKit splits it (quoted args kept whole). */
    static int ffmpeg(String cmd) throws Exception {
        List<String> a = new ArrayList<>(Arrays.asList("ffmpeg", "-nostdin", "-v", "error"));
        Matcher t = Pattern.compile("\"([^\"]*)\"|(\\S+)").matcher(cmd);
        while (t.find()) a.add(t.group(1) == null ? t.group(2) : t.group(1));
        Process p = new ProcessBuilder(a).redirectErrorStream(true).start();
        p.getOutputStream().close();
        String log = new String(p.getInputStream().readAllBytes());
        int rc = p.waitFor();
        if (rc != 0) System.out.println("      ffmpeg: " + log.trim());
        return rc;
    }

    /** Decodes as the player would (edit list honoured) to 48 kHz mono 16-bit. */
    static short[] decode(File f) throws Exception {
        // -nostdin and a closed stdin: a piped stdin once left this decode idle for an hour.
        Process p = new ProcessBuilder("ffmpeg", "-nostdin", "-v", "error", "-i", f.getAbsolutePath(),
                "-ac", "1", "-ar", "48000", "-f", "s16le", "-")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        p.getOutputStream().close();
        byte[] raw = p.getInputStream().readAllBytes();
        p.waitFor();
        short[] s = new short[raw.length / 2];
        for (int i = 0; i < s.length; i++) s[i] = (short) ((raw[2 * i] & 255) | (raw[2 * i + 1] << 8));
        return s;
    }
}
