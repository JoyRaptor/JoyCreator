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
    /** A Library card waits longer: a heavy look's first drawing on a slow device took over 5 s, and the card stayed empty. */
    private static final long CARD_GIVE_UP_MS = 20000;
    /** The look as made: React, Bright, Size, Speed at 1, Colour at 0 (VisLabKeys' defaults). */
    private static final VisControls AS_MADE = new VisControls(1f, 1f, 0f, 1f, 1f);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    private static final class Job {
        final String json, cacheKey;
        final ImageView into;
        final int w, h;
        /** Not null: a Library card, whose still is also kept in the app's cache; run once the picture is in. */
        final Runnable shown;
        Job(String json, String cacheKey, ImageView into, int w, int h, Runnable shown) {
            this.json = json; this.cacheKey = cacheKey; this.into = into; this.w = w; this.h = h; this.shown = shown;
        }

        void put(Bitmap b) {
            into.setImageBitmap(b);
            if (shown != null) shown.run();
        }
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
        QUEUE.add(new Job(json, cacheKey, into, w, h, null));
        next(c.getApplicationContext());
    }

    /** The Library's cards (LF-b) are taller than a strip's, all one size so a look is drawn once for every grid. */
    private static final int KEPT_W = 320, KEPT_H = 240;

    /** As {@link #show}, for a Library card: the still is looked for in the app's cache first and kept there once drawn. */
    public static void showKept(@NonNull Context c, @NonNull String json, @NonNull ImageView into, @NonNull Runnable shown) {
        final Context app = c.getApplicationContext();
        final String cacheKey = KEPT_W + "x" + KEPT_H + "|" + json.hashCode() + "|" + json.length();
        final Job job = new Job(json, cacheKey, into, KEPT_W, KEPT_H, shown);
        WANTS.put(into, cacheKey);
        Bitmap have = CACHE.get(cacheKey);
        if (have != null) { job.put(have); return; }
        LookStillFiles.IO.execute(() -> {
            Bitmap kept = LookStillFiles.read(app, json, KEPT_W, KEPT_H);
            MAIN.post(() -> {
                if (kept != null) CACHE.put(cacheKey, kept);
                if (!cacheKey.equals(WANTS.get(into))) return;
                if (kept != null) { job.put(kept); return; }
                QUEUE.add(job);
                next(app);
            });
        });
    }

    /** {@code into} shows something else now: a still on its way to it is not put there. */
    public static void forget(@NonNull ImageView into) {
        WANTS.remove(into);
    }

    /**
     * A card's look on black, as its room shows it. Glow is light with hardly any cover of its own, and a picture
     * file cannot hold that: read back from the cache, the same look came out duller than when it was drawn.
     */
    private static Bitmap onBlack(@NonNull Bitmap b) {
        Bitmap out = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(out);
        c.drawColor(android.graphics.Color.BLACK);
        c.drawBitmap(b, 0, 0, null);
        return out;
    }

    private static void next(@NonNull Context app) {
        if (busy != null) return;
        Job j;
        while ((j = QUEUE.poll()) != null) {
            if (j.cacheKey.equals(WANTS.get(j.into)) && j.into.getParent() != null) break;   // still wanted, still on a card
        }
        if (j == null) return;
        if (CACHE.get(j.cacheKey) != null) {                                   // two cards with the same look
            j.put(CACHE.get(j.cacheKey));
            next(app);
            return;
        }
        busy = j;
        final Job job = j;
        final int w = j.w, h = j.h;
        final long giveUp = j.shown != null ? CARD_GIVE_UP_MS : GIVE_UP_MS;
        final com.fadcam.vislab.studio.StudioWords words = j.shown != null
                && com.fadcam.vislab.studio.StudioWords.lookNeedsSongWords(j.json) ? com.fadcam.vislab.studio.StudioWords.sample(app) : null;
        final int mine = ++ticket;
        StudioVis vis = StudioVis.get(app);
        Runnable done = () -> {
            if (busy != job || mine != ticket) return;
            Bitmap got = vis.cannotDraw(KEY, job.json) ? null
                    : vis.previewFrame(KEY, job.json, null, AT_MS, AT_MS, w, h, AS_MADE, words, null);
            com.fadcam.FLog.i("LookStripPictures", "still " + job.cacheKey + ": "
                    + (got == null ? "no picture" : got.isRecycled() ? "recycled" : "drawn " + got.getWidth() + "x" + got.getHeight()));
            if (got != null && !got.isRecycled()) {
                Bitmap copy = job.shown != null ? onBlack(got) : got.copy(Bitmap.Config.ARGB_8888, false);           // StudioVis owns its picture: keep a copy
                if (copy != null) {
                    CACHE.put(job.cacheKey, copy);
                    if (job.cacheKey.equals(WANTS.get(job.into))) job.put(copy);
                    if (job.shown != null) LookStillFiles.IO.execute(() -> LookStillFiles.write(app, job.json, w, h, copy));
                }
            }
            busy = null;
            next(app);
        };
        if (vis.cannotDraw(KEY, job.json)) {                                   // VisLab already knows it cannot draw this one
            com.fadcam.FLog.i("LookStripPictures", "still " + job.cacheKey + ": cannot draw");
            busy = null;
            next(app);
            return;
        }
        // What this first call returns is the previous look's still (the newest for the key): only the answer after done counts.
        vis.previewFrame(KEY, job.json, null, AT_MS, AT_MS, w, h, AS_MADE, words, done);
        MAIN.postDelayed(() -> {                                               // a look that never answers keeps its swatch
            if (busy == job && mine == ticket) {
                com.fadcam.FLog.i("LookStripPictures", "still " + job.cacheKey + ": no answer in " + giveUp + " ms");
                busy = null; next(app);
            }
        }, giveUp);
    }
}
