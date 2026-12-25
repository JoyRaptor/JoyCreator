package cc.joycreator.log;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.fadcam.Constants;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Where the debug log lies: {@code Download/Joy Creator/JoyCreator_debug.html}, or in the app's own folder where Android is older
 * than 10 or does not hand that place out.
 */
final class LogFile {

    static final String NAME = "JoyCreator_debug.html";

    private LogFile() { }

    /** The log that is there, or null. Makes nothing. */
    static Uri find(Context c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Uri all = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            // after a new install the old file is not ours to see, and Android calls the next one "JoyCreator_debug (1).html"
            try (Cursor found = c.getContentResolver().query(all, new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? AND " + MediaStore.MediaColumns.OWNER_PACKAGE_NAME + "=?",
                    new String[]{"JoyCreator_debug%.html", c.getPackageName()}, MediaStore.MediaColumns._ID + " DESC")) {
                if (found != null && found.moveToFirst()) return ContentUris.withAppendedId(all, found.getLong(0));
            } catch (RuntimeException e) { /* the app's own folder, then */ }
        }
        File own = own(c);
        return own != null && own.isFile() ? Uri.fromFile(own) : null;
    }

    static Uri make(Context c) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, NAME);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "text/html");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + Constants.PUBLIC_FOLDER_NAME);
                Uri made = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (made != null) return made;
            } catch (RuntimeException e) { /* some phones refuse */ }
        }
        File own = own(c);
        if (own == null) throw new IOException("no place for the log");
        File dir = own.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("no folder for the log");
        return Uri.fromFile(own);
    }

    private static File own(Context c) {
        File ext = c.getExternalFilesDir(null);
        return ext == null ? null : new File(new File(ext, "Download"), NAME);
    }

    static String read(Context c, Uri log) throws IOException {
        try (InputStream in = isFile(log) ? new FileInputStream(log.getPath()) : c.getContentResolver().openInputStream(log)) {
            if (in == null) throw new IOException("the log does not open");
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] some = new byte[16384];
            for (int n; (n = in.read(some)) > 0; ) all.write(some, 0, n);
            return new String(all.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** At the end of what is there, or ("wt": "w" alone leaves the old tail standing on Android 10 and later) in its place. */
    static void write(Context c, Uri log, String html, boolean add) throws IOException {
        try (OutputStream out = isFile(log) ? new FileOutputStream(log.getPath(), add) : c.getContentResolver().openOutputStream(log, add ? "wa" : "wt")) {
            if (out == null) throw new IOException("the log does not open");
            out.write(html.getBytes(StandardCharsets.UTF_8));
        }
    }

    static boolean delete(Context c, Uri log) {
        return isFile(log) ? new File(log.getPath()).delete() : c.getContentResolver().delete(log, null, null) > 0;
    }

    static boolean isFile(Uri u) { return ContentResolver.SCHEME_FILE.equals(u.getScheme()); }
}