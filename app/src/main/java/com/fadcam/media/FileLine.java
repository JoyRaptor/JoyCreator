package com.fadcam.media;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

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

    /** After everything asked before. */
    public void then(Runnable step) {
        line.execute(() -> safely(step));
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
        line.execute(() -> {
            try {
                safely(step);
            } finally {
                synchronized (this) {
                    waiting -= n;
                    notifyAll();
                }
            }
        });
    }

    /** A step that fails must not take the app down in the middle of a take. */
    private static void safely(Runnable step) {
        try {
            step.run();
        } catch (RuntimeException e) {
            e.printStackTrace();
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
