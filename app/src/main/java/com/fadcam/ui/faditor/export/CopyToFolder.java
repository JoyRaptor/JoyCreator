package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.utils.RecordingStoragePaths;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/** Puts a finished export into the folder the person chose with Android's folder picker. */
final class CopyToFolder {

    private static final String TAG = "CopyToFolder";

    private CopyToFolder() {}

    /**
     * Copies it there and, only when all of it has landed, lets the original go. A copy that stops half-way (the phone is
     * full) takes its cut-off file away again: under the finished name it looked like the export and was not.
     *
     * @return the name, or null when it is not there; {@code made} is then still whole
     */
    @Nullable
    static String move(@NonNull Context context, @NonNull Uri folder, @NonNull File made, @NonNull String name) {
        try {
            DocumentFile dir = DocumentFile.fromTreeUri(context, folder);
            if (dir != null && dir.canWrite()) {
                dir = RecordingStoragePaths.findOrCreateChildDirectory(dir, Constants.RECORDING_SUBDIR_FADITOR, true);
            }
            if (dir == null || !dir.canWrite()) {
                FLog.e(TAG, "The chosen folder cannot be written to");
                return null;
            }
            DocumentFile there = dir.createFile(typeOf(name), name);
            if (there == null) {
                FLog.e(TAG, "The chosen folder would not take a new file: " + name);
                return null;
            }
            if (!copied(context, made, there)) {
                try { there.delete(); } catch (Exception ignored) { }
                return null;
            }
            made.delete();
            FLog.i(TAG, "The export is in the chosen folder: " + there.getUri());
            return name;
        } catch (Exception e) {
            FLog.e(TAG, "Could not copy the export into the chosen folder", e);
            return null;
        }
    }

    private static boolean copied(@NonNull Context context, @NonNull File from, @NonNull DocumentFile to) {
        try (InputStream in = new FileInputStream(from);
             OutputStream out = context.getContentResolver().openOutputStream(to.getUri())) {
            if (out == null) throw new IOException("the folder gave nothing to write to");
            byte[] some = new byte[64 * 1024];
            for (int n; (n = in.read(some)) != -1; ) out.write(some, 0, n);
            out.flush();
        } catch (Exception e) {
            FLog.e(TAG, "The copy stopped half-way", e);
            return false;
        }
        long landed = to.length();   // some folders do not say (0): only a length that is known and wrong counts
        if (landed <= 0 || landed == from.length()) return true;
        FLog.e(TAG, "Only " + landed + " of " + from.length() + " bytes landed");
        return false;
    }

    /** What it is, by its name. Called a video, a sound was listed as one and some folders put ".mp4" behind its name. */
    @NonNull
    static String typeOf(@NonNull String name) {
        switch (name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.US)) {
            case "m4a": return "audio/mp4";
            case "mp3": return "audio/mpeg";
            case "wav": return "audio/x-wav";
            case "png": return "image/png";
            case "jpg":
            case "jpeg": return "image/jpeg";
            default: return "video/" + Constants.RECORDING_FILE_EXTENSION;
        }
    }
}
