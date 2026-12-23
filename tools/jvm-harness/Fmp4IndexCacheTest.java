package com.fadcam.playback;

import com.fadcam.FLog;

import java.io.File;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** The kept index: a second open never reads the fragments, a changed file is never answered from an old index. */
public class Fmp4IndexCacheTest {
    static int failed = 0;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    static int scans() {
        int n = 0;
        synchronized (FLog.lines) { for (String s : FLog.lines) if (s.startsWith("Index scanned")) n++; }
        return n;
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 0) { real(new File(a[0])); return; }
        File root = Files.createTempDirectory("fmp4index").toFile();
        File kept = new File(root, "kept");
        File rec = new File(root, "rec.mp4");
        java.lang.reflect.Method make = Class.forName("Fmp4OpenTest").getDeclaredMethod("recording", int.class, int.class);
        make.setAccessible(true);
        byte[] bytes = (byte[]) make.invoke(null, 1574, 4);
        Files.write(rec.toPath(), bytes);

        FragmentedMp4IndexCache first = new FragmentedMp4IndexCache(kept);
        List<FragmentedMp4IndexBuilder.FragmentIndex> got = new ArrayList<>();
        List<Thread> players = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Thread t = new Thread(() -> {
                try {
                    FragmentedMp4IndexBuilder.FragmentIndex x = first.of(rec);
                    synchronized (got) { got.add(x); }
                } catch (InterruptedIOException e) { throw new RuntimeException(e); }
            });
            players.add(t);
            t.start();
        }
        for (Thread t : players) t.join();
        check("three players at once share one scan, got " + scans(),
                scans() == 1 && got.size() == 3 && got.get(0) == got.get(1) && got.get(1) == got.get(2));
        FragmentedMp4IndexBuilder.FragmentIndex index = got.get(0);
        check("Joy Creator's own recordings were always measured right", OldFilmLength.from(index) == null);
        check("1,574 fragments, 3148 s", index.fragments.size() == 1574 && index.durationUs == 3_148_000_000L);

        // The app was closed and the fragments are unreadable now: only the kept index can answer
        long modified = rec.lastModified();
        Files.write(rec.toPath(), new byte[bytes.length]);
        rec.setLastModified(modified);
        FragmentedMp4IndexBuilder.FragmentIndex again = new FragmentedMp4IndexCache(kept).of(rec);
        boolean same = again != null && again.durationUs == index.durationUs && again.timescale == index.timescale
                && again.fragments.size() == index.fragments.size();
        for (int i = 0; same && i < index.fragments.size(); i++) {
            FragmentedMp4IndexBuilder.FragmentEntry x = index.fragments.get(i), y = again.fragments.get(i);
            same = x.position == y.position && x.size == y.size && x.timeUs == y.timeUs && x.durationUs == y.durationUs;
        }
        check("the next run opens from the kept index, every entry the same", same && scans() == 1);

        Files.write(rec.toPath(), bytes);
        rec.setLastModified(modified + 60_000);
        check("a file with another time is scanned again", new FragmentedMp4IndexCache(kept).of(rec).fragments.size() == 1574
                && scans() == 2);

        for (File f : kept.listFiles()) {
            byte[] b = Files.readAllBytes(f.toPath());
            Files.write(f.toPath(), java.util.Arrays.copyOf(b, b.length / 2));
        }
        check("a damaged kept index is scanned again", new FragmentedMp4IndexCache(kept).of(rec).fragments.size() == 1574
                && scans() == 3);
        check("no half-written index left", kept.listFiles((d, n) -> n.endsWith(".tmp")).length == 0);

        Boolean[] stopped = new Boolean[1];
        Thread gone = new Thread(() -> {
            Thread.currentThread().interrupt();
            try { new FragmentedMp4IndexCache(new File(root, "other")).of(rec); stopped[0] = false; }
            catch (InterruptedIOException e) { stopped[0] = true; }
        });
        gone.start();
        gone.join();
        check("a player that is closed stops waiting", Boolean.TRUE.equals(stopped[0]));
        check("a missing file has no index", first.of(new File(root, "nope.mp4")) == null);

        // Files from ffmpeg, OBS: the frames' length is named once, 1.9 s a fragment (Note 9, 12-23: 34 s were cut off)
        Files.write(rec.toPath(), named(100, 8, 0, false));
        check("a length named by the fragment", length(rec) == 190_000_000L);
        Files.write(rec.toPath(), named(100, 0, 3000, false));
        check("a length named by the track", length(rec) == 190_000_000L);
        check("a film the old index thought longer was never cut (200 s, really 190)",
                OldFilmLength.from(new FragmentedMp4IndexBuilder().buildIndex(rec)) == null);
        Files.write(rec.toPath(), named(100, 0, 6000, false));   // 3.8 s a fragment, guessed at 2 s: 380 s cut to 200
        FragmentedMp4IndexBuilder.FragmentIndex was = new FragmentedMp4IndexCache(new File(root, "third")).of(rec);
        FragmentedMp4IndexBuilder.FragmentIndex is = new FragmentedMp4IndexCache(new File(root, "third")).of(rec);
        OldFilmLength cut = OldFilmLength.from(was), keptCut = OldFilmLength.from(is);
        check("a cut film is known by its old length, from the kept index too", was != is && cut != null && keptCut != null
                && cut.oldMs == 200_000 && keptCut.oldMs == 200_000 && keptCut.trueMs == 380_000);
        check("only that exact length counts as cut", cut.cut(200_000) && !cut.cut(199_000) && !cut.cut(380_000));
        Files.write(rec.toPath(), named(100, 8, 0, true));
        FragmentedMp4IndexBuilder.FragmentIndex timed = new FragmentedMp4IndexBuilder().buildIndex(rec);
        check("a fragment's own start time wins over the sum: " + timed.fragments.get(99).timeUs,
                timed.fragments.get(99).timeUs == 198_000_000L && timed.fragments.get(98).durationUs == 2_000_000L
                        && timed.durationUs == 199_900_000L);

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    static long length(File f) { return new FragmentedMp4IndexBuilder().buildIndex(f).durationUs; }

    /** 57 frames of 3000 / 90000 s a fragment, in two runs, no length beside the frames; {@code timed}: starts 2 s apart. */
    static byte[] named(int count, int tfhdFlags, int trexFrame, boolean timed) throws Exception {
        byte[] head = (byte[]) call("recording", new Class<?>[]{int.class, int.class}, 0, 1);
        if (trexFrame > 0) {   // moov is the last box: put mvex inside it
            byte[] mvex = box("mvex", box("trex", ints(0, 1, 1, trexFrame, 0, 0)));
            int moov = 16, size = head.length - moov + mvex.length;
            byte[] more = java.util.Arrays.copyOf(head, head.length + mvex.length);
            System.arraycopy(mvex, 0, more, head.length, mvex.length);
            java.nio.ByteBuffer.wrap(more).putInt(moov, size);
            head = more;
        }
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        all.write(head);
        for (int i = 0; i < count; i++) {
            byte[] tfhd = tfhdFlags == 0 ? box("tfhd", ints(0, 1)) : box("tfhd", ints(tfhdFlags, 1, 3000));
            byte[] tfdt = timed ? box("tfdt", ints(1 << 24, 0, i * 180000)) : new byte[0];
            all.write(box("moof", box("mfhd", ints(0, 1)), box("traf", tfhd, tfdt, box("trun", ints(0, 40)), box("trun", ints(0, 17)))));
            all.write(box("mdat", new byte[64]));
        }
        return all.toByteArray();
    }

    static byte[] box(String type, byte[]... parts) throws Exception {
        return (byte[]) call("box", new Class<?>[]{String.class, byte[][].class}, type, parts);
    }

    static byte[] ints(int... v) throws Exception { return (byte[]) call("ints", new Class<?>[]{int[].class}, (Object) v); }

    static Object call(String name, Class<?>[] types, Object... args) throws Exception {
        java.lang.reflect.Method m = Class.forName("Fmp4OpenTest").getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(null, args);
    }

    /** By hand, on a real recording: prints the index so two versions of the scanner can be compared. */
    static void real(File f) throws Exception {
        long t = System.nanoTime();
        FragmentedMp4IndexBuilder.FragmentIndex x = new FragmentedMp4IndexBuilder().buildIndex(f);
        System.err.println((System.nanoTime() - t) / 1000000 + " ms");
        System.out.println(x.fragments.size() + " " + x.durationUs + " " + x.timescale);
        for (FragmentedMp4IndexBuilder.FragmentEntry e : x.fragments) {
            System.out.println(e.position + " " + e.size + " " + e.timeUs + " " + e.durationUs);
        }
    }
}
