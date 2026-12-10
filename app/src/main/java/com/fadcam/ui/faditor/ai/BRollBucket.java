package com.fadcam.ui.faditor.ai;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Manages a shared "B-roll bucket" — a folder of images and videos that
 * any project (or the AI) can pull from for overlays, b-roll inserts, etc.
 *
 * <p>The bucket defaults to {@code Pictures/FadCam/assets/} on external
 * storage, but can be set per-project or globally via a SAF URI.</p>
 */
public class BRollBucket {

    private static final String TAG = "BRollBucket";
    private static final String PREF_ASSETS_URI = "broll_assets_uri";

    @NonNull private final Context context;

    public BRollBucket(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * SH1-d: whether this build may read and write the public Pictures folder by path. The Play build has no
     * all-files access: there Android shows the app only files it made itself in Pictures and refuses non-picture
     * files (the tag sidecar, fonts) outright. Then the bucket also takes the Joy Creator folder's pictures and
     * videos, and keeps its tags in the app's own storage.
     */
    public static boolean publicFolderOpen() {
        return android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R
                || android.os.Environment.isExternalStorageManager();
    }

    /**
     * Get the default assets directory (file-based; without all-files access only the app's own files show).
     */
    @NonNull
    public File getDefaultAssetsDir() {
        // Pictures/Joy Creator/assets (SHELL-44). FadCam's Pictures/FadCam/assets stays in use where it already
        // exists, so nobody's assets, fonts or tags disappear; the side-load build's one-time move brings it over.
        File pictures = android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_PICTURES);
        File legacy = new File(pictures, com.fadcam.Constants.RECORDING_DIRECTORY + "/assets");
        File dir = new File(pictures, com.fadcam.Constants.PUBLIC_FOLDER_NAME + "/assets");
        if (!dir.exists() && legacy.isDirectory()) return legacy;
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /**
     * Set a custom assets folder URI (SAF or file://).
     */
    public void setAssetsUri(@Nullable String uri) {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(context);
        if (uri == null || uri.isEmpty()) {
            prefs.sharedPreferences.edit().remove(PREF_ASSETS_URI).apply();
        } else {
            prefs.sharedPreferences.edit().putString(PREF_ASSETS_URI, uri).apply();
        }
    }

    @Nullable
    public String getAssetsUri() {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(context);
        return prefs.sharedPreferences.getString(PREF_ASSETS_URI, null);
    }

    /**
     * List all image/video/font files in the assets bucket.
     * Scans the default file directory AND a custom SAF tree URI if set.
     */
    @NonNull
    public List<AssetEntry> listAssets() {
        List<AssetEntry> result = new ArrayList<>();

        // Scan default directory
        File dir = getDefaultAssetsDir();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile()) {
                    addIfAsset(result, f.getName(), Uri.fromFile(f).toString(),
                            f.length(), f.getName().toLowerCase());
                }
            }
        }

        // Scan fonts subdirectory
        File fontsDir = getDefaultFontsDir();
        File[] fontFiles = fontsDir.listFiles();
        if (fontFiles != null) {
            for (File f : fontFiles) {
                if (f.isFile()) {
                    addIfAsset(result, f.getName(), Uri.fromFile(f).toString(),
                            f.length(), f.getName().toLowerCase());
                }
            }
        }

        // Without all-files access (the Play build) the pictures and videos in the Joy Creator folder are the bucket
        // (SH1-d). One walk of the folder, so only off the main thread; a count asked on the main thread skips it.
        if (BRollPlaces.addJoyFolder(publicFolderOpen(), android.os.Looper.myLooper() == android.os.Looper.getMainLooper())) {
            java.util.Set<String> have = new java.util.HashSet<>();
            for (AssetEntry a : result) have.add(a.name);
            try {
                for (com.fadcam.ui.library.LibraryMediaScan.Media m : com.fadcam.ui.library.LibraryMediaScan.read(context)) {
                    if (have.add(m.name)) addIfAsset(result, m.name, m.uri, m.size, m.name.toLowerCase());
                }
            } catch (RuntimeException e) {
                FLog.w(TAG, "Joy Creator folder unreadable for b-roll", e);
            }
        }

        // Scan custom SAF tree URI if set
        String customUri = getAssetsUri();
        if (customUri != null && !customUri.isEmpty() && customUri.startsWith("file://")) {
            File customDir = new File(Uri.parse(customUri).getPath());
            if (customDir.exists() && customDir.isDirectory()) {
                scanDirectoryRecursive(result, customDir, 3);
            }
        }

        return result;
    }

    private void scanDirectoryRecursive(List<AssetEntry> result, File dir, int maxDepth) {
        if (maxDepth <= 0) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile()) {
                addIfAsset(result, f.getName(), Uri.fromFile(f).toString(),
                        f.length(), f.getName().toLowerCase());
            } else if (f.isDirectory()) {
                scanDirectoryRecursive(result, f, maxDepth - 1);
            }
        }
    }

    private void addIfAsset(List<AssetEntry> result, String name, String uri,
                            long size, String lower) {
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".webp") || lower.endsWith(".mp4")
                || lower.endsWith(".mov") || lower.endsWith(".gif")
                || lower.endsWith(".ttf") || lower.endsWith(".otf")) {
            boolean isVideo = lower.endsWith(".mp4") || lower.endsWith(".mov");
            boolean isFont = lower.endsWith(".ttf") || lower.endsWith(".otf");
            String type = isVideo ? "video" : (isFont ? "font" : "image");
            result.add(new AssetEntry(name, uri, size, isVideo, isFont, type));
        }
    }

    @NonNull
    public File getDefaultFontsDir() {
        File dir = new File(getDefaultAssetsDir(), "fonts");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** Get a text listing of assets for the AI system prompt (with vision tags when cached). */
    @NonNull
    public String getAssetsSummary() {
        List<AssetEntry> assets = listAssets();
        if (assets.isEmpty()) {
            return publicFolderOpen()
                    ? "No B-roll assets found. Place images/videos in " + getDefaultAssetsDir().getAbsolutePath()
                    : "No B-roll assets found. Put pictures or videos in your Joy Creator folder.";
        }
        org.json.JSONObject tagIndex = loadTagIndex();
        StringBuilder sb = new StringBuilder();
        sb.append("B-roll bucket (").append(assets.size()).append(" assets in ")
                .append(getDefaultAssetsDir().getName()).append("/):\n");
        for (AssetEntry a : assets) {
            sb.append("  ").append(a.name)
                    .append(" (").append(a.isVideo ? "video" : "image")
                    .append(", ").append(a.sizeBytes / 1024).append("KB)");
            String tags = tagsSummaryFor(tagIndex, a);
            if (tags != null) sb.append(" — ").append(tags);
            sb.append('\n');
        }
        return sb.toString();
    }

    // ── B-roll Phase 3: vision tag index (sidecar JSON in the bucket dir) ──

    /** The persisted vision-tag sidecar: filename → {tags, description, sizeBytes, taggedAtMs}. */
    @NonNull
    public File getTagIndexFile() {
        // without all-files access Android refuses a .json in Pictures: the app's own storage instead (SH1-d)
        boolean open = publicFolderOpen();
        return BRollPlaces.tagFile(open, open ? getDefaultAssetsDir() : null, context.getFilesDir());
    }

    /** Load the tag index (empty object when missing/corrupt — tagging just starts fresh). */
    @NonNull
    public org.json.JSONObject loadTagIndex() {
        try {
            File f = getTagIndexFile();
            if (f.exists()) {
                byte[] raw = new byte[(int) Math.min(f.length(), 2_000_000L)];
                try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                    int n = in.read(raw);
                    if (n > 0) {
                        return new org.json.JSONObject(
                                new String(raw, 0, n, java.nio.charset.StandardCharsets.UTF_8));
                    }
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "loadTagIndex failed — starting a fresh index", e);
        }
        return new org.json.JSONObject();
    }

    public void saveTagIndex(@NonNull org.json.JSONObject index) {
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(getTagIndexFile())) {
            out.write(index.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            FLog.w(TAG, "saveTagIndex failed", e);
        }
    }

    /**
     * One-line "tags: …; desc" summary for an asset, or null when untagged / stale
     * (file size changed since tagging = the file was replaced under the same name).
     */
    @Nullable
    public String tagsSummaryFor(@NonNull org.json.JSONObject index, @NonNull AssetEntry a) {
        org.json.JSONObject e = index.optJSONObject(a.name);
        if (e == null) return null;
        if (e.optLong("sizeBytes", -1) != a.sizeBytes) return null;
        String tags = e.optString("tags", "");
        String desc = e.optString("description", "");
        if (tags.isEmpty() && desc.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        if (!tags.isEmpty()) sb.append("tags: ").append(tags);
        if (!desc.isEmpty()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(desc);
        }
        return sb.toString();
    }

    /** One asset in the bucket. */
    public static class AssetEntry {
        @NonNull public final String name;
        @NonNull public final String uri;
        public final long sizeBytes;
        public final boolean isVideo;
        public final boolean isFont;
        @NonNull public final String type;

        public AssetEntry(@NonNull String name, @NonNull String uri,
                          long sizeBytes, boolean isVideo) {
            this(name, uri, sizeBytes, isVideo, false, isVideo ? "video" : "image");
        }

        public AssetEntry(@NonNull String name, @NonNull String uri,
                          long sizeBytes, boolean isVideo, boolean isFont,
                          @NonNull String type) {
            this.name = name;
            this.uri = uri;
            this.sizeBytes = sizeBytes;
            this.isVideo = isVideo;
            this.isFont = isFont;
            this.type = type;
        }
    }
}
