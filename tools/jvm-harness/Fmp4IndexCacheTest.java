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

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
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
