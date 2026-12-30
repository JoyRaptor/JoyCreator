package com.fadcam.ui.faditor.motion.flow;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Range-first coordinator for analysed footage flow (STU-7 C6, spec section 6): one worker
 * works the pairs out, a second thread stores them.
 *
 * <p>The host supplies decode/estimate work because a GPU estimator may require its own context.
 * This class owns only the hard scheduling contract: visible PTS pairs first, disk cache before
 * analysis, a cancellable source generation, pause under load, and no stale callback or cache
 * write after the source changes. Reprioritising a viewport does not cancel running source-space
 * analysis; that result remains valid across a seek.
 *
 * <p>A pair is told ready the moment it is worked out. Its cache file is written behind, on the
 * store thread, so slow storage never holds a result back and never holds up the next pair. The
 * pairs that wait to be stored are bounded ({@link #STORE_QUEUE_PAIRS}, {@link #STORE_QUEUE_BYTES});
 * when the line is full the newest pair is simply not stored. That pair has already been told
 * ready, and it is worked out again the next time it is wanted. A write that fails is treated the
 * same way and is told to nobody.
 */
public final class FlowAnalyzer implements AutoCloseable {
    public interface Cancellation {
        boolean isCancelled();
    }

    public interface Work {
        FlowCache.Key key();
        FlowCache.Pair analyze(Cancellation cancellation) throws Exception;
    }

    /** Invoked on the worker. Post any longer work and recheck the generation when it runs. */
    public interface Listener {
        void ready(long sourceGeneration, FlowCache.Key key, FlowCache.Pair pair, boolean fromCache);
        void failed(long sourceGeneration, FlowCache.Key key, Exception problem);
    }

    /** At most this many pairs wait to be stored; one more may be in the middle of its write. */
    static final int STORE_QUEUE_PAIRS = 8;
    /**
     * At most this much pair memory waits to be stored: as much again as a session keeps ready for
     * the renderer. One pair is always let in, so a single large pair can still be stored.
     */
    static final long STORE_QUEUE_BYTES = 8L * 1024 * 1024;
    // Two vector components plus confidence, all floats, in both directions.
    private static final int BYTES_PER_PAIR_PIXEL = 2 * 3 * Float.BYTES;

    private final Object lock = new Object();
    private final FlowCache cache;
    private final Listener listener;
    private final ExecutorService worker;
    private final ExecutorService storer;
    private final List<Entry> pending = new ArrayList<>();
    private final ArrayDeque<Store> stores = new ArrayDeque<>();
    // Pairs of the current source that are worked out and not on disk yet, waiting or being written.
    private final Map<String, FlowCache.Pair> unstored = new HashMap<>();
    private long storeBytes;
    private long storesDropped;
    private long generation = Long.MIN_VALUE;
    private long epoch;
    private long order;
    private boolean paused;
    private boolean closed;
    private Entry running;

    public FlowAnalyzer(FlowCache cache, Listener listener) {
        if (cache == null || listener == null) {
            throw new IllegalArgumentException("missing flow analyzer dependency");
        }
        this.cache = cache;
        this.listener = listener;
        worker = Executors.newSingleThreadExecutor(background("Studio flow analysis"));
        storer = Executors.newSingleThreadExecutor(background("Studio flow store"));
        worker.execute(this::runLoop);
        storer.execute(this::storeLoop);
    }

    private static ThreadFactory background(String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        };
    }

    /**
     * Replaces queued work for the current viewport. A changed generation means the source,
     * orientation or crop changed and cancels all older work. The same generation only
     * reprioritises pending pairs; an already-running pair can finish and populate the cache.
     */
    public void plan(long sourceGeneration, long visibleStartUs, long visibleEndUs,
                     List<? extends Work> work) {
        if (visibleEndUs < visibleStartUs) throw new IllegalArgumentException("reversed visible range");
        synchronized (lock) {
            if (closed) return;
            if (sourceGeneration != generation) {
                generation = sourceGeneration;
                epoch++;
                // The old source's pairs are neither delivered nor stored; a write that is
                // under way is refused at its rename.
                forgetStores();
            }
            pending.clear();
            Set<String> scheduled = new HashSet<>();
            if (running != null && running.epoch == epoch) scheduled.add(running.id);
            for (Work item : work) {
                FlowCache.Key key = item.key();
                String id = id(key);
                if (!scheduled.add(id)) continue;
                long midpoint = key.fromPtsUs + (key.toPtsUs - key.fromPtsUs) / 2;
                long distance = midpoint < visibleStartUs ? visibleStartUs - midpoint
                        : midpoint > visibleEndUs ? midpoint - visibleEndUs : 0;
                pending.add(new Entry(epoch, distance, order++, id, key, item));
            }
            pending.sort(Entry::compare);
            lock.notifyAll();
        }
    }

    /** Pauses before the next pair. The running estimator must observe its own thermal limits. */
    public void setPaused(boolean paused) {
        synchronized (lock) {
            this.paused = paused;
            lock.notifyAll();
        }
    }

    public int pendingCount() {
        synchronized (lock) { return pending.size(); }
    }

    /** Pairs that wait for the store thread; the one being written is not counted. */
    int storesWaiting() {
        synchronized (lock) { return stores.size(); }
    }

    long storeBytesWaiting() {
        synchronized (lock) { return storeBytes; }
    }

    /** Pairs that were told ready and not stored because the line to the storage was full. */
    long storesDropped() {
        synchronized (lock) { return storesDropped; }
    }

    /**
     * Ends both threads. Pairs that wait to be stored are let go; a write that is under way
     * finishes its bytes, is not moved into place, and then its thread ends.
     */
    @Override public void close() {
        synchronized (lock) {
            closed = true;
            pending.clear();
            forgetStores();
            lock.notifyAll();
        }
        worker.shutdownNow();
        storer.shutdownNow();
    }

    // Called with lock held.
    private void forgetStores() {
        stores.clear();
        unstored.clear();
        storeBytes = 0;
    }

    private void runLoop() {
        while (true) {
            Entry entry;
            synchronized (lock) {
                while (!closed && (paused || pending.isEmpty())) {
                    try {
                        lock.wait();
                    } catch (InterruptedException interrupted) {
                        if (closed) return;
                    }
                }
                if (closed) return;
                entry = pending.remove(0);
                running = entry;
            }
            run(entry);
            synchronized (lock) {
                running = null;
            }
        }
    }

    private void run(Entry entry) {
        Cancellation cancellation = () -> {
            synchronized (lock) { return !isCurrent(entry); }
        };
        try {
            FlowCache.Pair pair;
            synchronized (lock) {
                // Worked out a moment ago and still on its way to the disk: the same pair again.
                pair = isCurrent(entry) ? unstored.get(entry.id) : null;
            }
            boolean inMemory = pair != null;
            if (pair == null) pair = cache.get(entry.key);
            boolean fromCache = !inMemory && pair != null;
            if (pair == null) {
                pair = entry.work.analyze(cancellation);
                if (pair != null) FlowCache.requireMatch(entry.key, pair);
            }
            if (pair == null) return;
            synchronized (lock) {
                if (!isCurrent(entry)) return;
                // Ready first. The store thread writes the file behind.
                listener.ready(generation, entry.key, pair, fromCache);
                if (!fromCache && !inMemory) offerStore(entry, pair);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception problem) {
            synchronized (lock) {
                if (isCurrent(entry)) listener.failed(generation, entry.key, problem);
            }
        }
    }

    // Called with lock held. A full line drops the newcomer: the pair is already delivered.
    private void offerStore(Entry entry, FlowCache.Pair pair) {
        if (unstored.containsKey(entry.id)) return;
        long bytes = (long) pair.forward.width * pair.forward.height * BYTES_PER_PAIR_PIXEL;
        if (!stores.isEmpty()
                && (stores.size() >= STORE_QUEUE_PAIRS || storeBytes + bytes > STORE_QUEUE_BYTES)) {
            storesDropped++;
            return;
        }
        stores.add(new Store(entry, pair, bytes));
        storeBytes += bytes;
        unstored.put(entry.id, pair);
        lock.notifyAll();
    }

    private void storeLoop() {
        while (true) {
            Store store;
            synchronized (lock) {
                while (!closed && stores.isEmpty()) {
                    try {
                        lock.wait();
                    } catch (InterruptedException interrupted) {
                        if (closed) return;
                    }
                }
                if (closed) return;
                store = stores.remove();
                storeBytes -= store.bytes;
            }
            Entry entry = store.entry;
            try {
                cache.put(entry.key, store.pair, (temporary, target) -> {
                    synchronized (lock) {
                        if (!isCurrent(entry)) return false;
                        FlowCache.renameChunk(temporary, target);
                        return true;
                    }
                });
            } catch (IOException | RuntimeException unwritableCache) {
                // Full or failing storage is no fault of the person's and is not told as one.
                // The pair was delivered from memory and is worked out again next time.
            } finally {
                synchronized (lock) {
                    unstored.remove(entry.id, store.pair);
                }
            }
        }
    }

    // Called with lock held, so membership, the final rename and delivery cannot race plan().
    private boolean isCurrent(Entry entry) { return !closed && epoch == entry.epoch; }

    private static String id(FlowCache.Key key) {
        byte[] digest = key.digest();
        StringBuilder out = new StringBuilder(digest.length * 2);
        for (byte b : digest) out.append(String.format("%02x", b & 0xff));
        return out.toString();
    }

    private static final class Store {
        final Entry entry;
        final FlowCache.Pair pair;
        final long bytes;

        Store(Entry entry, FlowCache.Pair pair, long bytes) {
            this.entry = entry;
            this.pair = pair;
            this.bytes = bytes;
        }
    }

    private static final class Entry {
        final long epoch;
        final long distance;
        final long order;
        final String id;
        final FlowCache.Key key;
        final Work work;

        Entry(long epoch, long distance, long order, String id, FlowCache.Key key, Work work) {
            this.epoch = epoch;
            this.distance = distance;
            this.order = order;
            this.id = id;
            this.key = key;
            this.work = work;
        }

        static int compare(Entry a, Entry b) {
            int byDistance = Long.compare(a.distance, b.distance);
            return byDistance != 0 ? byDistance : Long.compare(a.order, b.order);
        }
    }
}
