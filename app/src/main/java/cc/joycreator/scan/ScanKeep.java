package cc.joycreator.scan;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.utils.RecordingStoragePaths;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Keeps a scan for the Library and tells it so. */
public final class ScanKeep {

    private ScanKeep() { }

    /** False: it is not in the Library, and nothing half is left behind. The person has to be told. */
    @WorkerThread
    public static boolean keep(@NonNull Context c, @NonNull String words, @NonNull String format, @Nullable Bitmap picture) {
        File base = RecordingStoragePaths.getInternalBaseDir(c), dir;
        try {
            if (base == null) throw new IOException("the phone's storage is away");
            if (picture == null) throw new IOException("there is no picture of it");       // the Library would not show it
            dir = new ScanFolder().keep(new File(new File(base, Constants.RECORDING_SUBDIR_MINIAPPS), Constants.RECORDING_SUBDIR_MINIAPPS_QR),
                    new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()), words, format,
                    o -> picture.compress(Bitmap.CompressFormat.JPEG, 88, o));
        } catch (IOException | RuntimeException e) {
            FLog.e("ScanKeep", "a scan was not kept", e);
            return false;
        }
        c.sendBroadcast(new Intent(Constants.ACTION_RECORDING_COMPLETE).setPackage(c.getPackageName())
                .putExtra(Constants.EXTRA_RECORDING_SUCCESS, true)
                .putExtra(Constants.EXTRA_RECORDING_URI_STRING, Uri.fromFile(dir).toString()));
        return true;
    }
}
