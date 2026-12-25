package cc.joycreator.scan;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.utils.RecordingStoragePaths;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Every scan is kept in the Library: the picture it was read from, and its words beside it in a small file. Not on the main thread. */
public final class ScanStore {

    private static final String TAG = "ScanStore", WORDS = "metadata.json", STAMP = "yyyyMMdd_HHmmss";

    private ScanStore() { }

    /** @return the picture, or null when there was no room for it */
    @Nullable
    static File keep(@NonNull Context c, @NonNull Code code, @NonNull Bitmap picture) {
        File base = RecordingStoragePaths.getInternalBaseDir(c);
        if (base == null) return null;
        File all = new File(new File(base, Constants.RECORDING_SUBDIR_MINIAPPS), Constants.RECORDING_SUBDIR_MINIAPPS_QR);
        Date now = new Date();
        String at = new SimpleDateFormat(STAMP, Locale.US).format(now);
        File dir = new File(all, at);
        for (int n = 2; dir.exists(); n++) dir = new File(all, at + "_" + n);        // two in one second
        File jpg = new File(dir, "Scan " + new SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(now) + ".jpg");
        try {
            if (!dir.mkdirs()) throw new IOException("no folder");
            try (FileOutputStream out = new FileOutputStream(new File(dir, WORDS))) {
                out.write(new JSONObject().put("rawValue", code.text).put("format", code.format).put("timestamp", at)
                        .toString().getBytes(StandardCharsets.UTF_8));
            }
            try (FileOutputStream out = new FileOutputStream(jpg)) {
                if (!picture.compress(Bitmap.CompressFormat.JPEG, 88, out)) throw new IOException("no picture");
            }
        } catch (Exception e) {
            FLog.w(TAG, "the scan was not kept: " + e.getMessage());
            return null;
        }
        c.sendBroadcast(new Intent(Constants.ACTION_RECORDING_COMPLETE).putExtra(Constants.EXTRA_RECORDING_SUCCESS, true)
                .putExtra(Constants.EXTRA_RECORDING_URI_STRING, Uri.fromFile(jpg).toString()).setPackage(c.getPackageName()));
        return jpg;
    }

    /** A kept scan again: from its words or, where those are gone, from the picture itself. */
    @Nullable
    public static Code of(@NonNull Context c, @NonNull Uri picture) {
        JSONObject j = words(picture);
        if (j != null && !j.optString("rawValue").isEmpty()) return Code.of(j.optString("rawValue"), j.optString("format"));
        Bitmap b = picture(c, picture);
        return b == null ? null : Code.read(b);
    }

    /** When it was scanned; 0 = not known. */
    static long when(@NonNull Uri picture) {
        JSONObject j = words(picture);
        try {
            Date d = j == null ? null : new SimpleDateFormat(STAMP, Locale.US).parse(j.optString("timestamp"));
            return d == null ? 0 : d.getTime();
        } catch (ParseException e) {
            return 0;
        }
    }

    @Nullable
    private static JSONObject words(Uri picture) {
        String path = "file".equals(picture.getScheme()) ? picture.getPath() : null;
        File of = path == null ? null : new File(new File(path).getParentFile(), WORDS);
        if (of == null || !of.isFile() || of.length() > 1 << 20) return null;
        try (InputStream in = new FileInputStream(of)) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
            return new JSONObject(all.toString("UTF-8"));
        } catch (Exception e) {
            return null;                    // FadCam wrote some it could not read again itself
        }
    }

    /** No larger than a code needs. */
    @Nullable
    static Bitmap picture(@NonNull Context c, @NonNull Uri of) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(of)) { BitmapFactory.decodeStream(in, null, o); }
            o.inSampleSize = 1;
            while (Math.max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= 2000) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            try (InputStream in = c.getContentResolver().openInputStream(of)) { return BitmapFactory.decodeStream(in, null, o); }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
