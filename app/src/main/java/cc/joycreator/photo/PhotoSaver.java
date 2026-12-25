package cc.joycreator.photo;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.ui.faditor.export.ExportNames;
import com.fadcam.utils.RecordingStoragePaths;
import com.fadcam.utils.RecordingStoragePaths.JoyKind;
import com.fadcam.utils.RecordingStoragePaths.ShotSource;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.TimeZone;

/**
 * Keeps a photo: in the folder the person chose, or in the app's own when there is none or it is out of reach. A save that fails
 * leaves no empty picture behind. The gallery is not told: a photo in the app's own folder shows only in the app's Library.
 */
public final class PhotoSaver {
    private static final String TAG = "PhotoSaver", ENDING = "." + Constants.RECORDING_IMAGE_EXTENSION;
    private static final int QUALITY = 88;

    private PhotoSaver() { }

    /**
     * @param stamp with the stamp the person chose for films and photos
     * @param more  a last line for the stamp, what the camera knows of the picture
     * @return where it is now, or null when it could not be kept
     */
    @Nullable public static Uri save(@NonNull Context c, @NonNull Bitmap photo, @NonNull JoyKind kind, @NonNull ShotSource from, boolean stamp,
                                     @Nullable String more) {
        // "Photo 2026-12-09 11.30.jpg", "Selfie ...", "Screenshot ..."
        String name = ReadableNames.recording(kind.label, System.currentTimeMillis(), TimeZone.getDefault(), ENDING);
        Bitmap made = stamp ? PhotoStamp.on(c, photo, more) : photo;
        try {
            String chosen = SharedPreferencesManager.getInstance(c).getCustomStorageUri();
            Uri kept = chosen == null || chosen.trim().isEmpty() ? null : inChosen(c, chosen, made, kind, from, name);
            return kept != null ? kept : inOwn(c, made, from, name);
        } finally {
            if (made != photo) made.recycle();
        }
    }

    @Nullable private static Uri inChosen(Context c, String tree, Bitmap photo, JoyKind kind, ShotSource from, String name) {
        DocumentFile made = null;
        try {
            DocumentFile dir = RecordingStoragePaths.getSafShotSourceDir(c, tree, from, true);
            if (dir == null || !dir.canWrite()) throw new IOException("the folder is out of reach");
            String free = RecordingStoragePaths.joyRecordingName(c, tree, kind, 0, ENDING);       // the Joy Creator folder has its own say
            made = dir.createFile("image/jpeg", free != null ? free : name);
            if (made == null) throw new IOException("no file could be made");
            try (OutputStream out = c.getContentResolver().openOutputStream(made.getUri(), "w")) {
                write(photo, out);
            }
            return made.getUri();
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "Photo not saved in the chosen folder, the app's own is next", e);
            if (made != null) drop(made);
            return null;
        }
    }

    private static void drop(DocumentFile half) {
        try {
            half.delete();
        } catch (RuntimeException e) {
            FLog.w(TAG, "An empty photo could not be taken away", e);
        }
    }

    @Nullable private static Uri inOwn(Context c, Bitmap photo, ShotSource from, String name) {
        File dir = RecordingStoragePaths.getInternalShotSourceDir(c, from, true);
        if (dir == null) {
            FLog.e(TAG, "Photo not saved: the app's own folder is out of reach");
            return null;
        }
        File file = ExportNames.freeFile(dir, name);
        try (OutputStream out = new FileOutputStream(file)) {
            write(photo, out);
        } catch (IOException | RuntimeException e) {
            FLog.e(TAG, "Photo not saved", e);
            file.delete();
            return null;
        }
        return Uri.fromFile(file);
    }

    private static void write(Bitmap photo, @Nullable OutputStream out) throws IOException {
        if (out == null || !photo.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)) throw new IOException("the picture could not be written");
        out.flush();
    }
}
