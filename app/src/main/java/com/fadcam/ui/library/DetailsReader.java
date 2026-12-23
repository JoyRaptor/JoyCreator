package com.fadcam.ui.library;

import android.content.Context;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.location.Address;
import android.location.Geocoder;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.exifinterface.media.ExifInterface;

import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.MediaInformation;
import com.arthenica.ffmpegkit.MediaInformationSession;
import com.fadcam.FLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/** Reads a file for the Details sheet ({@link DetailsFacts}). Every call here reads storage: never on the main thread. */
final class DetailsReader {

    private static final String TAG = "LibraryDetails";

    private DetailsReader() {}

    /** The file's bytes and date, for a thing opened by its link alone (the player knows neither); -1 and 0 when unknown. */
    @WorkerThread
    @NonNull
    static long[] sizeAndDate(@NonNull Context c, @NonNull Uri u) {
        long[] out = {-1, 0};
        if (isPlain(u)) {
            File f = new File(String.valueOf(u.getPath()));
            if (f.isFile()) {
                out[0] = f.length();
                out[1] = f.lastModified();
            }
            return out;
        }
        try (Cursor q = c.getContentResolver().query(u, null, null, null, null)) {
            if (q == null || !q.moveToFirst()) return out;
            int s = q.getColumnIndex(OpenableColumns.SIZE);
            if (s >= 0 && !q.isNull(s)) out[0] = q.getLong(s);
            int d = q.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
            if (d >= 0 && !q.isNull(d)) out[1] = q.getLong(d);
            int m = q.getColumnIndex("date_modified");   // the gallery counts in seconds
            if (out[1] == 0 && m >= 0 && !q.isNull(m)) out[1] = q.getLong(m) * 1000L;
        } catch (RuntimeException e) {
            FLog.w(TAG, "size and date not read", e);
        }
        return out;
    }

    /** What is in the file, or null when it cannot be opened as what it says it is. */
    @WorkerThread
    @Nullable
    static DetailsFacts read(@NonNull Context c, @NonNull LibraryItem it) {
        Uri u = Uri.parse(it.uri);
        try {
            return it.isImage() ? photo(c, u) : film(c, u);
        } catch (Exception e) {
            FLog.w(TAG, "details not read", e);
            return null;
        }
    }

    @Nullable
    private static DetailsFacts film(Context c, Uri u) {
        String in = isPlain(u) ? u.getPath() : FFmpegKitConfig.getSafParameterForRead(c, u);
        MediaInformationSession s = FFprobeKit.getMediaInformation(in);
        MediaInformation info = s == null ? null : s.getMediaInformation();
        DetailsFacts f = info == null || info.getAllProperties() == null ? null
                : DetailsFacts.ofProbe(info.getAllProperties().toString());
        if (f == null || (!f.hasPicture && !f.hasSound)) return null;
        if (!f.hasPlace) {   // some phones keep the place where only Android's own reader looks
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                if (isPlain(u)) r.setDataSource(u.getPath()); else r.setDataSource(c, u);
                f.place(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION));
            } catch (RuntimeException ignored) {
                // no place, then
            } finally {
                try { r.release(); } catch (Exception ignored) { }
            }
        }
        return f;
    }

    @Nullable
    private static DetailsFacts photo(Context c, Uri u) throws IOException {
        DetailsFacts f = new DetailsFacts();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = open(c, u)) { BitmapFactory.decodeStream(in, null, o); }
        if (o.outWidth <= 0) return null;
        f.hasPicture = true;
        f.width = o.outWidth;
        f.height = o.outHeight;
        String mime = o.outMimeType == null ? "" : o.outMimeType;
        f.picture = mime.substring(mime.indexOf('/') + 1).toUpperCase(Locale.ROOT);
        try (InputStream in = open(c, u)) {
            ExifInterface x = new ExifInterface(in);
            if (x.getRotationDegrees() % 180 == 90) {
                int t = f.width;
                f.width = f.height;
                f.height = t;
            }
            double[] at = x.getLatLong();
            if (at != null) f.place(at[0], at[1]);
            String taken = x.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);   // the camera's own clock, no time zone
            if (taken != null) {
                java.util.Date d = new java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
                        .parse(taken, new java.text.ParsePosition(0));
                if (d != null && d.getTime() > 0) f.filmedMs = d.getTime();
            }
            String model = x.getAttribute(ExifInterface.TAG_MODEL);
            f.camera = model == null ? "" : model.trim();
        } catch (Exception e) {
            FLog.d(TAG, "no camera notes in this picture");
        }
        return f;
    }

    private static boolean isPlain(Uri u) { return u.getScheme() == null || "file".equals(u.getScheme()); }

    @NonNull
    private static InputStream open(Context c, Uri u) throws IOException {
        InputStream in = isPlain(u) ? new FileInputStream(String.valueOf(u.getPath())) : c.getContentResolver().openInputStream(u);
        if (in == null) throw new IOException("nothing there");
        return in;
    }

    /** "Portland, United States" for a place, from the phone's own place service; null when it has no answer. */
    @WorkerThread
    @Nullable
    @SuppressWarnings("deprecation")   // the callback form needs Android 13
    static String town(@NonNull Context c, @NonNull DetailsFacts f) {
        if (!f.hasPlace || !Geocoder.isPresent()) return null;
        try {
            List<Address> a = new Geocoder(c, Locale.getDefault()).getFromLocation(f.lat, f.lon, 1);
            if (a == null || a.isEmpty()) return null;
            String town = a.get(0).getLocality(), land = a.get(0).getCountryName();
            return town != null && land != null ? town + ", " + land : land;
        } catch (Exception offline) {
            return null;
        }
    }
}
