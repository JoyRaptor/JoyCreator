package com.fadcam.ui.faditor.motion.flow;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Motion blur on footage, on slow storage: when may the preview use a result that is already worked out?
 *
 * <p>The preview draws a frame sharp until {@link IndexedFlowSession#ready} hands it the movement between that frame and
 * the one before it. The storage here is slow on purpose: every cache file takes two seconds to flush. A fault it found is
 * a {@code known} check: it passes while the fault is there and says so, and fails once the fault is mended.
 * Run: {@code bash tools/jvm-harness/run-flow-ready.sh}.
 */
public final class FlowReadyTest {
    private static final long FLUSH_MS = 2000;
    /** The files are really written too; on a busy disk one real flush took 9 s. */
    private static final long WAIT_S = 60;
    private static final int SIZE = 8;
    private static final long NOT_SEEN = Long.MAX_VALUE;
    private static int bad;

    private static void is(String what, Object want, Object got) {
        boolean ok = want.equals(got);
        if (!ok) bad++;
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
    }

    /** Passes while a fault that is written up is still there; whoever mends it turns the check back to is(). */
    private static void known(String what, Object right, Object got) {
        boolean mended = right.equals(got);
        if (mended) bad++;
        System.out.println(mended ? "FAIL " + what + ": mended: turn this check round (known -> is)"
                : "KNOWN FAULT, still there: " + what + ": wanted " + right + ", got " + got);
    }

    /** Stands in for the storage: a file is safe only {@code flushMs} after its bytes were handed over. */
    private static final class Storage implements FlowCache.CommitHook {
        final long flushMs;
        final List<Long> flushed = Collections.synchronizedList(new ArrayList<>());

        Storage(long flushMs) { this.flushMs = flushMs; }

        @Override public void beforeMove(java.io.File temporary, java.io.File target) throws IOException {
            try {
                Thread.sleep(flushMs);
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
                throw new IOException(stop);
            }
            flushed.add(System.nanoTime());
        }
    }

    /** When the preview could first use each of the two results that the frame at 200 needs. */
    private record Seen(long after, long before, long asked) {}

    private static Seen look(Path folder, Storage storage) throws Exception {
        var times = new VideoPresentationIndex.Builder();
        for (long pts : new long[]{100, 200, 300}) times.add(pts);
        var film = new IndexedFlowQueue.Source("film", 0, 0, 0, SIZE, SIZE, "test", "quarter", SIZE, SIZE, 1000);
        try (var session = new IndexedFlowSession(new FlowCache(folder.toFile(), 1_000_000, storage))) {
            long source = session.setSource(times.finish(), film,
                    (pts, w, h) -> new LumaImage(w, h, new float[w * h]));
            long asked = System.nanoTime();
            session.plan(source, 200, 100, 301, 100, 301);
            long after = NOT_SEEN, before = NOT_SEEN;
            long deadline = asked + TimeUnit.SECONDS.toNanos(WAIT_S);
            while ((after == NOT_SEEN || before == NOT_SEEN) && System.nanoTime() < deadline) {
                if (after == NOT_SEEN && session.ready(source, 200, 300) != null) after = System.nanoTime();
                if (before == NOT_SEEN && session.ready(source, 100, 200) != null) before = System.nanoTime();
                Thread.sleep(5);
            }
            // A mended session may be ready long before its files are; let them finish, the folder is used again.
            while (!stored(folder) && System.nanoTime() < deadline) Thread.sleep(5);
            return new Seen(after, before, asked);
        }
    }

    private static boolean stored(Path folder) throws IOException {
        try (var files = Files.list(folder)) {
            return files.filter(f -> f.toString().endsWith(".flow")).count() == 2;
        }
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("flow-ready");
        try {
            var slow = new Storage(FLUSH_MS);
            Seen first = look(root.resolve("slow"), slow);
            is("slow storage: both results arrive in the end", true,
                    first.after() != NOT_SEEN && first.before() != NOT_SEEN && slow.flushed.size() == 2);
            if (bad == 0) {
                long firstFlushed = slow.flushed.get(0), secondFlushed = slow.flushed.get(1);
                known("a result can be used as soon as it is worked out, before its file is flushed", true,
                        first.after() < firstFlushed && first.before() < secondFlushed);
                known("the frame's second result does not wait for the first one's file", true,
                        first.before() < firstFlushed);
                System.out.printf("     the frame could be drawn with its blur %.1f s after it was asked for, at %.0f s a flush%n",
                        (first.before() - first.asked()) / 1e9, FLUSH_MS / 1000d);
            }

            var again = new Storage(FLUSH_MS);
            Seen second = look(root.resolve("slow"), again);
            is("the same frames a second time come from the cache, nothing is flushed", true,
                    second.after() != NOT_SEEN && second.before() != NOT_SEEN && again.flushed.isEmpty());
        } finally {
            deleteTree(root);
        }
        System.out.println(bad == 0 ? "FlowReadyTest: ok" : "FlowReadyTest: " + bad + " wrong");
        if (bad != 0) System.exit(1);
    }

    /** Windows refuses to delete a file the closing worker still holds; try again for a while. */
    private static void deleteTree(Path root) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_S);
        while (true) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                return;
            } catch (IOException | java.io.UncheckedIOException stillOpen) {
                if (System.nanoTime() > deadline) throw stillOpen;
                Thread.sleep(20);
            }
        }
    }
}
