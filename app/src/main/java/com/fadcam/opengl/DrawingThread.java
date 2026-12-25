package com.fadcam.opengl;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.media.PictureMaker;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** The thread a take is drawn on, with its {@link FilmPainter}: how both come up, and how they go when one of them is stuck. */
public final class DrawingThread {
    private static final String TAG = "DrawingThread";
    private static final long LAST_MS = 300, LATE_MS = 2500, WOKEN_MS = 1000, SLOW_MS = 80, SAY_SLOW_MS = 3000;

    private final HandlerThread thread;
    private final Handler gl;
    private final AtomicBoolean asked = new AtomicBoolean();
    @Nullable private volatile FilmPainter painter;
    private volatile boolean over;
    private long slowSaid;

    public DrawingThread(@NonNull String name) {
        thread = new HandlerThread(name);
        thread.start();
        gl = new Handler(thread.getLooper());
    }

    /**
     * Waits until the painter is ready. One that is ready too late lets go of itself again.
     *
     * @param setUp what is needed after the painter's own beginning, on the drawing thread
     * @throws IllegalStateException when this phone cannot, or takes too long
     */
    public void comeUp(@NonNull FilmPainter p, @NonNull Consumer<FilmPainter> setUp) {
        CountDownLatch up = new CountDownLatch(1);
        AtomicBoolean decided = new AtomicBoolean();
        Throwable[] trouble = new Throwable[1];
        gl.post(() -> {
            try {
                if (EngineWait.lateForTestMs > 0) SystemClock.sleep(EngineWait.lateForTestMs);
                p.initializeEGL();
                setUp.accept(p);
            } catch (RuntimeException | Error e) {
                trouble[0] = e;
            }
            if (!decided.compareAndSet(false, true)) p.release();
            up.countDown();
        });
        long wait = Looper.myLooper() == Looper.getMainLooper() ? Math.min(EngineWait.ON_MAIN_MS, EngineWait.ms) : EngineWait.ms;
        long until = SystemClock.elapsedRealtime() + wait;
        boolean ready = false, broken = false;
        while (!ready && !over && SystemClock.elapsedRealtime() < until) {
            try {
                ready = up.await(50, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                broken = true;
            }
        }
        if (broken) Thread.currentThread().interrupt();
        if (!ready && decided.compareAndSet(false, true)) throw new IllegalStateException("The drawing part did not come up in " + wait + " ms");
        if (trouble[0] != null) {
            p.release();
            throw new IllegalStateException("The drawing part did not come up", trouble[0]);
        }
        painter = p;
    }

    /** Null until it is ready, and after the end. */
    @Nullable public FilmPainter painter() { return painter; }

    @NonNull public Handler handler() { return gl; }

    /** On the drawing thread. False when that has ended. */
    public boolean post(@NonNull Runnable r) { return !over && gl.post(r); }

    /** On the drawing thread, while there is a painter; a failure is only noted. */
    public boolean with(@NonNull Consumer<FilmPainter> does) {
        return post(() -> {
            FilmPainter p = painter;
            if (p == null || over) return;
            try {
                does.accept(p);
            } catch (RuntimeException e) {
                FLog.w(TAG, "drawing", e);
            }
        });
    }

    /** A picture is to be drawn. Pictures that come while one is still waited for are drawn with it. */
    public void draw(@NonNull Consumer<FilmPainter> does) {
        if (!asked.compareAndSet(false, true)) return;
        boolean will = post(() -> {
            asked.set(false);
            FilmPainter p = painter;
            if (p == null || over) return;
            long since = SystemClock.elapsedRealtime();
            try {
                does.accept(p);
            } catch (RuntimeException e) {
                FLog.e(TAG, "A picture could not be drawn", e);
            }
            if (EngineWait.slowForTestMs > 0) SystemClock.sleep(EngineWait.slowForTestMs);
            long now = SystemClock.elapsedRealtime();
            if (now - since > SLOW_MS && now - slowSaid > SAY_SLOW_MS) {
                slowSaid = now;
                FLog.w(TAG, "a picture took " + (now - since) + " ms");
            }
        });
        if (!will) asked.set(false);
    }

    // ---- the end

    /** Whoever waits for {@link #comeUp} waits no longer, and nothing more is drawn. */
    public void enough() { over = true; }

    /** The picture in hand is still drawn; after it nothing is. */
    public void stop() {
        over = true;
        FilmPainter p = painter;
        gl.removeCallbacksAndMessages(null);
        if (p != null) gl.post(() -> {
            try {
                p.releasePreviewEGL();      // the page may be closing
                p.letGoOfThread();
            } catch (RuntimeException e) {
                FLog.w(TAG, "The drawing thread would not let go", e);
            }
        });
        thread.quitSafely();
        ended(LAST_MS);
    }

    /**
     * After {@link #stop}, when the film is closed. An encoder that takes no more pictures keeps the thread waiting on it for
     * ever, and the painter cannot be let go of meanwhile: letting go of the encoder first wakes it.
     */
    public void free(@Nullable PictureMaker pictures) {
        FilmPainter p = painter;
        painter = null;
        boolean ended = ended(LATE_MS);
        if (!ended) {
            FLog.w(TAG, "The drawing thread is stuck: its encoder goes first");
            if (pictures != null) pictures.release();
            ended = ended(WOKEN_MS);
        }
        if (p != null) {
            if (ended) p.release();
            else new Thread(p::release, "LatePainter").start();     // whoever stops a take does not wait for ever
        }
        if (pictures != null) pictures.release();
    }

    private boolean ended(long ms) {
        try {
            thread.join(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return !thread.isAlive();
    }
}
