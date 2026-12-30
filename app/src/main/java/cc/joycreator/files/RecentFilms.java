package cc.joycreator.files;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;

import cc.joycreator.files.FilePickRules.Found;

import java.util.ArrayList;
import java.util.List;

/**
 * The films of this phone, as its own library knows them (FILES-1). Only reads: nothing here
 * opens a film, and nothing is changed. Call {@link #read} off the main thread.
 */
final class RecentFilms {

    /** Android 14's "only the ones I chose". Named here because the constant is newer than our oldest phone. */
    private static final String SOME = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED";

    private RecentFilms() {}

    private static boolean has(@NonNull Context c, @NonNull String permission) {
        return ContextCompat.checkSelfPermission(c, permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** Whether the app may see every film on the phone. */
    static boolean allowed(@NonNull Context c) {
        return has(c, Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    /** Whether the person let the app see only some films (Android 14 and later). */
    static boolean onlySome(@NonNull Context c) {
        return Build.VERSION.SDK_INT >= 34 && !allowed(c) && has(c, SOME);
    }

    /** What to ask Android for, so that its question about films comes. */
    @NonNull static String[] asks() {
        if (Build.VERSION.SDK_INT >= 34) return new String[] {Manifest.permission.READ_MEDIA_VIDEO, SOME};
        if (Build.VERSION.SDK_INT >= 33) return new String[] {Manifest.permission.READ_MEDIA_VIDEO};
        return new String[] {Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    @NonNull private static Uri films() {
        return Build.VERSION.SDK_INT >= 29
                ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
    }

    /** Every film the app may see, as the library tells it. Empty when it may see none or the library fails. */
    @NonNull static List<Found> read(@NonNull Context c) {
        List<Found> out = new ArrayList<>();
        boolean turns = Build.VERSION.SDK_INT >= 29;
        String[] columns = turns
                ? new String[] {MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE,
                        MediaStore.Video.Media.DATE_MODIFIED, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.WIDTH,
                        MediaStore.Video.Media.HEIGHT, MediaStore.Video.Media.ORIENTATION}
                : new String[] {MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE,
                        MediaStore.Video.Media.DATE_MODIFIED, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.WIDTH,
                        MediaStore.Video.Media.HEIGHT};
        Uri films = films();
        try (Cursor rows = c.getContentResolver().query(films, columns, null, null, MediaStore.Video.Media.DATE_MODIFIED + " DESC")) {
            if (rows == null) return out;
            while (rows.moveToNext()) {
                String uri = ContentUris.withAppendedId(films, rows.getLong(0)).toString();
                float ratio = FilePickRules.ratio(rows.getInt(5), rows.getInt(6), turns ? rows.getInt(7) : 0);
                out.add(new Found(uri, rows.getString(1), rows.getLong(2), rows.getLong(3) * 1000L, rows.getLong(4), ratio));
            }
        } catch (RuntimeException e) {
            // Not allowed, or the library is busy: the screen then says there are none it may see.
            FLog.w("FilePick", "the phone's films could not be read", e);
        }
        return out;
    }

    /** Whether a film that was listed is still there. */
    static boolean there(@NonNull Context c, @NonNull String uri) {
        try (Cursor row = c.getContentResolver().query(Uri.parse(uri), new String[] {MediaStore.Video.Media._ID}, null, null, null)) {
            return row != null && row.moveToFirst();
        } catch (RuntimeException e) {
            return false;
        }
    }
}
