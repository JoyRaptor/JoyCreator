package com.fadcam.vislab.room;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.studio.StudioVis;
import com.fadcam.vislab.studio.VisControls;

import java.util.ArrayDeque;
import java.util.WeakHashMap;

/**
 * PRV-a (owner rule 11-20, "a tiny preview of the part"): each card on VisLab's look strip shows a still of the look itself,
 * not only its colour stops. The stills are drawn one at a time through ONE StudioVis preview key, so the strip never holds
 * a renderer per look (44 looks would be 44 GL renderers on the Note 9); each finished still is copied into a small cache keyed
 * by the look's text, so a rebuilt strip or an unchanged look is not drawn again. A look that does not answer within a few
 * seconds is skipped and keeps its colour swatch. Main thread only.
 */
public final class LookStripPictures {

    private static final String KEY = StudioVis.previewKey("lookstrip");     // "preview:": StudioVis forgets it with the other previews
    private static final long AT_MS = 2400;                                   // far enough in that particles and trails have arrived
    private static final long GIVE_UP_MS = 5000;
    /** The look as made: React, Bright, Size, Speed at 1, Colour at 0 (VisLabKeys' defaults). */
    private static final VisControls AS_MADE = new VisControls(1f, 1f, 0f, 1f, 1f);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    private static final class Job {
        final String json, cacheKey;
        final ImageView into;
        Job(String json, String cacheKey, ImageView into) { this.json = json; this.cacheKey = cacheKey; this.into = into; }
    }

    private static final ArrayDeque<Job> QUEUE = new ArrayDeque<>();
    /** The still each view is waiting for: a strip rebuilt meanwhile re-points its views, and an old answer is not shown. */
    private static final WeakHashMap<ImageView, String> WANTS = new WeakHashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Job busy;
    private static int ticket;

    private LookStripPictures() {}

    /** Show {@code look}'s still in {@code into} now if it is cached, else queue it. */
    static void show(@NonNull Context c, @NonNull VisScene look, @NonNull ImageView into, int w, int h) {
        show(c, look.toJson(), into, w, h);
    }

    /** As above, for a look's file text (DOC-1m: Studio's document background row shows the same stills). */
    public static void show(@NonNull Context c, @NonNull String json, @NonNull ImageView into, int w, int h) {
        String cacheKey = w + "x" + h + "|" + json.hashCode() + "|" + json.length();
        WANTS.put(into, cacheKey);
        Bitmap have = CACHE.get(cacheKey);
        into.setImageBitmap(have);
        if (have != null) return;
        QUEUE.add(new Job(json, cacheKey, into));
        next(c.getApplicationContext(), w, h);
    }

    private static void next(@NonNull Context app, int w, int h) {
        if (busy != null) return;
        Job j;
        while ((j = QUEUE.poll()) != null) {
            if (j.cacheKey.equals(WANTS.get(j.into)) && j.into.getParent() != null) break;   // still wanted, still on a card
        }
        if (j == null) return;
        if (CACHE.get(j.cacheKey) != null) {                                   // two cards with the same look
            j.into.setImageBitmap(CACHE.get(j.cacheKey));
            next(app, w, h);
            return;
        }
        busy = j;
        final Job job = j;
        final int mine = ++ticket;
        StudioVis vis = StudioVis.get(app);
        Runnable done = () -> {
            if (busy != job || mine != ticket) return;
            Bitmap got = vis.cannotDraw(KEY, job.json) ? null
                    : vis.previewFrame(KEY, job.json, null, AT_MS, AT_MS, w, h, AS_MADE, null, null);
            com.fadcam.FLog.i("LookStripPictures", "still " + job.cacheKey + ": "
                    + (got == null ? "no picture" : got.isRecycled() ? "recycled" : "drawn " + got.getWidth() + "x" + got.getHeight()));
            if (got != null && !got.isRecycled()) {
                Bitmap copy = got.copy(Bitmap.Config.ARGB_8888, false);           // StudioVis owns its picture: keep a copy
                if (copy != null) {
                    CACHE.put(job.cacheKey, copy);
                    if (job.cacheKey.equals(WANTS.get(job.into))) job.into.setImageBitmap(copy);
                }
            }
            busy = null;
            next(app, w, h);
        };
        if (vis.cannotDraw(KEY, job.json)) {                                   // VisLab already knows it cannot draw this one
            com.fadcam.FLog.i("LookStripPictures", "still " + job.cacheKey + ": cannot draw");
            busy = null;
            next(app, w, h);
            return;
        }
        // What this first call returns is the previous look's still (the newest for the key): only the answer after done counts.
        vis.previewFrame(KEY, job.json, null, AT_MS, AT_MS, w, h, AS_MADE, null, done);
        MAIN.postDelayed(() -> {                                               // a look that never answers keeps its swatch
            if (busy == job && mine == ticket) {
                com.fadcam.FLog.i("LookStripPictures", "still " + job.cacheKey + ": no answer in " + GIVE_UP_MS + " ms");
                busy = null; next(app, w, h);
            }
        }, GIVE_UP_MS);
    }
}
