package com.fadcam.utils;

import android.content.ComponentCallbacks2;
import android.util.Log;

import java.util.function.IntSupplier;

/**
 * Gives memory back when the person switches away from the app, so the phone stays cool and quick.
 *
 * <p>Android tells the app how it is doing through {@code onTrimMemory}. When the screen is no longer
 * showing the app (TRIM_MEMORY_UI_HIDDEN), or the phone is running short while the app is up, every
 * in-memory picture cache is emptied. Nothing is lost: each cache only holds pictures that can be
 * drawn or read from disk again, and they refill on their own the next time a screen needs them.</p>
 *
 * <p>Each trim writes one line to the log ("MemoryTrim: level 20, released 37 cache units, Java heap
 * 51248 KB -> 50210 KB") so a phone check can see that it ran and what it freed. The Java heap figure is
 * what the app has in use before and after, with no forced collection.</p>
 */
public final class MemoryTrim {
    private static final String TAG = "MemoryTrim";

    private MemoryTrim() {}

    /**
     * Whether a trim level from the system is bad enough to empty the caches: the phone is running low
     * or critical while the app is shown (10 and 15), the screen no longer shows the app (20), or the
     * app is cached in the background (40 and above). The mild "moderate" ask (5) is ignored.
     */
    public static boolean shouldTrim(int level) {
        return level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW;
    }

    /** Empty every in-memory picture cache and log what was released. Returns the units released. */
    public static int trimAll(int level) {
        Runtime rt = Runtime.getRuntime();
        long before = (rt.totalMemory() - rt.freeMemory()) / 1024;
        int freed = 0;
        freed += run(com.fadcam.ui.faditor.assetbrowser.VideoThumbnailCache::trimMemory);
        freed += run(com.fadcam.ui.faditor.PartThumbs::trimMemory);
        freed += run(com.fadcam.ui.faditor.tools.FxSwatchRenderer::trimMemory);
        freed += run(com.fadcam.ui.joybot.JoybotSwitchFace::trimMemory);
        freed += run(com.fadcam.forensics.ui.view.TornEdgePathFactory::trimMemory);
        freed += run(VideoSessionCache::trimMemory);
        freed += run(com.fadcam.ui.lobby.LobbyFragment::trimMemory);
        long after = (rt.totalMemory() - rt.freeMemory()) / 1024;
        Log.i(TAG, "level " + level + ", released " + freed + " cache units, Java heap " + before + " KB -> " + after + " KB");
        return freed;
    }

    /** One guarded call so a single failing cache cannot stop the rest. */
    private static int run(IntSupplier r) {
        try {
            return r.getAsInt();
        } catch (Throwable ignored) {
            return 0; // a cache that cannot be emptied is simply left alone
        }
    }
}
