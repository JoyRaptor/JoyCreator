package com.fadcam.ui.faditor.util;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;

import com.fadcam.FLog;

/**
 * Where the time of one Studio opening goes, on the main thread: one log line (tag OpeningClock) with the ms of each step,
 * the first frame, and the longest time the main thread then kept a finger waiting in the next 3 s. "Skipped N frames" does
 * not see an opening: nothing is asking for frames yet (it blamed the app's start for STU-1r, 12-22).
 */
public final class OpeningClock {
    private static final long WATCH_MS = 3000, BEAT_MS = 16;
    private final long t0 = SystemClock.uptimeMillis();
    private long last = t0;
    private final StringBuilder steps = new StringBuilder();

    /** The step that just ended. */
    public void mark(@NonNull String step) {
        long now = SystemClock.uptimeMillis();
        steps.append(step).append(' ').append(now - last).append(", ");
        last = now;
    }

    public void reportAfterFirstFrame(@NonNull View decor) {
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                mark("to first frame");
                watch(SystemClock.uptimeMillis());
                return true;
            }
        });
    }

    private void watch(long shown) {
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            long before = shown, worst, worstAt;
            @Override public void run() {
                long now = SystemClock.uptimeMillis();
                if (now - before > worst) { worst = now - before; worstAt = before - shown; }
                before = now;
                if (now - shown < WATCH_MS) h.postDelayed(this, BEAT_MS);
                else FLog.i("OpeningClock", "opening ms: " + steps + "in all " + (shown - t0) + "; then the longest wait "
                        + worst + " ms, " + worstAt + " ms after the first frame");
            }
        });
    }
}
