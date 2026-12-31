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
import com.fadcam.services.EmptyTake;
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
    @Nullable private volatile ParcelFileDescriptor open;
    @Nullable private DocumentFile folder;

    private TakePlace(@Nullable File file, @Nullable Uri uri, @NonNull String name, @Nullable ParcelFileDescriptor open) {
        this.file = file;
        this.uri = uri;
        this.name = name;
        this.open = open;
    }

    /** Null when there is nowhere at all. */
    @Nullable public static TakePlace camera(@NonNull Context c, @NonNull RecordingStoragePaths.JoyKind kind,
            @NonNull RecordingStoragePaths.CameraSource from) {
        TakePlace out = picked(c, kind, 0, "w", tree -> RecordingStoragePaths.getSafCameraSourceDir(c, tree, from, true));
        return out != null ? out : inside(c, kind, 0, RecordingStoragePaths.getInternalCameraSourceDir(c, from, true));
    }

    /**
     * For a film of one camera that may go on over several files. A take keeps to where it is, as with the screen.
     *
     * @param number 0 for the take's first file, then the number of each that follows (2, 3, ...); @param before the one it follows
     */
    @Nullable public static TakePlace camera(@NonNull Context c, @NonNull RecordingStoragePaths.JoyKind kind,
            @NonNull RecordingStoragePaths.CameraSource from, int number, @Nullable TakePlace before) {
        if (before == null || before.file == null) {
            TakePlace out = picked(c, kind, number, "w", tree -> RecordingStoragePaths.getSafCameraSourceDir(c, tree, from, true));
            if (out != null) return out;
        }
        return inside(c, kind, number, RecordingStoragePaths.getInternalCameraSourceDir(c, from, true));
    }

    /**
     * For a film of the screen. A take keeps to where it is: one that began inside the app, or had to go there, stays there.
     *
     * @param number the file of the take, from 1; @param before the one it follows, or null
     */
    @Nullable public static TakePlace screen(@NonNull Context c, int number, @Nullable TakePlace before) {
        RecordingStoragePaths.JoyKind kind = RecordingStoragePaths.JoyKind.SCREEN;
        RecordingStoragePaths.Category room = RecordingStoragePaths.Category.SCREEN;
        if (before == null || before.file == null) {        // rw: a film that lies on its side is marked so in place
            TakePlace out = picked(c, kind, number, "rw", tree -> RecordingStoragePaths.getSafCategoryDir(c, tree, room, true));
            if (out != null) return out;
        }
        return inside(c, kind, number, RecordingStoragePaths.getInternalCategoryDir(c, room, true));
    }

    /** A second film beside this one, whole when the first is; null when it cannot be made. */
    @Nullable public TakePlace beside(@NonNull Context c, @NonNull String name) {
        if (file != null) {
            File f = new File(file.getParentFile(), name);
            return new TakePlace(f, null, name, null);
        }
        return folder == null ? null : make(c, folder, name, "w");
    }

    @Nullable private static TakePlace inside(Context c, RecordingStoragePaths.JoyKind kind, int number, @Nullable File dir) {
        if (dir == null) return null;
        File f = ExportNames.freeFile(dir, RecordingStoragePaths.recordingName(c, null, kind, number, ENDING));
        return new TakePlace(f, null, f.getName(), null);
    }

    private interface Room { @Nullable DocumentFile in(String tree); }

    /** In the person's folder; null when none is chosen, or (they are told) it cannot be reached. */
    @Nullable private static TakePlace picked(Context c, RecordingStoragePaths.JoyKind kind, int number, String mode, Room room) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        if (!SharedPreferencesManager.STORAGE_MODE_CUSTOM.equals(p.getStorageMode())) return null;
        String tree = p.getCustomStorageUri();
        TakePlace out = null;
        try {
            DocumentFile dir = tree == null || tree.isEmpty() ? null : room.in(tree);
            if (dir != null && dir.exists() && dir.canWrite()) {
                out = make(c, dir, RecordingStoragePaths.recordingName(c, tree, kind, number, ENDING), mode);
            }
        } catch (RuntimeException e) {
            FLog.e(TAG, "the chosen folder cannot be reached", e);
        }
        if (out == null) RecorderSays.warn(c, R.string.record_folder_unreachable_kept_inside);
        return out;
    }

    @Nullable private static TakePlace make(Context c, DocumentFile dir, String name, String mode) {
        DocumentFile made = null;
        try {
            made = dir.createFile("video/mp4", name);
            ParcelFileDescriptor fd = made == null ? null : c.getContentResolver().openFileDescriptor(made.getUri(), mode);
            if (fd != null) {
                String given = made.getName();      // the folder numbers a name it already has
                return new TakePlace(null, made.getUri(), given == null ? name : given, fd).in(dir);
            }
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

    private TakePlace in(DocumentFile dir) {
        folder = dir;
        return this;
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

    /**
     * For a take that ran and counted not one picture. The file is read first: it goes only when there is no picture in it
     * and at most a second of sound, and in any doubt it stays.
     *
     * @return true when the file is gone
     */
    public boolean removeWithoutPictures(@NonNull Context c) {
        close();
        try {
            if (file != null && !file.exists()) return true;
            DocumentFile d = file != null || uri == null ? null : DocumentFile.fromSingleUri(c, uri);
            if (file == null && (d == null || !d.exists())) return true;
            return EmptyTake.removeIfEmpty(c, file, uri, false);
        } catch (Exception e) {
            FLog.w(TAG, "a file without pictures stays", e);
            return false;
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
