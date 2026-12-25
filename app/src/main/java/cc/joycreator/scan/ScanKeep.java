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
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Keeps a scan for the Library: a folder of its own with the words and the picture they came from, named as it reads them. */
public final class ScanKeep {

    private ScanKeep() { }

    @WorkerThread
    public static void keep(@NonNull Context c, @NonNull String words, @NonNull String format, @Nullable Bitmap picture) {
        File base = RecordingStoragePaths.getInternalBaseDir(c);
        if (base == null) return;
        String when = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        File dir = new File(new File(new File(base, Constants.RECORDING_SUBDIR_MINIAPPS), Constants.RECORDING_SUBDIR_MINIAPPS_QR), when);
        if (!dir.mkdirs()) return;
        try (FileOutputStream o = new FileOutputStream(new File(dir, "metadata.json"))) {
            o.write(CodeWords.kept(words, format, when).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            FLog.e("ScanKeep", "the words were not kept", e);
        }
        if (picture != null) try (FileOutputStream o = new FileOutputStream(new File(dir, "FadCam_MiniApps_QRScanner_" + when + ".jpg"))) {
            picture.compress(Bitmap.CompressFormat.JPEG, 88, o);
        } catch (IOException e) {
            FLog.e("ScanKeep", "the picture was not kept", e);
        }
        c.sendBroadcast(new Intent(Constants.ACTION_RECORDING_COMPLETE).setPackage(c.getPackageName())
                .putExtra(Constants.EXTRA_RECORDING_SUCCESS, true)
                .putExtra(Constants.EXTRA_RECORDING_URI_STRING, Uri.fromFile(dir).toString()));
    }
}
