package cc.joycreator.portal;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Received files go to Downloads/Joy Portal, where every file app shows them. */
final class PortalDownloads implements PortalFiles.Publisher {

    private static final String FOLDER = "Joy Portal";
    private final Context app;

    PortalDownloads(Context app) {
        this.app = app;
    }

    private static String type(String name) {
        int dot = name.lastIndexOf('.');
        String type = dot < 0 ? null
                : MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot + 1).toLowerCase(Locale.ROOT));
        return type != null ? type : "application/octet-stream";
    }

    @Override
    public boolean publish(File file, String folders) {
        try {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? store(file, folders) : plain(file, folders);
        } catch (IOException | RuntimeException e) {
            FLog.e("Portal", "a received file stayed in the inbox", e);
            return false;
        }
    }

    /** Android 10 up: no permission needed, and a name that is taken gets a number. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private boolean store(File file, String folders) throws IOException {
        ContentResolver r = app.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, file.getName());
        v.put(MediaStore.MediaColumns.MIME_TYPE, type(file.getName()));
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER + "/" + folders);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) return false;
        boolean done = false;
        try {
            try (InputStream in = new FileInputStream(file); OutputStream out = r.openOutputStream(uri)) {
                if (out == null) return false;
                PortalFiles.copy(in, out, n -> { });
            }
            ContentValues ready = new ContentValues();
            ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
            r.update(uri, ready, null, null);
            done = true;
            return true;
        } finally {
            if (!done) r.delete(uri, null, null);
        }
    }

    /** Android 7 to 9: a real file, if the app may write there. */
    @SuppressWarnings("deprecation")
    private boolean plain(File file, String folders) throws IOException {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) return false;
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                FOLDER + "/" + folders);
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        Set<String> taken = new HashSet<>();
        String[] there = dir.list();
        if (there != null) for (String s : there) taken.add(s.toLowerCase(Locale.ROOT));
        File to = new File(dir, PortalNames.safe(file.getName(), taken));
        PortalFiles.copy(file, to);
        MediaScannerConnection.scanFile(app, new String[]{to.getAbsolutePath()}, null, null);
        return true;
    }
}
