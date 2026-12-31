package com.fadcam.ui.library;

import android.content.Context;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.location.Address;
import android.location.Geocoder;
import android.media.MediaExtractor;
import android.media.MediaFormat;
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

    /** FFprobe's answer; Android's own reader where FFmpeg cannot run on this phone or cannot read the file. */
    @Nullable
    private static DetailsFacts film(Context c, Uri u) {
        DetailsFacts f = null;
        try {
            f = probe(c, u);
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable e) {   // FFmpegKit throws a bare Error when its library is not there for this processor
            FLog.w(TAG, "FFprobe did not answer", e);
        }
        if (f == null) f = extract(c, u);
        if (f != null && (!f.hasPlace || f.bitrate == 0 || f.filmedMs == 0)) askAndroid(c, u, f);
        return f;
    }

    @Nullable
    private static DetailsFacts probe(Context c, Uri u) {
        if (!VideoLengths.ffprobeRuns()) return null;
        String in = isPlain(u) ? u.getPath() : FFmpegKitConfig.getSafParameterForRead(c, u);
        MediaInformationSession s = FFprobeKit.getMediaInformation(in);
        MediaInformation info = s == null ? null : s.getMediaInformation();
        DetailsFacts f = info == null || info.getAllProperties() == null ? null
                : DetailsFacts.ofProbe(info.getAllProperties().toString());
        return f == null || (!f.hasPicture && !f.hasSound) ? null : f;
    }

    /** The tracks as Android itself reads them; null when it cannot open the file. */
    @Nullable
    private static DetailsFacts extract(Context c, Uri u) {
        MediaExtractor x = new MediaExtractor();
        try {
            if (isPlain(u)) x.setDataSource(String.valueOf(u.getPath())); else x.setDataSource(c, u, null);
            DetailsFacts f = new DetailsFacts();
            for (int i = 0; i < x.getTrackCount(); i++) {
                MediaFormat m = x.getTrackFormat(i);
                String mime = m.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                String codec = DetailsFacts.codec(mime.substring(mime.indexOf('/') + 1));
                if (m.containsKey(MediaFormat.KEY_DURATION)) f.durationMs = Math.max(f.durationMs, m.getLong(MediaFormat.KEY_DURATION) / 1000);
                if (mime.startsWith("video/") && !f.hasPicture) {
                    f.hasPicture = true;
                    f.picture = codec;
                    boolean sideways = whole(m, MediaFormat.KEY_ROTATION) % 180 == 90;
                    f.width = whole(m, sideways ? MediaFormat.KEY_HEIGHT : MediaFormat.KEY_WIDTH);
                    f.height = whole(m, sideways ? MediaFormat.KEY_WIDTH : MediaFormat.KEY_HEIGHT);
                    f.fps = whole(m, MediaFormat.KEY_FRAME_RATE);
                } else if (mime.startsWith("audio/") && !f.hasSound) {
                    f.hasSound = true;
                    f.sound = codec;
                    f.channels = whole(m, MediaFormat.KEY_CHANNEL_COUNT);
                    f.sampleRate = whole(m, MediaFormat.KEY_SAMPLE_RATE);
                }
            }
            return f.hasPicture || f.hasSound ? f : null;
        } catch (Exception e) {
            FLog.d(TAG, "Android cannot open it either");
            return null;
        } finally {
            x.release();
        }
    }

    private static int whole(MediaFormat m, String key) {
        try {
            return m.containsKey(key) ? m.getInteger(key) : 0;
        } catch (ClassCastException fraction) {
            return Math.round(m.getFloat(key));
        }
    }

    /** What is still missing, from the notes only Android's own reader finds on some phones: place, date, rate. */
    private static void askAndroid(Context c, Uri u, DetailsFacts f) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (isPlain(u)) r.setDataSource(u.getPath()); else r.setDataSource(c, u);
            if (!f.hasPlace) f.place(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION));
            if (f.filmedMs == 0) f.filmedMs = DetailsFacts.whenShort(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE));
            String rate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE);
            if (f.bitrate == 0 && rate != null) f.bitrate = Long.parseLong(rate);
        } catch (RuntimeException ignored) {
            // they stay unknown
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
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
            // A part written over nought is no number; this reader hands it on as nought, so the file's own bytes are asked.
            boolean numbers = !DetailsFacts.overNought(x.getAttributeBytes(ExifInterface.TAG_GPS_LATITUDE))
                    && !DetailsFacts.overNought(x.getAttributeBytes(ExifInterface.TAG_GPS_LONGITUDE));
            if (at != null && numbers) f.place(at[0], at[1]);
            // the camera's own clock, no time zone
            f.filmedMs = DetailsFacts.whenPhoto(x.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL), java.util.TimeZone.getDefault());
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
