package com.fadcam.media;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.export.ExportNames;
import com.fadcam.utils.RecordingStoragePaths;
import com.fadcam.utils.StorageProbe;

import java.io.File;
import java.io.FileDescriptor;

/**
 * The file a take goes into: in the person's own folder when one is chosen, else inside the app. A folder that cannot be
 * reached never stops a take: it is kept inside the app and the person is told.
 */
public final class TakePlace {
    private static final String TAG = "TakePlace", ENDING = "." + Constants.RECORDING_FILE_EXTENSION;

    /** Inside the app; null in the person's folder. */
    @Nullable public final File file;
    /** In the person's folder; null inside the app. */
    @Nullable public final Uri uri;
    @NonNull public final String name;
    @Nullable private ParcelFileDescriptor open;

    private TakePlace(@Nullable File file, @Nullable Uri uri, @NonNull String name, @Nullable ParcelFileDescriptor open) {
        this.file = file;
        this.uri = uri;
        this.name = name;
        this.open = open;
    }

    /** Null when there is nowhere at all. */
    @Nullable public static TakePlace camera(@NonNull Context c, @NonNull RecordingStoragePaths.JoyKind kind,
            @NonNull RecordingStoragePaths.CameraSource from) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        if (SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(p.getStorageMode())) {
            TakePlace out = picked(c, p.getCustomStorageUri(), kind, from);
            if (out != null) return out;
            RecorderSays.warn(c, R.string.record_folder_unreachable_kept_inside);
        }
        File dir = RecordingStoragePaths.getInternalCameraSourceDir(c, from, true);
        if (dir == null) return null;
        File f = ExportNames.freeFile(dir, RecordingStoragePaths.recordingName(c, null, kind, 0, ENDING));
        return new TakePlace(f, null, f.getName(), null);
    }

    @Nullable private static TakePlace picked(Context c, @Nullable String tree, RecordingStoragePaths.JoyKind kind,
            RecordingStoragePaths.CameraSource from) {
        if (tree == null || tree.isEmpty()) return null;
        DocumentFile made = null;
        try {
            DocumentFile dir = RecordingStoragePaths.getSafCameraSourceDir(c, tree, from, true);
            if (dir == null || !dir.exists() || !dir.canWrite()) return null;
            String name = RecordingStoragePaths.recordingName(c, tree, kind, 0, ENDING);
            made = dir.createFile("video/mp4", name);
            ParcelFileDescriptor fd = made == null ? null : c.getContentResolver().openFileDescriptor(made.getUri(), "w");
            if (fd != null) return new TakePlace(null, made.getUri(), name, fd);
        } catch (Exception e) {
            FLog.e(TAG, "the chosen folder cannot be written to", e);
        }
        try {
            if (made != null) made.delete();        // nothing was ever in it
        } catch (Exception e) {
            FLog.w(TAG, "an empty file stays in the chosen folder", e);
        }
        return null;
    }

    @Nullable public String path() { return file == null ? null : file.getAbsolutePath(); }

    @Nullable public FileDescriptor descriptor() { return open == null ? null : open.getFileDescriptor(); }

    /** How the rest of the app finds it. */
    @NonNull public Uri link() { return file != null ? Uri.fromFile(file) : uri; }

    /** Room left where it is; -1 when nobody can say. */
    public long free() {
        ParcelFileDescriptor fd = open;
        return fd != null ? StorageProbe.freeBytes(fd.getFileDescriptor()) : file != null ? StorageProbe.freeBytes(file) : -1;
    }

    /** The film is whole. */
    public void close() {
        ParcelFileDescriptor fd = open;
        open = null;
        try {
            if (fd != null) fd.close();
        } catch (Exception e) {
            FLog.e(TAG, "the film's file did not close", e);
        }
    }

    /** For a take that never began: the file goes again, but only an empty one. */
    public void giveUp(@NonNull Context c) {
        close();
        try {
            if (file != null && file.exists() && file.length() == 0 && !file.delete()) FLog.w(TAG, "an empty file stays");
            DocumentFile d = uri == null ? null : DocumentFile.fromSingleUri(c, uri);
            if (d != null && d.exists() && d.length() == 0) d.delete();
        } catch (Exception e) {
            FLog.w(TAG, "an empty file stays", e);
        }
    }
}
