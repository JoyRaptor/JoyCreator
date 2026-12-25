package com.fadcam.vislab.studio;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.waveform.PcmSidecar;
import com.fadcam.vislab.audio.HitCounts;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A source's {@link HitCounts}, found once on a background thread and kept for the session. Hearing
 * a whole song takes seconds: until they are in, a look counts as it plays.
 */
final class SoundHits {

    private static final String TAG = "VisStudio";
    private static final int FFT = 2048;
    private static final double STEP = 1.0 / 60.0;
    private static final int KEEP = 8;

    private static final Map<String, HitCounts> known = new LinkedHashMap<>(8, 0.75f, true);
    /** Asked for once a session. Still here without counts = they are coming, or never will. */
    private static final Set<String> asked = new HashSet<>();
    private static final Set<String> failed = new HashSet<>();
    private static final Map<String, java.util.List<Runnable>> waiting = new java.util.HashMap<>();
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vislab-sound-hits");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private SoundHits() {}

    /** The counts of {@code uri}'s sound, or null while they are being found. */
    @Nullable
    static HitCounts of(@NonNull Context c, @NonNull Uri uri) {
        String key = uri.toString();
        synchronized (known) {
            HitCounts h = known.get(key);
            if (h != null || !asked.add(key)) return h;
        }
        Context app = c.getApplicationContext();
        worker.execute(() -> find(app, uri, key));
        return null;
    }

    /** Waits for {@code uri}'s counts (the export's warm-up), up to {@code ms}. */
    static void await(@NonNull Context c, @NonNull Uri uri, long ms) {
        if (!PcmSidecar.isBaked(c, uri)) return;   // no sound copy: nothing to count
        long until = SystemClock.uptimeMillis() + ms;
        while (of(c, uri) == null && SystemClock.uptimeMillis() < until) {
            synchronized (known) {
                if (failed.contains(uri.toString())) return;
            }
            SystemClock.sleep(50);
        }
    }

    static boolean ready(@NonNull Uri uri) {
        synchronized (known) {
            return known.containsKey(uri.toString());
        }
    }

    private static void find(@NonNull Context app, @NonNull Uri uri, @NonNull String key) {
        HitCounts h = null;
        try {
            PcmSidecar.Handle pcm = PcmSidecar.open(app, uri);
            if (pcm != null) {
                long t0 = SystemClock.uptimeMillis();
                h = HitCounts.scan(pcm::frameAt, pcm.frames, PcmSidecar.RATE, FFT, STEP, () -> false);
                com.fadcam.FLog.d("StudioEars", "heard " + pcm.durationMs() + " ms in "
                        + (SystemClock.uptimeMillis() - t0) + " ms");
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not count the beats of " + uri, e);
        }
        java.util.List<Runnable> told;
        synchronized (known) {
            told = waiting.remove(key);
            if (h == null) {
                failed.add(key);
                return;
            }
            asked.remove(key);
            known.put(key, h);
            while (known.size() > KEEP) {
                java.util.Iterator<String> i = known.keySet().iterator();
                i.next();
                i.remove();
            }
        }
        if (told != null) for (Runnable r : told) r.run();
    }

    /** {@code r} once (any thread), when counts that {@link #of} did not have yet are in. */
    static void whenKnown(@NonNull Uri uri, @NonNull Runnable r) {
        synchronized (known) {
            if (!known.containsKey(uri.toString())) {
                waiting.computeIfAbsent(uri.toString(), k -> new java.util.ArrayList<>()).add(r);
                return;
            }
        }
        r.run();
    }
}
