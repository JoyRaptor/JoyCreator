package com.fadcam.ui.faditor.motion.flow;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Motion blur on footage: a result is used first and stored behind. What that must never cost.
 *
 * <p>A stored result is never read half-written, two writers of one result do not spoil each other, the result used right
 * away and the one read back from the cache give the same picture, and no thread outlives its session.
 * Run: {@code bash tools/jvm-harness/run-flow-ready.sh}.
 */
public final class FlowStoreBehindTest {
    private static final long WAIT_S = 60;
    private static final int SIZE = 16;
    private static int bad;

    private static void is(String what, Object want, Object got) {
        boolean ok = want.equals(got);
        if (!ok) bad++;
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("flow-store-behind");
        try {
            halfWrittenIsNeverUsed(root);
            sameResultTwiceAtOnce(root);
            usedAndStoredAreTheSamePicture(root);
            closingEndsTheThreads(root);
        } finally {
            deleteTree(root);
        }
        System.out.println(bad == 0 ? "FlowStoreBehindTest: ok" : "FlowStoreBehindTest: " + bad + " wrong");
        if (bad != 0) System.exit(1);
    }

    // ---- a. never a half-written result ----

    private static void halfWrittenIsNeverUsed(Path root) throws Exception {
        // What the whole file and the right result look like.
        Path reference = root.resolve("reference");
        Looked right = look(reference, null, stored(reference));
        byte[] whole = Files.readAllBytes(reference.resolve(chunkName()));
        is("reference: the result is worked out and stored whole", true, right.pixels != null && whole.length > 64);

        // The final name holds only the first half of the file: the write was cut off.
        Path cut = root.resolve("cut");
        Files.createDirectories(cut);
        Files.write(cut.resolve(chunkName()), Arrays.copyOf(whole, whole.length / 2));
        is("a half file under the final name is a miss for the cache", true,
                new FlowCache(cut.toFile(), 1_000_000).get(key()) == null);
        Looked afterCut = look(cut, null, stored(cut));
        is("a fresh session does not use the half file: it works the result out again", true, afterCut.decodes > 0);
        is("and gets the right result", true, Arrays.equals(right.pixels, afterCut.pixels));
        is("and the half file is replaced by a whole one", true,
                Arrays.equals(whole, Files.readAllBytes(cut.resolve(chunkName()))));

        // A killed app left its side files: one from long ago, one from just now.
        Path side = root.resolve("side");
        Files.createDirectories(side);
        Path old = side.resolve(chunkName() + ".111.tmp"), young = side.resolve(chunkName() + ".222.tmp");
        Files.write(old, Arrays.copyOf(whole, whole.length / 2));
        Files.write(young, Arrays.copyOf(whole, whole.length / 2));
        is("the old side file can be dated back", true,
                old.toFile().setLastModified(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1)));
        Looked afterSide = look(side, null, stored(side));
        is("a fresh session does not use a side file: it works the result out again", true, afterSide.decodes > 0);
        is("and gets the right result beside side files", true, Arrays.equals(right.pixels, afterSide.pixels));
        is("the side file a killed app left long ago is cleared away", false, Files.exists(old));
        is("its result is stored whole beside them", true,
                Arrays.equals(whole, Files.readAllBytes(side.resolve(chunkName()))));

        // The storage stops in the middle of a write: half the bytes, then an error.
        Path stops = root.resolve("stops");
        var attempts = new AtomicInteger();
        FlowCache.CommitHook failing = (temporary, target) -> {
            try (var file = new RandomAccessFile(temporary, "rw")) {
                file.setLength(file.length() / 2);
            }
            attempts.incrementAndGet();
            throw new IOException("stand-in storage: no space left");
        };
        Looked whileFailing = look(stops, failing, () -> attempts.get() >= 1);
        is("storing fails: the result is still used, and it is the right one", true,
                Arrays.equals(right.pixels, whileFailing.pixels));
        await(() -> attempts.get() >= 1 && listed(stops, ".tmp") == 0);
        is("storing fails: nothing is left behind, neither a result file nor a side file", "1 try, 0 flow, 0 tmp",
                Math.min(1, attempts.get()) + " try, " + listed(stops, ".flow") + " flow, " + listed(stops, ".tmp") + " tmp");
        Looked afterFailure = look(stops, null, stored(stops));
        is("after a failed store the result is worked out again next time, and stored", true,
                afterFailure.decodes > 0 && Arrays.equals(right.pixels, afterFailure.pixels)
                        && Arrays.equals(whole, Files.readAllBytes(stops.resolve(chunkName()))));
    }

    // ---- a. two at once ----

    private static void sameResultTwiceAtOnce(Path root) throws Exception {
        // Two sessions, each with its own cache object on the same folder, ask for the same result together.
        Path folder = root.resolve("twice");
        var start = new CountDownLatch(1);
        var results = Collections.synchronizedList(new ArrayList<Looked>());
        var problems = Collections.synchronizedList(new ArrayList<Throwable>());
        var threads = new ArrayList<Thread>();
        for (int i = 0; i < 2; i++) {
            var thread = new Thread(() -> {
                try {
                    start.await();
                    results.add(look(folder, null, stored(folder)));
                } catch (Throwable problem) {
                    problems.add(problem);
                }
            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        for (Thread thread : threads) thread.join(TimeUnit.SECONDS.toMillis(WAIT_S));
        is("two sessions at once: both get their result", "2 results, 0 problems",
                results.size() + " results, " + problems.size() + " problems");
        Looked alone = look(root.resolve("alone"), null, stored(root.resolve("alone")));
        boolean same = results.size() == 2;
        for (Looked one : results) same &= Arrays.equals(alone.pixels, one.pixels);
        is("two sessions at once: both results are the right one", true, same);

        // Many writers and readers of one result, straight at the cache.
        Path crowd = root.resolve("crowd");
        var pair = new AtomicReference<FlowCache.Pair>();
        try (var session = new IndexedFlowSession(new FlowCache(root.resolve("pair").toFile(), 1_000_000))) {
            long source = session.setSource(times(), film(), FlowStoreBehindTest::frame);
            session.plan(source, 200, 100, 301, 100, 301);
            await(() -> session.ready(source, 100, 200) != null);
            pair.set(session.ready(source, 100, 200));
        }
        byte[] want = pixels(pair.get());
        var spoiled = new AtomicInteger();
        var reads = new AtomicInteger();
        var stop = new AtomicBoolean();
        var crowdThreads = new ArrayList<Thread>();
        for (int i = 0; i < 6; i++) {
            boolean writer = i < 3;
            var thread = new Thread(() -> {
                try {
                    var cache = new FlowCache(crowd.toFile(), 1_000_000);
                    for (int round = 0; round < 40 && !stop.get(); round++) {
                        if (writer) {
                            try {
                                cache.put(key(), pair.get());
                            } catch (IOException busy) {
                                // Windows refuses to replace a file that is being read; the earlier whole file stays.
                            }
                        } else {
                            FlowCache.Pair read = cache.get(key());
                            if (read == null) continue;
                            reads.incrementAndGet();
                            if (!Arrays.equals(want, pixels(read))) spoiled.incrementAndGet();
                        }
                    }
                } catch (Throwable problem) {
                    problems.add(problem);
                }
            });
            crowdThreads.add(thread);
            thread.start();
        }
        for (Thread thread : crowdThreads) thread.join(TimeUnit.SECONDS.toMillis(WAIT_S));
        stop.set(true);
        FlowCache.Pair last = new FlowCache(crowd.toFile(), 1_000_000).get(key());
        is("three writers and three readers of one result: no read is spoiled", "0 spoiled, 0 problems, stored whole",
                spoiled.get() + " spoiled, " + problems.size() + " problems, "
                        + (last != null && Arrays.equals(want, pixels(last)) ? "stored whole" : "not stored"));
        is("the writers leave no side file", 0L, listed(crowd, ".tmp"));
        System.out.println("     " + reads.get() + " reads found the result while it was being written again");
    }

    // ---- b. the same picture ----

    private static void usedAndStoredAreTheSamePicture(Path root) throws Exception {
        Path folder = root.resolve("same");
        var storage = new CountDownLatch(1);
        var used = new AtomicReference<FlowCache.Pair>();
        var usedBeforeStored = new AtomicBoolean();
        // Vectors on and between the stored steps (a step is 1/16 pixel), both signs, and every trust value.
        var key = new FlowCache.Key("values", 0, 0, 0, 64, 64, 100, 200, "test", "quarter", 16, 16, 1000);
        int n = 16 * 16;
        float[] fu = new float[n], fv = new float[n], fc = new float[n], bu = new float[n], bv = new float[n], bc = new float[n];
        for (int i = 0; i < n; i++) {
            fu[i] = (i - 128) / 32f;              // every half step from -4 to +4
            fv[i] = ((i * 37) % 401 - 200) / 37f; // between steps
            fc[i] = i / 255f;
            bu[i] = -fu[i] + 0.01f;
            bv[i] = -fv[i] - 1 / 32f;
            bc[i] = 1f - fc[i];
        }
        var made = new FlowCache.Pair(new FlowField(16, 16, fu, fv, fc, 100, 200),
                new FlowField(16, 16, bu, bv, bc, 200, 100), java.util.EnumSet.of(FlowCache.Flag.OCCLUSION));
        var cache = new FlowCache(folder.toFile(), 1_000_000, (temporary, target) -> {
            try {
                storage.await(WAIT_S, TimeUnit.SECONDS);
            } catch (InterruptedException stop) {
                throw new IOException(stop);
            }
        });
        var ready = new CountDownLatch(1);
        try (var analyzer = new FlowAnalyzer(cache, new FlowAnalyzer.Listener() {
            @Override public void ready(long generation, FlowCache.Key k, FlowCache.Pair pair, boolean fromCache) {
                used.set(pair);
                usedBeforeStored.set(storage.getCount() == 1 && cache.get(k) == null);
                ready.countDown();
            }
            @Override public void failed(long generation, FlowCache.Key k, Exception problem) {}
        })) {
            analyzer.plan(1, 100, 200, List.of(new FlowAnalyzer.Work() {
                @Override public FlowCache.Key key() { return key; }
                @Override public FlowCache.Pair analyze(FlowAnalyzer.Cancellation cancellation) { return made; }
            }));
            boolean arrived = ready.await(WAIT_S, TimeUnit.SECONDS);
            is("the result is used while its file is not stored yet", true, arrived && usedBeforeStored.get());
            storage.countDown();
            await(() -> cache.get(key) != null);
        }
        FlowCache.Pair stored = new FlowCache(folder.toFile(), 1_000_000).get(key);
        is("the result is stored afterwards", true, stored != null);
        if (stored == null || used.get() == null) return;
        is("used right away and read back: the forward picture is the same bytes", true,
                Arrays.equals(FlowTexturePixels.rgba(used.get().forward), FlowTexturePixels.rgba(stored.forward)));
        is("used right away and read back: the backward picture is the same bytes", true,
                Arrays.equals(FlowTexturePixels.rgba(used.get().backward), FlowTexturePixels.rgba(stored.backward)));
        boolean flags = true;
        for (FlowCache.Flag flag : FlowCache.Flag.values()) flags &= used.get().has(flag) == stored.has(flag);
        is("used right away and read back: the same marks, size and times", true, flags
                && used.get().forward.width == stored.forward.width && used.get().forward.height == stored.forward.height
                && used.get().forward.fromPtsUs == stored.forward.fromPtsUs
                && used.get().backward.fromPtsUs == stored.backward.fromPtsUs);
        // The picture drawn from a result is made of these bytes; the numbers behind them are rounded when stored.
        float furthest = 0;
        for (int i = 0; i < n; i++) {
            furthest = Math.max(furthest, Math.abs(used.get().forward.u(i % 16, i / 16) - stored.forward.u(i % 16, i / 16)));
        }
        is("the numbers behind differ by no more than half a stored step (1/32 pixel)", true, furthest <= 1 / 32f);
    }

    // ---- c. no thread outlives its session ----

    private static void closingEndsTheThreads(Path root) throws Exception {
        await(() -> flowThreads() == 0);
        is("before: no flow thread is left from the checks above", 0, flowThreads());

        // Storage that takes two seconds a write and can be told to stop.
        Path slow = root.resolve("closing-slow");
        var entered = new CountDownLatch(1);
        var session = new IndexedFlowSession(new FlowCache(slow.toFile(), 1_000_000, (temporary, target) -> {
            entered.countDown();
            try {
                Thread.sleep(2000);
            } catch (InterruptedException stop) {
                throw new IOException(stop);
            }
        }));
        long source = session.setSource(times(), film(), FlowStoreBehindTest::frame);
        session.plan(source, 200, 100, 301, 100, 301);
        await(() -> session.ready(source, 100, 200) != null && session.ready(source, 200, 300) != null);
        boolean writing = entered.await(WAIT_S, TimeUnit.SECONDS);
        long closedAt = System.nanoTime();
        session.close();
        await(() -> flowThreads() == 0);
        double took = (System.nanoTime() - closedAt) / 1e9;
        is("a session closed with one write under way and one waiting: its threads end", "writing, 0 threads",
                (writing ? "writing" : "not writing") + ", " + flowThreads() + " threads");
        is("and they end at once, not after the waiting writes (under 1.5 s)", true, took < 1.5);
        is("the writes it let go leave nothing behind", "0 flow, 0 tmp",
                listed(slow, ".flow") + " flow, " + listed(slow, ".tmp") + " tmp");

        // Storage that cannot be told to stop: the one write under way finishes, then the thread ends.
        Path deaf = root.resolve("closing-deaf");
        var inside = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var deafSession = new IndexedFlowSession(new FlowCache(deaf.toFile(), 1_000_000, (temporary, target) -> {
            inside.countDown();
            while (release.getCount() != 0) {
                try {
                    release.await();
                } catch (InterruptedException ignored) {
                    // A real write to slow storage does not stop when it is asked to.
                }
            }
        }));
        long deafSource = deafSession.setSource(times(), film(), FlowStoreBehindTest::frame);
        deafSession.plan(deafSource, 200, 100, 301, 100, 301);
        await(() -> deafSession.ready(deafSource, 100, 200) != null && deafSession.ready(deafSource, 200, 300) != null);
        boolean deafWriting = inside.await(WAIT_S, TimeUnit.SECONDS);
        deafSession.close();
        release.countDown();
        await(() -> flowThreads() == 0);
        is("a write that cannot be stopped: once it returns, the threads end", "writing, 0 threads",
                (deafWriting ? "writing" : "not writing") + ", " + flowThreads() + " threads");
        is("a write that finishes after the close is not moved into place", "0 flow, 0 tmp",
                listed(deaf, ".flow") + " flow, " + listed(deaf, ".tmp") + " tmp");
    }

    // ---- helpers ----

    private record Looked(byte[] pixels, int decodes) {}

    /** One session asks for the result between 100 and 200 and reports the picture bytes it was given. */
    private static Looked look(Path folder, FlowCache.CommitHook storage, Until beforeClosing) throws Exception {
        var decodes = new AtomicInteger();
        try (var session = new IndexedFlowSession(new FlowCache(folder.toFile(), 1_000_000, storage))) {
            long source = session.setSource(times(), film(), (pts, w, h) -> {
                decodes.incrementAndGet();
                return frame(pts, w, h);
            });
            session.plan(source, 100, 100, 201, 100, 201);
            await(() -> session.ready(source, 100, 200) != null);
            FlowCache.Pair pair = session.ready(source, 100, 200);
            await(beforeClosing);
            return new Looked(pair == null ? null : pixels(pair), decodes.get());
        }
    }

    private static Until stored(Path folder) {
        return () -> new FlowCache(folder.toFile(), 1_000_000).get(key()) != null;
    }

    private static byte[] pixels(FlowCache.Pair pair) {
        byte[] forward = FlowTexturePixels.rgba(pair.forward), backward = FlowTexturePixels.rgba(pair.backward);
        byte[] both = Arrays.copyOf(forward, forward.length + backward.length);
        System.arraycopy(backward, 0, both, forward.length, backward.length);
        return both;
    }

    private static VideoPresentationIndex times() {
        var times = new VideoPresentationIndex.Builder();
        for (long pts : new long[]{100, 200, 300}) times.add(pts);
        return times.finish();
    }

    private static IndexedFlowQueue.Source film() {
        return new IndexedFlowQueue.Source("film", 0, 0, 0, SIZE, SIZE, "test", "quarter", SIZE, SIZE, 1000);
    }

    private static FlowCache.Key key() {
        return film().key(new VideoPresentationIndex.Pair(100, 200));
    }

    private static String chunkName() {
        var name = new StringBuilder();
        for (byte b : key().digest()) name.append(String.format("%02x", b & 0xff));
        return name.append(".flow").toString();
    }

    /** A soft blob that moves one pixel to the right with every frame. */
    private static LumaImage frame(long pts, int w, int h) {
        float[] luma = new float[w * h];
        double centre = w / 2.0 - 1 + pts / 100.0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double dx = x - centre, dy = y - h / 2.0;
                luma[y * w + x] = (float) Math.exp(-(dx * dx + dy * dy) / 12.0);
            }
        }
        return new LumaImage(w, h, luma);
    }

    private static long listed(Path folder, String ending) throws IOException {
        if (!Files.isDirectory(folder)) return 0;
        try (var files = Files.list(folder)) {
            return files.filter(f -> f.toString().endsWith(ending)).count();
        }
    }

    private static int flowThreads() {
        int count = 0;
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.isAlive() && thread.getName().startsWith("Studio flow")) count++;
        }
        return count;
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
