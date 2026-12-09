package com.fadcam.utils;

import android.content.ComponentCallbacks2;

/**
 * Gives memory back when the person switches away from the app, so the phone stays cool and quick.
 *
 * <p>Android tells the app how it is doing through {@code onTrimMemory}. When the screen is no longer
 * showing the app (TRIM_MEMORY_UI_HIDDEN), or the phone is running short while the app is up, every
 * in-memory picture cache is emptied. Nothing is lost: each cache only holds pictures that can be
 * drawn or read from disk again, and they refill on their own the next time a screen needs them.</p>
 */
public final class MemoryTrim {

    private MemoryTrim() {}

    /**
     * Whether a trim level from the system is bad enough to empty the caches: the phone is running low
     * or critical while the app is shown (10 and 15), the screen no longer shows the app (20), or the
     * app is cached in the background (40 and above). The mild "moderate" ask (5) is ignored.
     */
    public static boolean shouldTrim(int level) {
        return level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW;
    }

    /** Empty every in-memory picture cache. Each call is guarded so one failure cannot stop the rest. */
    public static void trimAll() {
        run(com.fadcam.ui.faditor.assetbrowser.VideoThumbnailCache::trimMemory);
        run(com.fadcam.ui.faditor.PartThumbs::trimMemory);
        run(com.fadcam.ui.faditor.tools.FxSwatchRenderer::trimMemory);
        run(com.fadcam.ui.joybot.JoybotSwitchFace::trimMemory);
        run(com.fadcam.forensics.ui.view.TornEdgePathFactory::trimMemory);
        run(VideoSessionCache::trimMemory);
        run(com.fadcam.ui.lobby.LobbyFragment::trimMemory);
    }

    private static void run(Runnable r) {
        try {
            r.run();
        } catch (Throwable ignored) {
            // a cache that cannot be emptied is simply left alone
        }
    }
}
