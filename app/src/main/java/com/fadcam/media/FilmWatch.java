package com.fadcam.media;

import android.os.Handler;

import androidx.annotation.NonNull;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Looks after a take's first seconds: when it has recorded for a while (pauses not counted) and no picture has reached
 * the file, it says so once, on the handler's thread. Without it such a take ran on with its timer and kept nothing.
 */
public final class FilmWatch {
    /** A first take is given this long; one that was already started again gets longer, for a phone that is only slow. */
    public static final int FIRST_S = 8, AGAIN_S = 15;

    /** Tests only: this many takes from now on get no picture into their file. */
    public static final AtomicInteger filmlessForTest = new AtomicInteger();

    /** Tests only: whether the take that begins now is one of them. */
    public static boolean filmless() {
        return filmlessForTest.get() > 0 && filmlessForTest.getAndDecrement() > 0;
    }

    public interface Pictures { long written(); }

    public interface Recording { boolean on(); }

    private final Handler handler;
    private Runnable tick;

    public FilmWatch(@NonNull Handler handler) { this.handler = handler; }

    public synchronized void start(int seconds, @NonNull Pictures pictures, @NonNull Recording recording, @NonNull Runnable none) {
        cancel();
        tick = new Runnable() {
            private int waited;

            @Override public void run() {
                synchronized (FilmWatch.this) {
                    if (tick != this || pictures.written() > 0) return;
                    if (!recording.on() || ++waited < seconds) {
                        handler.postDelayed(this, 1000);
                        return;
                    }
                    tick = null;
                }
                none.run();
            }
        };
        handler.postDelayed(tick, 1000);
    }

    public synchronized void cancel() {
        if (tick != null) handler.removeCallbacks(tick);
        tick = null;
    }
}
