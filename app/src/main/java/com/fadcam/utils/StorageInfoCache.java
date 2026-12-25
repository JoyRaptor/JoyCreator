package com.fadcam.utils;

import android.content.Context;
import android.content.UriPermission;
import android.net.Uri;
import android.os.Environment;
import android.os.StatFs;
import android.provider.DocumentsContract;

import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.joyfolder.StorageIds;

import java.io.File;

/** How much room is left where takes are kept: the phone's storage, or the card a chosen folder lies on. Kept for half a minute. */
public final class StorageInfoCache {
    private static final long KEPT_MS = 30_000;
    private static final double GB = 1 << 30;

    private static StorageInfo last;
    private static long lastAt;

    public static final class StorageInfo {
        public final long availableBytes, totalBytes;
        public final boolean usingCustomStorage, customIsOnPrimary;

        StorageInfo(StatFs disk, boolean usingCustomStorage, boolean customIsOnPrimary) {
            availableBytes = disk.getAvailableBytes();
            totalBytes = disk.getTotalBytes();
            this.usingCustomStorage = usingCustomStorage;
            this.customIsOnPrimary = customIsOnPrimary;
        }

        public double getTotalGB() { return totalBytes / GB; }
    }

    private StorageInfoCache() { }

    /** The films go somewhere else from now on: what was read is of the old place. */
    public static synchronized void clearCache() { last = null; }

    /** What was found less than half a minute ago, or null. */
    @Nullable public static synchronized StorageInfo getCachedStorageInfo() {
        return last != null && System.currentTimeMillis() - lastAt < KEPT_MS ? last : null;
    }

    /** Asks the phone; not on the main thread. */
    public static StorageInfo calculateAndCacheStorageInfo(Context c, SharedPreferencesManager prefs) {
        String chosen = SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(prefs.getStorageMode()) ? prefs.getCustomStorageUri() : null;
        File phone = Environment.getExternalStorageDirectory();
        StatFs disk = new StatFs(phone.getPath());
        boolean onPhone = true;
        if (chosen != null) {
            try {
                Uri tree = Uri.parse(chosen);
                String id = StorageIds.plain(DocumentsContract.getTreeDocumentId(tree));
                onPhone = onPhone(id, phone);
                File dir = mayWrite(c, tree) ? folder(c, id, phone) : null;
                if (dir != null && dir.exists()) disk = new StatFs(dir.getPath());
            } catch (RuntimeException e) {
                FLog.w("StorageInfoCache", "The chosen folder did not say how much room it has", e);
            }
        }
        StorageInfo now = new StorageInfo(disk, chosen != null, onPhone);
        synchronized (StorageInfoCache.class) {
            last = now;
            lastAt = System.currentTimeMillis();
        }
        return now;
    }

    /** A folder's id is "primary:Films" on the phone, "1A2B-3C4D:Films" on a card, "raw:/storage/..." for a bare path. */
    private static boolean onPhone(@Nullable String id, File phone) {
        int cut = id == null ? -1 : id.indexOf(':');
        if (cut < 0) return true;
        return id.startsWith("raw:") ? id.startsWith(phone.getAbsolutePath(), 4) : "primary".equalsIgnoreCase(id.substring(0, cut));
    }

    @Nullable private static File folder(Context c, @Nullable String id, File phone) {
        int cut = id == null ? -1 : id.indexOf(':');
        if (cut < 0) return null;
        String volume = id.substring(0, cut), rest = id.substring(cut + 1);
        if ("primary".equalsIgnoreCase(volume)) return new File(phone, rest);
        File card = new File("/storage", volume);
        for (File own : c.getExternalFilesDirs(null)) {        // a card the app has a folder on is one it may look at
            if (own != null && own.getPath().startsWith(card.getPath() + "/")) return new File(card, rest);
        }
        return null;
    }

    private static boolean mayWrite(Context c, Uri tree) {
        for (UriPermission p : c.getContentResolver().getPersistedUriPermissions()) if (p.isWritePermission() && p.getUri().equals(tree)) return true;
        return false;
    }
}
