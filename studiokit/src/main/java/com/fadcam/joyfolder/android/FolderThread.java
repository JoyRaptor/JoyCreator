package com.fadcam.joyfolder.android;

import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The one "joy-folder" thread every folder read and write shares (see {@link JoyFolderHome#io()}), with a log line
 * for every job that waited or ran longer than {@link #SLOW_MS}: which job (its class), how long it queued, how long
 * it ran. LIB-trash (12-11): a Library "Move to Trash" sat 140 s behind other folder work on the Note 9 with
 * nothing on screen, and nothing in the log said what held the thread.
 */
final class FolderThread extends ThreadPoolExecutor {

    static final String TAG = "JoyFolderThread";
    static final long SLOW_MS = 2000L;

    FolderThread() {
        super(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, "joy-folder");
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
    }

    @Override
    public void execute(@NonNull Runnable job) {
        final long queuedAt = SystemClock.elapsedRealtime();
        final String name = nameOf(job);
        super.execute(() -> {
            long start = SystemClock.elapsedRealtime();
            try {
                job.run();
            } finally {
                long waited = start - queuedAt, ran = SystemClock.elapsedRealtime() - start;
                if (waited > SLOW_MS || ran > SLOW_MS) {
                    Log.w(TAG, "slow folder job " + name + ": waited " + waited + " ms, ran " + ran + " ms, "
                            + getQueue().size() + " more queued");
                }
            }
        });
    }

    /** A lambda's class name carries the class that made it (LobbyFragment$$ExternalSyntheticLambda3). */
    @NonNull
    static String nameOf(@NonNull Runnable job) {
        String n = job.getClass().getName();
        int dot = n.lastIndexOf('.');
        return dot >= 0 ? n.substring(dot + 1) : n;
    }
}
