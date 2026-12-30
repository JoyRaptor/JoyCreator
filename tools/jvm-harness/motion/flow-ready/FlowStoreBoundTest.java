package com.fadcam.ui.faditor.motion.flow;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Motion blur on footage: results wait in memory until they are stored. On storage that does not keep up, that line must
 * stay short, and what it lets go is the storing, never a result the preview asked for.
 * Run: {@code bash tools/jvm-harness/run-flow-ready.sh}.
 */
public final class FlowStoreBoundTest {
    private static final long WAIT_S = 60;
    private static int bad;

    private static void is(String what, Object want, Object got) {
        boolean ok = want.equals(got);
        if (!ok) bad++;
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("flow-store-bound");
        try {
            manySmallResults(root.resolve("many"));
            fewLargeResults(root.resolve("large"));
        } finally {
            deleteTree(root);
        }
        System.out.println(bad == 0 ? "FlowStoreBoundTest: ok" : "FlowStoreBoundTest: " + bad + " wrong");
        if (bad != 0) System.exit(1);
    }

    /** Twenty results while the storage is stuck on the first write. */
    private static void manySmallResults(Path folder) throws Exception {
        int asked = 20;
        var storage = new CountDownLatch(1);
        var writes = new AtomicInteger();
        var began = new CountDownLatch(1);
        var cache = new FlowCache(folder.toFile(), 1_000_000, (temporary, target) -> {
            writes.incrementAndGet();
            began.countDown();
            try {
                storage.await(WAIT_S, TimeUnit.SECONDS);
            } catch (InterruptedException stop) {
                throw new IOException(stop);
            }
        });
        var analyses = new AtomicInteger();
        var delivered = Collections.synchronizedList(new ArrayList<Long>());
        var mostWaiting = new AtomicInteger();
        var all = new CountDownLatch(asked);

        try (var analyzer = new FlowAnalyzer(cache, new FlowAnalyzer.Listener() {
            @Override public void ready(long generation, FlowCache.Key key, FlowCache.Pair pair, boolean fromCache) {
                delivered.add(key.fromPtsUs);
                all.countDown();
            }
            @Override public void failed(long generation, FlowCache.Key key, Exception problem) {}
        })) {

            var work = new ArrayList<FlowAnalyzer.Work>();
            for (int i = 0; i < asked; i++) work.add(work("many", i * 100L, 4, 3, analyses, analyzer, mostWaiting, began));
            analyzer.plan(1, 0, asked * 100L, work);
            boolean arrived = all.await(WAIT_S, TimeUnit.SECONDS);
            is("storage stuck on its first write: all twenty results are still told ready", "20 ready, 20 worked out, 1 write begun",
                    (arrived ? delivered.size() : -1) + " ready, " + analyses.get() + " worked out, " + writes.get() + " write begun");
            mostWaiting.accumulateAndGet(analyzer.storesWaiting(), Math::max);
            is("no more than " + FlowAnalyzer.STORE_QUEUE_PAIRS + " results ever wait to be stored", FlowAnalyzer.STORE_QUEUE_PAIRS,
                    mostWaiting.get());
            is("the rest are let go from storing, not from the preview", (long) (asked - 1 - FlowAnalyzer.STORE_QUEUE_PAIRS),
                    analyzer.storesDropped());
            storage.countDown();
            await(() -> analyzer.storesWaiting() == 0 && stored(folder) == 1 + FlowAnalyzer.STORE_QUEUE_PAIRS);
            is("once the storage moves again, the one in hand and the waiting ones are stored", 1L + FlowAnalyzer.STORE_QUEUE_PAIRS,
                    stored(folder));
            is("and nothing waits in memory any more", 0L, analyzer.storeBytesWaiting());
        }

        // Next time: what was stored is read, what was let go is worked out again.
        var again = new AtomicInteger();
        var fromCache = new AtomicInteger();
        var allAgain = new CountDownLatch(asked);
        try (var analyzer = new FlowAnalyzer(new FlowCache(folder.toFile(), 1_000_000), new FlowAnalyzer.Listener() {
            @Override public void ready(long generation, FlowCache.Key key, FlowCache.Pair pair, boolean cached) {
                if (cached) fromCache.incrementAndGet();
                allAgain.countDown();
            }
            @Override public void failed(long generation, FlowCache.Key key, Exception problem) {}
        })) {
            var work = new ArrayList<FlowAnalyzer.Work>();
            for (int i = 0; i < asked; i++) work.add(work("many", i * 100L, 4, 3, again, null, null, null));
            analyzer.plan(1, 0, asked * 100L, work);
            boolean arrived = allAgain.await(WAIT_S, TimeUnit.SECONDS);
            is("next time the stored ones are read and the others worked out again", "9 read, 11 worked out",
                    (arrived ? fromCache.get() : -1) + " read, " + again.get() + " worked out");
            // How many of the eleven are stored this time depends on the disk; only let the line empty before closing.
            await(() -> analyzer.storesWaiting() == 0);
        }
    }

    /** Large results: the line is also short in bytes. Each of these is 6 MB; the limit is 8 MB. */
    private static void fewLargeResults(Path folder) throws Exception {
        int side = 512, asked = 4;
        long each = (long) side * side * 2 * 3 * Float.BYTES;
        var storage = new CountDownLatch(1);
        var began = new CountDownLatch(1);
        var cache = new FlowCache(folder.toFile(), 64L << 20, (temporary, target) -> {
            began.countDown();
            try {
                storage.await(WAIT_S, TimeUnit.SECONDS);
            } catch (InterruptedException stop) {
                throw new IOException(stop);
            }
        });
        var all = new CountDownLatch(asked);
        var mostBytes = new java.util.concurrent.atomic.AtomicLong();
        try (var analyzer = new FlowAnalyzer(cache, new FlowAnalyzer.Listener() {
            @Override public void ready(long generation, FlowCache.Key key, FlowCache.Pair pair, boolean fromCache) {
                all.countDown();
            }
            @Override public void failed(long generation, FlowCache.Key key, Exception problem) {}
        })) {
            var work = new ArrayList<FlowAnalyzer.Work>();
            for (int i = 0; i < asked; i++) {
                long from = i * 100L;
                var key = key("large", from, side, side);
                work.add(new FlowAnalyzer.Work() {
                    @Override public FlowCache.Key key() { return key; }
                    @Override public FlowCache.Pair analyze(FlowAnalyzer.Cancellation cancellation) throws Exception {
                        // The first result's write is under way before the second is worked out.
                        if (from != 0) began.await(WAIT_S, TimeUnit.SECONDS);
                        mostBytes.accumulateAndGet(analyzer.storeBytesWaiting(), Math::max);
                        return pair(from, side, side);
                    }
                });
            }
            analyzer.plan(1, 0, asked * 100L, work);
            boolean arrived = all.await(WAIT_S, TimeUnit.SECONDS);
            mostBytes.accumulateAndGet(analyzer.storeBytesWaiting(), Math::max);
            is("four results of 6 MB, storage stuck: all four are told ready", true, arrived);
            is("no more than " + (FlowAnalyzer.STORE_QUEUE_BYTES >> 20) + " MB waits to be stored (here: one result)",
                    each, mostBytes.get());
            is("one is being written, one waits, two are let go from storing", "1 waiting, 2 let go",
                    analyzer.storesWaiting() + " waiting, " + analyzer.storesDropped() + " let go");
            storage.countDown();
            await(() -> analyzer.storesWaiting() == 0 && stored(folder) == 2);
            is("large results: the two that were kept are stored", 2L, stored(folder));
        }
    }

    private static FlowAnalyzer.Work work(String source, long from, int w, int h, AtomicInteger analyses,
                                          FlowAnalyzer watched, AtomicInteger mostWaiting, CountDownLatch firstWriteBegan) {
        var key = key(source, from, w, h);
        return new FlowAnalyzer.Work() {
            @Override public FlowCache.Key key() { return key; }
            @Override public FlowCache.Pair analyze(FlowAnalyzer.Cancellation cancellation) throws Exception {
                // The first result's write is under way before the second is worked out.
                if (from != 0 && firstWriteBegan != null) firstWriteBegan.await(WAIT_S, TimeUnit.SECONDS);
                analyses.incrementAndGet();
                if (watched != null) mostWaiting.accumulateAndGet(watched.storesWaiting(), Math::max);
                return pair(from, w, h);
            }
        };
    }

    private static FlowCache.Key key(String source, long from, int w, int h) {
        return new FlowCache.Key(source, 0, 0, 0, w, h, from, from + 100, "test", "high", w, h);
    }

    private static FlowCache.Pair pair(long from, int w, int h) {
        float[] u = new float[w * h], v = new float[w * h], c = new float[w * h];
        for (int i = 0; i < u.length; i++) {
            u[i] = (i + from) % 7;
            v[i] = -u[i];
            c[i] = 1f;
        }
        return new FlowCache.Pair(new FlowField(w, h, u, v, c, from, from + 100),
                new FlowField(w, h, v, u, c, from + 100, from));
    }

    private static long stored(Path folder) throws IOException {
        try (var files = Files.list(folder)) {
            return files.filter(f -> f.toString().endsWith(".flow")).count();
        }
    }

    private interface Until {
        boolean reached() throws Exception;
    }

    private static void await(Until until) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_S);
        while (!until.reached() && System.nanoTime() < deadline) Thread.sleep(5);
    }

    /** Windows refuses to delete a file that is still open; try again for a while. */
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
