package com.fadcam.ui.faditor.motion.flow;

import com.fadcam.ui.faditor.motion.PreviewMotionClock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Host coverage for exact renderer lookup during source, trim and load changes. */
public final class IndexedFlowSessionTest {
    private static final int SIZE = 8;
    private static final int PAIR_BYTES = SIZE * SIZE * 2 * 3 * Float.BYTES;
    private static final LumaImage FLAT = new LumaImage(SIZE, SIZE, new float[SIZE * SIZE]);
    /** Real files are written and flushed behind each pair; on a busy disk one flush took 9 s. */
    private static final long WAIT_S = 30;
    private int assertions;

    public static void main(String[] args) throws Exception {
        var test = new IndexedFlowSessionTest();
        Path root = Files.createTempDirectory("studio-flow-session");
        try {
            if (args.length == 1 && args[0].equals("--preview-binding")) {
                test.editorBindingUsesLatchedSourcePts(root);
            } else {
                test.replacementRejectsOldSource(root.resolve("replacement"));
                test.keepsOnlyNearestExactPairs(root.resolve("resident"));
                test.warmPairsAndOversizedSource(root.resolve("warm"));
            }
        } finally {
            deleteTree(root);
        }
        System.out.println("IndexedFlowSessionTest: " + test.assertions + " assertions");
    }

    /**
     * Closing a session does not wait for its worker, which may still be writing a cache file. Windows refuses to delete
     * an open file, so try again for a while; a file that stays open longer still fails the test.
     */
    private static void deleteTree(Path root) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_S);
        while (true) {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                return;
            } catch (IOException | java.io.UncheckedIOException stillWriting) {
                if (System.nanoTime() > deadline) throw stillWriting;
                Thread.sleep(20);
            }
        }
    }

    private void editorBindingUsesLatchedSourcePts(Path root) throws Exception {
        var clock = new PreviewMotionClock();
        var finishOld = new CountDownLatch(1);
        var oldRetiring = new CountDownLatch(1);
        var nextOpening = new CountDownLatch(1);
        try (var binding = new PreviewIndexedFlow(() -> new FlowCache(root.toFile(), 1_000_000))) {
            binding.setSource(new PreviewIndexedFlow.Source("old", 100, 301,
                    cancel -> new PreviewIndexedFlow.Prepared(index(), source("old"),
                            (pts, w, h) -> FLAT, () -> {
                                oldRetiring.countDown();
                                finishOld.await(WAIT_S, TimeUnit.SECONDS);
                            })));
            long oldGeneration = clock.reset();
            clock.onFrame(oldGeneration, 10_000, 9_000, 200, "old");
            var oldFrame = clock.latch(10_000);
            binding.observe(oldFrame);
            check(awaitPreviewPair(binding, oldFrame) != null,
                    "editor plans from latched source PTS rather than editor time");
            check(new PreviewIndexedFlow.Neighbours(100, 300).equals(binding.neighbours(oldFrame)),
                    "paused donors follow the exact PTS of the latched texture");
            var replacement = new PreviewIndexedFlow.Source("next", 200, 301, cancel -> {
                nextOpening.countDown();
                return new PreviewIndexedFlow.Prepared(index(), source("next"),
                        (pts, w, h) -> FLAT, () -> {});
            });
            // Hold the index worker at the drain boundary to test the immediate fence.
            synchronized (binding) {
                binding.setSource(replacement);
                check(binding.ready(oldFrame, 200, 300) == null,
                        "editor source switch immediately rejects the old latched pair");
                check(binding.neighbours(oldFrame) == null,
                        "editor source switch immediately rejects the old color donor request");
            }
            check(oldRetiring.await(WAIT_S, TimeUnit.SECONDS), "previous source retires off the render thread");
            binding.observe(oldFrame);
            check(nextOpening.getCount() == 1, "old latched PTS cannot plan the replacement source");

            long nextGeneration = clock.reset();
            check(!clock.isCurrent(oldFrame), "seek or source rebind fences the previously latched frame");
            clock.onFrame(nextGeneration, 11_000, 10_000, 200, "next");
            var nextFrame = clock.latch(11_000);
            binding.observe(nextFrame);
            check(binding.ready(nextFrame, 200, 300) == null,
                    "replacement at identical PTS starts on fallback");
            finishOld.countDown();
            check(awaitPreviewPair(binding, nextFrame) != null, "replacement publishes its own pair");
            check(binding.neighbours(nextFrame) == null,
                    "same-PTS replacement cannot reuse a donor before its trim");
            check(binding.ready(oldFrame, 200, 300) == null, "old frame cannot borrow replacement flow");
            check(binding.ready(nextFrame, 200, 301) == null, "inexact neighbour cannot borrow flow");
            binding.setSource(null);
            check(binding.ready(nextFrame, 200, 300) == null, "route teardown immediately clears flow");
        } finally {
            finishOld.countDown();
        }
    }

    private static FlowCache.Pair awaitPreviewPair(PreviewIndexedFlow binding,
            PreviewMotionClock.Frame frame) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_S);
        do {
            var pair = binding.ready(frame, 200, 300);
            if (pair != null) return pair;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        return null;
    }

    private void replacementRejectsOldSource(Path root) throws Exception {
        var cache = new FlowCache(root.toFile(), 1_000_000);
        var index = index();
        var oldDecode = new CountDownLatch(1);
        var finishOld = new CountDownLatch(1);
        try (var session = new IndexedFlowSession(cache)) {
            long old = session.setSource(index, source("old"), (pts, width, height) -> {
                if (pts == 300) {
                    oldDecode.countDown();
                    if (!finishOld.await(WAIT_S, TimeUnit.SECONDS)) throw new IOException("old decode timeout");
                }
                return FLAT;
            });
            session.plan(old, 100, 100, 150, 100, 201);
            check(awaitPair(session, old, 100, 200) != null, "old source publishes its exact pair");
            session.plan(old, 200, 200, 250, 200, 301);
            check(oldDecode.await(WAIT_S, TimeUnit.SECONDS), "second old pair begins decoding");
            long replacement = session.setSource(index, source("replacement"), (pts, width, height) -> FLAT);
            check(old != replacement && session.ready(old, 100, 200) == null,
                    "source replacement immediately hides old renderer results");
            check(session.ready(replacement, 200, 300) == null,
                    "matching PTS is sharp while replacement work is unavailable");
            session.clearSource(old);
            session.plan(old, 100, 100, 150, 100, 201);
            session.plan(replacement, 200, 200, 250, 200, 301);
            finishOld.countDown();
            check(awaitPair(session, replacement, 200, 300) != null,
                    "replacement survives late old-source actions");
            check(cache.get(key("old", 200, 300)) == null,
                    "in-flight old pair writes no stale cache chunk");
            check(session.ready(old, 200, 300) == null, "old token cannot obtain replacement flow");
            session.clearSource(replacement);
            check(session.ready(replacement, 200, 300) == null, "clear hides all renderer results");
        } finally {
            finishOld.countDown();
        }
    }

    private void keepsOnlyNearestExactPairs(Path root) throws Exception {
        var cache = new FlowCache(root.toFile(), 1_000_000);
        try (var session = new IndexedFlowSession(cache, 2 * PAIR_BYTES)) {
            long token = session.setSource(index(), source("bounded"), (pts, width, height) -> FLAT);
            session.setPaused(true);
            session.plan(token, 300, 0, 700, 0, 700);
            check(session.ready(token, 300, 400) == null, "paused worker never blocks the renderer");
            session.setPaused(false);
            check(awaitPair(session, token, 300, 400) != null, "playhead pair is resident");
            check(awaitPair(session, token, 200, 300) != null, "nearby preceding pair is resident");
            check(awaitCachePair(cache, key("bounded", 500, 600)),
                    "more visible pairs warm disk beyond the resident budget");
            check(session.ready(token, 500, 600) == null, "farther ready pair stays outside memory budget");
            check(session.ready(token, 300, 401) == null && session.ready(token, 400, 300) == null,
                    "renderer lookup requires exact sorted pair endpoints");

            session.setPaused(true);
            session.plan(token, 400, 100, 650, 300, 600);
            check(session.ready(token, 200, 300) == null, "cut replan hides an old pair immediately");
            check(session.ready(token, 300, 400) != null, "overlapping pair stays ready during replan");
            check(session.ready(token, 400, 500) == null, "new window never substitutes old flow");
            session.setPaused(false);
            check(awaitPair(session, token, 400, 500) != null, "new window publishes exact replacement");
            session.close();
            check(session.ready(token, 400, 500) == null, "close invalidates the renderer token");
        }
    }

    private void warmPairsAndOversizedSource(Path root) throws Exception {
        var cache = new FlowCache(root.toFile(), 1_000_000);
        var decoderCalls = new AtomicInteger();
        try (var session = new IndexedFlowSession(cache, PAIR_BYTES)) {
            long token = session.setSource(index(), source("shared"), (pts, width, height) -> {
                decoderCalls.incrementAndGet();
                return FLAT;
            });
            session.plan(token, 200, 200, 250, 200, 301);
            check(awaitPair(session, token, 200, 300) != null, "first session analyzes the pair");
            check(decoderCalls.get() == 2, "first pair decodes both frames");
            // The pair is ready before its file; a session closed now would let the write go.
            check(awaitCachePair(cache, key("shared", 200, 300)), "first session stores the pair behind");
        }
        try (var session = new IndexedFlowSession(cache, PAIR_BYTES)) {
            long token = session.setSource(index(), source("shared"), (pts, width, height) -> {
                throw new IOException("warm lookup decoded again");
            });
            session.plan(token, 200, 200, 250, 200, 301);
            check(awaitPair(session, token, 200, 300) != null, "fresh session reads warm cache");
        }
        try (var session = new IndexedFlowSession(cache, PAIR_BYTES - 1)) {
            long token = session.setSource(index(), source("shared"), (pts, width, height) -> FLAT);
            session.plan(token, 200, 200, 250, 200, 301);
            check(awaitPair(session, token, 200, 300, 150) == null,
                    "pair too large for the budget cannot publish even from disk");
        }
    }

    private static VideoPresentationIndex index() {
        var builder = new VideoPresentationIndex.Builder();
        for (int pts = 100; pts <= 600; pts += 100) builder.add(pts);
        return builder.finish();
    }

    private static IndexedFlowQueue.Source source(String fingerprint) {
        return new IndexedFlowQueue.Source(fingerprint, 0, 0, 0, SIZE * 4, SIZE * 4,
                "host-v1", "quarter", SIZE, SIZE, 150);
    }

    private static FlowCache.Key key(String source, long from, long to) {
        return new FlowCache.Key(source, 0, 0, 0, SIZE * 4, SIZE * 4, from, to,
                "host-v1", "quarter", SIZE, SIZE, 150);
    }

    private static FlowCache.Pair awaitPair(IndexedFlowSession session, long token, long from, long to)
            throws InterruptedException {
        return awaitPair(session, token, from, to, TimeUnit.SECONDS.toMillis(WAIT_S));
    }

    private static FlowCache.Pair awaitPair(IndexedFlowSession session, long token, long from, long to,
                                            long timeoutMs) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        do {
            FlowCache.Pair pair = session.ready(token, from, to);
            if (pair != null) return pair;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        return null;
    }

    private static boolean awaitCachePair(FlowCache cache, FlowCache.Key key) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_S);
        do {
            if (cache.get(key) != null) return true;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        return false;
    }

    private void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
}
