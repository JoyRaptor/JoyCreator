package com.fadcam.media;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * What a take does with its files, in order, on a thread of its own: write, close the full one, open the next. On the thread
 * that empties the encoder it made the picture stand still for half a second and more at every new file (12-24). The film goes
 * on in memory meanwhile, up to {@link #MOST_WAITING}; then whoever films waits for the storage, as it always did.
 * Plain Java (JVM harness {@code tools/jvm-harness/run-recording-room.sh}).
 */
public final class FileLine {
    public static final long MOST_WAITING = 64L << 20;
    /** Tests only: opening the next file takes this much longer. */
    public static volatile long slowOpenForTest;

    /** Steps asked for and not yet done, of every take there is, by their number: more than none, and some file may still be being written. */
    private static final ConcurrentSkipListSet<Long> undone = new ConcurrentSkipListSet<>();
    private static final AtomicLong asked = new AtomicLong();
    /** Files in a chosen folder that are let go of once the storage has written up to that number. */
    private static final Map<Closeable, Long> held = new IdentityHashMap<>();

    private final ThreadPoolExecutor line;
    private volatile Thread at;
    private long waiting;

    public FileLine() {
        line = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, "FilmFiles");
            at = t;
            return t;
        });
        line.allowCoreThreadTimeOut(true);
    }

    /** Whether every file was written and closed. Until then nobody can say from a file what is in it. */
    public static boolean allWritten() { return undone.isEmpty(); }

    /** How much was asked so far, for {@link #written}. */
    public static long asked() { return asked.get(); }

    /** Whether all that was asked up to then is done, whatever a later take is writing by now. */
    public static boolean written(long upTo) { return undone.headSet(upTo, true).isEmpty(); }

    /**
     * Lets go of a file in a chosen folder once all that was asked so far is written: at once when it is, else later. The storage
     * may take longer than a recorder waits, and a file that was let go of takes nothing more; its folder is then told that it is done.
     */
    public static void closeWhenWritten(Closeable file) {
        long upTo = asked();
        if (written(upTo)) {
            close(file);
            return;
        }
        synchronized (held) {
            held.put(file, upTo);
            if (held.size() > 1) return;      // one thread looks after them all, however long the storage takes
            Thread t = new Thread(FileLine::closeHeld, "late-file");
            t.setDaemon(true);
            t.start();
        }
    }

    private static void closeHeld() {
        while (true) {
            List<Closeable> done = new ArrayList<>();
            synchronized (held) {
                for (Map.Entry<Closeable, Long> e : held.entrySet()) if (written(e.getValue())) done.add(e.getKey());
            }
            for (Closeable file : done) close(file);
            synchronized (held) {
                for (Closeable file : done) held.remove(file);
                if (held.isEmpty()) return;
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                // nobody does that, and the files still wait
            }
        }
    }

    private static void close(Closeable file) {
        try {
            file.close();
        } catch (IOException | RuntimeException e) {
            e.printStackTrace();
        }
    }

    private static long ask() {
        long n = asked.incrementAndGet();
        undone.add(n);
        return n;
    }

    /** After everything asked before. */
    public void then(Runnable step) {
        long mine = ask();
        line.execute(() -> safely(step, mine));
    }

    /** The same for a step that holds so many bytes of film. */
    public void bytes(int n, Runnable step) {
        synchronized (this) {
            while (waiting > 0 && waiting + n > MOST_WAITING) {
                try {
                    wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            waiting += n;
        }
        long mine = ask();
        line.execute(() -> {
            try {
                safely(step, mine);
            } finally {
                synchronized (this) {
                    waiting -= n;
                    notifyAll();
                }
            }
        });
    }

    /** A step that fails must not take the app down in the middle of a take. */
    private static void safely(Runnable step, long mine) {
        try {
            step.run();
        } catch (RuntimeException e) {
            e.printStackTrace();
        } finally {
            undone.remove(mine);
        }
    }

    /** Waits until all that was asked is done; false when it is not after {@code ms}. */
    public boolean settle(long ms) {
        if (Thread.currentThread() == at) return false;
        CountDownLatch done = new CountDownLatch(1);
        line.execute(done::countDown);
        boolean broken = false;      // a stop may interrupt this thread; the file still has to be whole
        long end = System.nanoTime() + ms * 1_000_000L;
        try {
            while (true) {
                try {
                    return done.await(Math.max(0, end - System.nanoTime()), TimeUnit.NANOSECONDS);
                } catch (InterruptedException e) {
                    broken = true;
                }
            }
        } finally {
            if (broken) Thread.currentThread().interrupt();
        }
    }
}
