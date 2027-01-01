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
            holes(dir);
            presses(dir);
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

    static final int FILM_S = 60;

    /**
     * STU-cleanholes: a film whose sound has holes. A recorder on a busy phone left out blocks of 8 pieces (171 ms); the file says so
     * in the pieces' times. A click each second has to stay where it was, whatever is cleaned, with silence where the sound is missing.
     * The older recorder also stamped its pieces eight at a time, hardly apart: that is no hole, and nothing may be put in there.
     */
    static void holes(File dir, String... chains) throws Exception {
        File raw = new File(dir, "holes.s16"), whole = new File(dir, "holes-whole.mp4"), holed = new File(dir, "holes-holed.mp4"),
                batched = new File(dir, "holes-batched.mp4"), both = new File(dir, "holes-both.mp4");
        ByteArrayOutputStream pcm = new ByteArrayOutputStream(FILM_S * 96000);
        for (int i = 0; i < FILM_S * 48000; i++) {
            double t = i / 48000.0, v = 1500 * Math.sin(2 * Math.PI * 300 * t);
            if (t >= 0.5 && t % 1 < 0.03) v += 16000 * Math.sin(2 * Math.PI * 1000 * t);
            pcm.write((int) v & 255);
            pcm.write((int) v >> 8 & 255);
        }
        Files.write(raw.toPath(), pcm.toByteArray());
        boolean made = run("-y", "-f", "s16le", "-ar", "48000", "-ac", "1", "-i", raw.getPath(), "-c:a", "aac", "-b:a", "160k", whole.getPath()) == 0
                // 8 pieces of every 94 (2 s) left out, between two clicks
                && run("-y", "-i", whole.getPath(), "-c", "copy", "-bsf:a", "noise=drop='gte(mod(n\\,94)\\,70)*lt(mod(n\\,94)\\,78)'", holed.getPath()) == 0
                && run("-y", "-i", whole.getPath(), "-c", "copy", "-bsf:a", "setts=ts='floor(N/8)*8192+mod(N\\,8)*128'", batched.getPath()) == 0
                && run("-y", "-i", holed.getPath(), "-c", "copy", "-bsf:a", "setts=ts='floor(PTS/8192)*8192+mod(PTS\\,8192)/8'", both.getPath()) == 0;
        check(made, "the films with holes are made");
        if (!made) return;
        for (long[] span : new long[][]{{0, 60000}, {20000, 50000}}) {
            if (span[0] > 0 && Boolean.getBoolean("holes.whole")) continue;
            for (String chain : chains.length > 0 ? chains : new String[]{"afftdn", "fix", "voice"}) {
                clicks(dir, whole, "whole film", chain, span);
                clicks(dir, holed, "holes of 171 ms", chain, span);
                clicks(dir, batched, "whole, stamped in eights", chain, span);
                clicks(dir, both, "holes, stamped in eights", chain, span);
                if (!chain.equals("voice")) {
                    moved(dir, holed, "holes of 171 ms", chain, span);
                    moved(dir, both, "holes, stamped in eights", chain, span);
                }
            }
        }
    }

    static java.lang.reflect.Field field(String type, String name) throws Exception {
        java.lang.reflect.Field f = Class.forName(type).getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /** Clean is pressed: {the file the clip gets, or null; what the person is told, or null}. */
    static Object[] pressed(Object bakes, File project, Object r) throws Exception {
        Class<?> call = Class.forName("com.fadcam.ui.faditor.audio.BakedAudioCache$BakeCallback");
        java.util.concurrent.CompletableFuture<Object[]> end = new java.util.concurrent.CompletableFuture<>();
        Object back = java.lang.reflect.Proxy.newProxyInstance(call.getClassLoader(), new Class<?>[]{call}, (p, m, a) -> {
            if (m.getName().equals("onComplete")) end.complete(a);
            return null;
        });
        for (Method m : cache.getMethods()) if (m.getName().equals("bakeAsync")) m.invoke(bakes, project, r, null, back);
        Object[] a = end.get(120, java.util.concurrent.TimeUnit.SECONDS);
        return new Object[]{a[0] == null ? null : field("com.fadcam.ui.faditor.audio.BakedAudioCache$Result", "bakedFile").get(a[0]), a[1]};
    }

    /**
     * Clean is pressed on a film with holes: the copy comes out right, under a name of its own. Where one from before lies, it is made
     * from that in one short pass, and the old one stays: a full phone, a pass that fails, one killed in the middle, two at once.
     */
    static void presses(File dir) throws Exception {
        File film = new File(dir, "holes-holed.mp4"), project = new File(dir, "copies");
        project.mkdirs();
        Object uri = Class.forName("android.net.Uri").getConstructor().newInstance();
        field("android.net.Uri", "path").set(null, film.getPath());
        Object bakes = cache.getConstructors()[0].newInstance(Class.forName("android.content.Context").getConstructor().newInstance());
        Object r = request.newInstance(uri, 0L, 60000L, "fix");
        knows(r, film);
        java.lang.reflect.Field holes = field("com.fadcam.ui.faditor.audio.BakedAudioCache$Request", "holes"), index = field("com.fadcam.ui.faditor.export.AacIndex", "give"),
                kit = field("com.arthenica.ffmpegkit.FFmpegKit", "run"), line = field("com.arthenica.ffmpegkit.FFmpegKit", "runLine"), free = field("com.fadcam.ui.faditor.audio.ClosedCopy", "free");
        Object film1 = holes.get(r), room = free.get(null);
        field("android.media.MediaMetadataRetriever", "length").set(null, "60000");
        Method named = cache.getMethod("fileFor", File.class, r.getClass());
        File old = (File) named.invoke(bakes, project, r), bakeDir = old.getParentFile();
        bakeDir.mkdirs();
        int[] runs = {0, 0};
        java.util.function.ToIntFunction<String> clean = c -> {
            runs[0]++;
            try { return ffmpeg(c); } catch (Exception e) { return 1; }
        };
        java.util.function.ToIntFunction<String[]> fill = a -> {
            runs[1]++;
            try { return run(a); } catch (Exception e) { return 1; }
        };
        line.set(null, clean);
        kit.set(null, fill);

        // no holes: as it was, and it is found again
        index.set(null, null);
        File whole = (File) pressed(bakes, project, request.newInstance(uri, 0L, 60000L, "fix"))[0];
        check(old.equals(whole) && runs[0] == 1, "pressed, no holes: cleaned, under the name as always");
        whole = (File) pressed(bakes, project, request.newInstance(uri, 0L, 60000L, "fix"))[0];
        check(old.equals(whole) && runs[0] == 1 && runs[1] == 0, "pressed again, no holes: the same copy, nothing done");
        byte[] was = Files.readAllBytes(old.toPath());      // and for a film with holes this is just what one from before is

        index.set(null, film1);
        free.set(null, (java.util.function.ToLongFunction<File>) f -> 1000);
        Object[] end = pressed(bakes, project, request.newInstance(uri, 0L, 60000L, "fix"));
        check(end[0] == null && ("" + end[1]).contains("short of free space") && java.util.Arrays.equals(was, Files.readAllBytes(old.toPath())), "pressed, an old copy, the phone full: told, the old one stays");
        free.set(null, room);
        for (int rc = 0; rc < 2; rc++) {
            int says = rc;
            kit.set(null, (java.util.function.ToIntFunction<String[]>) a -> {        // half of it written; once it even says it is done
                try { Files.write(new File(a[a.length - 1]).toPath(), new byte[500]); } catch (Exception e) { return 1; }
                return says;
            });
            if (rc == 0) field("android.media.MediaMetadataRetriever", "length").set(null, null);      // Android cannot read such a file
            end = pressed(bakes, project, request.newInstance(uri, 0L, 60000L, "fix"));
            field("android.media.MediaMetadataRetriever", "length").set(null, "60000");
            check(end[0] == null && end[1] != null && bakeDir.list().length == 1 && java.util.Arrays.equals(was, Files.readAllBytes(old.toPath())), "pressed, an old copy, the pass " + (rc == 0 ? "leaves half a file" : "fails") + ": told, only the old one is there");
        }
        kit.set(null, fill);
        Files.write(new File(bakeDir, old.getName() + ".01234567-89ab-cdef-0123-456789abcdef.tmp").toPath(), new byte[5000]);      // what a kill leaves behind
        Object[] got = new Object[2];
        Thread[] both = new Thread[2];
        for (int i = 0; i < 2; i++) {
            int at = i;
            both[i] = new Thread(() -> { try { got[at] = pressed(bakes, project, request.newInstance(uri, 0L, 60000L, "fix"))[0]; } catch (Exception e) { got[at] = e; } });
            both[i].start();
        }
        for (Thread t : both) t.join();
        File filled = got[0] instanceof File ? (File) got[0] : old;
        check(!filled.equals(old) && filled.equals(got[1]) && filled.isFile() && runs[0] == 1 && java.util.Arrays.equals(was, Files.readAllBytes(old.toPath())),
                "pressed for two clips at once, an old copy: a new one under its own name, made from it without cleaning again, the old one stays (" + runs[1] + " pass)");
        places(filled, "made from the old copy");
        putRight(old, filled, film1, free, room, runs);
        int before = runs[1];
        check(filled.equals(pressed(bakes, project, request.newInstance(uri, 0L, 60000L, "fix"))[0]) && runs[0] == 1 && runs[1] == before, "pressed again: the right copy at once");
        check(filled.delete() && old.delete(), "both copies taken away");
        File fresh = (File) pressed(bakes, project, request.newInstance(uri, 0L, 60000L, "fix"))[0];
        check(filled.equals(fresh) && runs[0] == 2 && runs[1] == before && !old.exists(), "pressed, no copy yet: cleaned, under the same name of its own");
        places(fresh, "cleaned anew");
        check(fresh.getName().matches("intime-fix-0-60000-[0-9a-f]{16}\\.m4a"), "the new name still says which stretch it holds (CleanSpan): " + fresh.getName());
        again(bakes, project, fresh);
    }

    /** What "Put it right" does with a copy (EarlyCleanLine): is it early where the clip plays it, and the right one made, once. */
    static void putRight(File old, File filled, Object holes, java.lang.reflect.Field free, Object room, int[] runs) throws Exception {
        Class<?> closed = Class.forName("com.fadcam.ui.faditor.audio.ClosedCopy"), h = Class.forName("com.fadcam.ui.faditor.export.SoundHoles");
        Method right = closed.getMethod("right", File.class), early = closed.getMethod("early", h, String.class, long.class), make = closed.getMethod("make", File.class, h);
        check(filled.equals(right.invoke(null, old)), "put right: under the name a new clean-up would have");
        check("unlevelled-intime-fix-0-9-0123456789abcdef.m4a".equals(((File) right.invoke(null, new File("unlevelled-fix-0-9-0123456789abcdef.m4a"))).getName()), "put right: a copy that could not be levelled still says so");
        check((Boolean) early.invoke(null, holes, old.getPath(), 60000L), "a clip that plays it all runs early");
        check(!(Boolean) early.invoke(null, holes, old.getPath(), 1L), "one that ends before the first hole does not");
        check(!(Boolean) early.invoke(null, holes, "/p/recording.m4a", 60000L), "nor a file that is no clean-up");
        int had = runs[1];
        check("MADE".equals("" + make.invoke(null, old, holes)) && runs[1] == had, "made before: taken, nothing done");
        byte[] was = Files.readAllBytes(old.toPath());
        check(filled.delete(), "taken away");
        int left = old.getParentFile().list().length;
        free.set(null, (java.util.function.ToLongFunction<File>) f -> 1000);
        check("NO_ROOM".equals("" + make.invoke(null, old, holes)) && !filled.exists(), "put right, the phone full: said, nothing made");
        free.set(null, room);
        check("FAILED".equals("" + make.invoke(null, new File(old.getParentFile(), "fix-0-60000-ffffffffffffffff.m4a"), holes)), "put right, the copy is gone: said");
        Class<?> waits = Class.forName("com.fadcam.ui.faditor.audio.ClosedCopy$Waits");
        Method watched = closed.getMethod("make", File.class, h, waits);
        for (int asked = 0; asked < 3; asked++) {      // Cancel before it runs, while it runs, and as it ends
            int[] n = {asked};
            Object who = java.lang.reflect.Proxy.newProxyInstance(waits.getClassLoader(), new Class<?>[]{waits}, (p, m, a) -> m.getName().equals("stopped") ? (Object) (n[0]-- <= 0) : null);
            check("FAILED".equals("" + watched.invoke(null, old, holes, who)) && !filled.exists() && old.getParentFile().list().length == left, "cancelled, " + (asked == 0 ? "before it runs" : asked == 1 ? "while it runs" : "as it ends") + ": nothing is left of it");
        }
        check("MADE".equals("" + make.invoke(null, old, holes)) && java.util.Arrays.equals(was, Files.readAllBytes(old.toPath())), "put right: made, the old one as it was");
        places(filled, "put right");
    }

    /** Fix pressed on a clip that plays such a copy already: made from that copy, which has no holes, and right as it is. */
    static void again(Object bakes, File project, File copy) throws Exception {
        java.lang.reflect.Field index = field("com.fadcam.ui.faditor.export.AacIndex", "give"), path = field("android.net.Uri", "path");
        Object had = index.get(null), was = path.get(null);
        index.set(null, null);
        path.set(null, copy.getPath());
        File twice = (File) pressed(bakes, project, request.newInstance(Class.forName("android.net.Uri").getConstructor().newInstance(), 0L, 60000L, "afftdn"))[0];
        check(twice != null && twice.getName().startsWith("intime-afftdn-"), "cleaned once more from such a copy: the name still says it is right: " + twice);
        places(twice, "cleaned once more");
        index.set(null, had);
        path.set(null, was);
    }

    static void places(File copy, String what) throws Exception {
        List<Integer> at = bursts(decode(copy), new long[]{0, 60000});
        double worst = 0;
        for (int i = 0; i < at.size(); i++) worst = Math.max(worst, Math.abs(at.get(i) / 48.0 - 1000 * (i + 1)));
        check(at.size() == 59 && worst <= 3, String.format(Locale.US, "%s: %d clicks of 59 in their places, at most %.1f ms off", what, at.size(), worst));
    }
    /** A copy from before, its holes closed, mended; and the same cleaned anew. Each click of the one where the other has it. */
    static void moved(File dir, File film, String what, String chain, long[] span) throws Exception {
        File old = new File(dir, chain + "-" + span[0] + "-" + span[1] + "-0123456789abcdef.m4a"), fresh = new File(dir, "holes-fresh.m4a"), to = new File(dir, "holes-moved.m4a");
        Object r = request.newInstance(null, span[0], span[1], chain);
        int rc = ffmpeg((String) bakeCommand.invoke(null, film.getPath(), r, chainOf.invoke(null, chain), old));     // knows of no holes: as it was
        knows(r, film);
        rc |= ffmpeg((String) bakeCommand.invoke(null, film.getPath(), r, chainOf.invoke(null, chain), fresh));
        Class<?> closed = Class.forName("com.fadcam.ui.faditor.audio.ClosedCopy"), h = Class.forName("com.fadcam.ui.faditor.export.SoundHoles");
        Method command = closed.getDeclaredMethod("command", File.class, File.class, h, long.class, long.class);
        command.setAccessible(true);
        java.lang.reflect.Field f = r.getClass().getDeclaredField("holes");
        f.setAccessible(true);
        String[] args = (String[]) command.invoke(null, old, to, f.get(r), span[0], span[1]);
        rc |= run(args);
        String label = "moved, " + what + ", " + chain + ", " + span[0] / 1000 + "-" + span[1] / 1000 + " s";
        if (rc != 0) { check(false, label + ": made (rc " + rc + ")"); return; }
        short[] a = decode(to), b = decode(fresh);
        List<Integer> x = bursts(a, span), y = bursts(b, span);
        // Each against the nearest of the other: a click on the very edge can be in one alone.
        // A late piece of a film stamped in eights was cut up to a bunch (171 ms) off already (STU-bunchcut); that stays, and must not grow.
        boolean bunch = what.contains("eights") && span[0] > 0;
        int n = x.size();
        double[] off = new double[n];
        double low = 1e9, high = -1e9;
        for (int i = 0; i < n; i++) {
            off[i] = 1e9;
            for (int o : y) if (Math.abs(x.get(i) - o) / 48.0 < Math.abs(off[i])) off[i] = (x.get(i) - o) / 48.0;
            if (i == n - 1 && off[i] > 500) { off[i] = off[i - 1]; continue; }      // the one on the edge
            low = Math.min(low, off[i]);
            high = Math.max(high, off[i]);
        }
        check(Math.abs(n - y.size()) <= 1 && n > 20 && (bunch ? low >= -172 && high <= 172 && high - low <= 45 : low >= -3 && high <= 3), String.format(Locale.US,
                "%s: %d clicks of %d, off from a new clean-up by %.1f, %.1f, %.1f ms, from %.1f to %.1f", label, n, y.size(), n == 0 ? 0 : off[0], n == 0 ? 0 : off[n / 2], n == 0 ? 0 : off[n - 1], low, high));
        check(Math.abs(a.length - b.length) <= 2048, label + ": as long as the new one: " + a.length / 48 + " ms, " + b.length / 48);
        if (bunch) return;      // its clicks lie elsewhere, and the next looks between them
        // a tick at a join is a jump from one sample to the next; between the clicks the sound has none
        int jump = 0, own = 0, was = 0;
        for (int i = (int) span[0] * 48 + 4800; i < Math.min(a.length, b.length) - 4800; i++) {
            int ms = i / 48 % 1000;
            if (ms < 60 || ms > 980) continue;
            jump = Math.max(jump, Math.abs(a[i] - a[i - 1]));
            was = Math.max(was, Math.abs(b[i] - b[i - 1]));
        }
        short[] w = decode(old);
        for (int i = (int) span[0] * 48 + 4800; i < (int) span[0] * 48 + 9600; i++) own = Math.max(own, Math.abs(w[i] - w[i - 1]));
        // stamped in eights, where in a bunch the sound was lost is not known: the recorder's own break can stay beside the silence
        check(jump <= (what.contains("eights") ? Math.max(was, own * 2 + 40) * 1.2 : own * 2 + 40), label + ": no tick at the joins: the largest jump " + jump + ", cleaned anew " + was + ", in the sound itself " + own);
    }

    /** Where each click begins. */
    static List<Integer> bursts(short[] s, long[] span) {
        List<Integer> at = new ArrayList<>();
        int top = 0;
        for (int i = s.length / 10; i < s.length; i++) top = Math.max(top, Math.abs(s[i]));
        for (int i = (int) span[0] * 48 + 480; i < s.length; i++) if (Math.abs(s[i]) >= top / 2) { at.add(i); i += 24000; }
        return at;
    }

    static void clicks(File dir, File film, String what, String chain, long[] span) throws Exception {
        boolean voice = chain.equals("voice");
        Object r = request.newInstance(null, span[0], span[1], voice ? "afftdn" : chain);
        knows(r, film);
        File out = new File(dir, voice ? "holes-out.f32" : "holes-out.m4a");
        out.delete();
        int rc;
        if (voice) {   // what the voice clean-ups are given: raw sound from the clip's start
            Method m = Class.forName("com.fadcam.ui.faditor.audio.VoiceCleanBake").getDeclaredMethod("extract", String.class, r.getClass(), File.class, String[].class);
            m.setAccessible(true);
            rc = run((String[]) m.invoke(null, film.getPath(), r, out, new String[]{"-ac", "1"}));
        } else rc = ffmpeg((String) bakeCommand.invoke(null, film.getPath(), r, chainOf.invoke(null, chain), out));
        String label = what + ", " + chain + ", " + span[0] / 1000 + "-" + span[1] / 1000 + " s";
        if (rc != 0 || !out.isFile()) { check(false, label + ": made (rc " + rc + ")"); return; }
        short[] s = voice ? floats(out) : decode(out);
        long from = voice ? span[0] : 0, first = Math.max(1, span[0] / 1000 + 1), last = span[1] / 1000 - 1;
        List<Double> off = new ArrayList<>();
        int top = 0;
        for (int i = s.length / 10; i < s.length; i++) top = Math.max(top, Math.abs(s[i]));
        for (int i = (int) ((first * 1000 - 500 - from) * 48); i < s.length && off.size() <= last - first; i++) {
            if (Math.abs(s[i]) < top / 2) continue;
            off.add(i / 48.0 + from - (first + off.size()) * 1000);
            i += 24000;
        }
        double worst = 0;
        for (double d : off) worst = Math.max(worst, Math.abs(d));
        int n = off.size();
        // stamped in eights, where a click stands is known to one such block
        check(n == last - first + 1 && worst <= (what.contains("eights") ? 150 : 3), String.format(Locale.US,
                "%s: every click in its place: %d of %d; off by %.0f at the start, %.0f in the middle, %.0f at the end", label, n, last - first + 1,
                n == 0 ? 0 : off.get(0), n == 0 ? 0 : off.get(n / 2), n == 0 ? 0 : off.get(n - 1)));
        check(Math.abs(s.length / 48.0 + from - span[1]) <= 40, label + ": it ends at the out-point");
    }

    /** What the app reads from the film's index before a bake: the time of each of its pieces. */
    static long[] times(File film) throws Exception {
        Process p = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "a", "-show_entries", "packet=pts_time", "-of", "csv=p=0", film.getPath()).start();
        List<Long> t = new ArrayList<>();
        for (String l : new String(p.getInputStream().readAllBytes()).split("\\s+")) if (!l.isEmpty()) t.add(Math.round(Double.parseDouble(l.replace(",", "")) * 1e6));
        return t.stream().mapToLong(Long::longValue).toArray();
    }

    static void knows(Object request, File film) throws Exception {
        Class<?> h = Class.forName("com.fadcam.ui.faditor.export.SoundHoles");
        Object holes = h.getMethod("in", long[].class, int.class).invoke(null, times(film), 48000);
        java.lang.reflect.Field f = request.getClass().getDeclaredField("holes");
        f.setAccessible(true);
        if (!(Boolean) h.getMethod("none").invoke(holes)) f.set(request, holes);
    }

    static short[] floats(File f) throws IOException {
        java.nio.FloatBuffer b = java.nio.ByteBuffer.wrap(Files.readAllBytes(f.toPath())).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        short[] s = new short[b.remaining()];
        for (int i = 0; i < s.length; i++) s[i] = (short) Math.max(-32768, Math.min(32767, b.get(i) * 32767));
        return s;
    }

    static int run(String... args) throws Exception {
        List<String> a = new ArrayList<>(Arrays.asList("ffmpeg", "-nostdin", "-v", "error"));
        a.addAll(Arrays.asList(args));
        Process p = new ProcessBuilder(a).redirectErrorStream(true).start();
        p.getOutputStream().close();
        String log = new String(p.getInputStream().readAllBytes());
        int rc = p.waitFor();
        if (rc != 0) System.out.println("      ffmpeg: " + log.trim());
        return rc;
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
