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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the debug log lies: {@code Download/Joy Creator/JoyCreator_debug.html}, or in the app's own folder where Android is older
 * than 10 or does not hand that place out.
 */
final class LogFile {

    static final String LOG = "JoyCreator_debug", NAME = LOG + ".html";
    /** What the log was called before 13 November 2026. */
    static final String FIRST = "FADCAM_debug";

    private LogFile() { }

    /** The newest log of this app that is there, or null. Makes nothing. */
    static Uri find(Context c) {
        List<Uri> all = own(c, LOG);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * This app's files whose name begins so, the newest first. Another app's file is not among them, nor one this app made before it
     * was installed anew: Android then calls the next one "JoyCreator_debug (1).html".
     */
    static List<Uri> own(Context c, String name) { return new ArrayList<>(places(c, name).keySet()); }

    /** The same files, each with where a person finds it: "Download/Joy Creator/JoyCreator_debug.html". */
    static Map<Uri, String> places(Context c, String name) {
        Map<Uri, String> out = new LinkedHashMap<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Uri all = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            try (Cursor found = c.getContentResolver().query(all, new String[]{MediaStore.MediaColumns._ID,
                            MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH},
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? AND " + MediaStore.MediaColumns.OWNER_PACKAGE_NAME + "=?",
                    new String[]{name + "%.html", c.getPackageName()}, MediaStore.MediaColumns._ID + " DESC")) {
                for (boolean more = found != null && found.moveToFirst(); more; more = found.moveToNext()) {
                    String folder = found.getString(2);
                    out.put(ContentUris.withAppendedId(all, found.getLong(0)), (folder == null ? "" : folder) + found.getString(1));
                }
            } catch (RuntimeException e) { /* the app's own folder, then */ }
        }
        File inside = inside(c, name + ".html");
        if (inside != null && inside.isFile()) out.put(Uri.fromFile(inside), inside.getPath().replaceFirst("^.*/(?=Android/data/)", ""));
        return out;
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
        File own = inside(c, NAME);
        if (own == null) throw new IOException("no place for the log");
        File dir = own.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("no folder for the log");
        return Uri.fromFile(own);
    }

    private static File inside(Context c, String name) {
        File ext = c.getExternalFilesDir(null);
        return ext == null ? null : new File(new File(ext, "Download"), name);
    }

    static String read(Context c, Uri log) throws IOException { return end(c, log, Integer.MAX_VALUE); }

    /** The end of a file: at least its last {@code most} bytes if it has them, never more than twice as many. */
    static String end(Context c, Uri log, int most) throws IOException {
        try (InputStream in = isFile(log) ? new FileInputStream(log.getPath()) : c.getContentResolver().openInputStream(log)) {
            if (in == null) throw new IOException("the log does not open");
            ByteArrayOutputStream before = new ByteArrayOutputStream(0), now = new ByteArrayOutputStream();
            byte[] some = new byte[16384];
            for (int n; (n = in.read(some)) > 0; ) {
                if (now.size() > most - n) {
                    before = now;
                    now = new ByteArrayOutputStream();
                }
                now.write(some, 0, n);
            }
            now.writeTo(before);
            return new String(before.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** A file inside the app that is there whole or not at all. */
    static void keep(File f, String words) throws IOException {
        File half = new File(f.getPath() + ".half");
        try (FileOutputStream out = new FileOutputStream(half)) {
            out.write(words.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!half.renameTo(f)) throw new IOException("no room inside the app");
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