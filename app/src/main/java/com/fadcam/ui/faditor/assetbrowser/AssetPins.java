package com.fadcam.ui.faditor.assetbrowser;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * W1-P024 (owner pick 12-09, S18): favourite folders and files in Studio's media browser. Kept for the whole
 * app, not one project, so a favourite folder is there in every project. Rules in {@link PinOrder}.
 */
public final class AssetPins {
    private AssetPins() { }

    private static final String PREFS = "studio_asset_pins";
    private static final String FOLDERS = "folders";
    private static final String FILES = "files";

    @NonNull
    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @NonNull
    private static List<String> read(@NonNull Context c, @NonNull String key) {
        return PinOrder.split(prefs(c).getString(key, ""));
    }

    private static boolean toggle(@NonNull Context c, @NonNull String key, @NonNull String value) {
        List<String> now = PinOrder.toggled(read(c, key), value);
        prefs(c).edit().putString(key, PinOrder.join(now)).apply();
        return now.contains(value);
    }

    /** Pinned folders (tree addresses), in the order they were pinned. */
    @NonNull
    public static List<String> folders(@NonNull Context c) { return read(c, FOLDERS); }

    public static boolean isFolderPinned(@NonNull Context c, @NonNull String treeUri) {
        return folders(c).contains(treeUri);
    }

    /** Pin or unpin a folder; true when it is pinned now. */
    public static boolean toggleFolder(@NonNull Context c, @NonNull String treeUri) {
        return toggle(c, FOLDERS, treeUri);
    }

    /** Pinned files (document addresses). */
    @NonNull
    public static Set<String> files(@NonNull Context c) { return new HashSet<>(read(c, FILES)); }

    /** Pin or unpin a file; true when it is pinned now. */
    public static boolean toggleFile(@NonNull Context c, @NonNull String uri) {
        return toggle(c, FILES, uri);
    }
}
