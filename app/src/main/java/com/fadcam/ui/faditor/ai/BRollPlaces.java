package com.fadcam.ui.faditor.ai;

import java.io.File;

/**
 * SH1-d: where Joybot's B-roll bucket reads and writes, by whether the build may use the public Pictures folder by
 * path (side-load builds with all-files access) or not (the Play build). Pure: {@code run-brollplaces.sh}.
 */
public final class BRollPlaces {
    private BRollPlaces() {}

    /** The tag sidecar: beside the assets when the folder is open (as always), else the app's own storage. */
    public static File tagFile(boolean publicOpen, File assetsDir, File appFiles) {
        return publicOpen ? new File(assetsDir, ".broll_tags.json") : new File(appFiles, "broll_tags.json");
    }

    /** Whether the Joy Creator folder's pictures and videos join the bucket (one folder walk: never on the main thread). */
    public static boolean addJoyFolder(boolean publicOpen, boolean onMainThread) {
        return !publicOpen && !onMainThread;
    }
}
