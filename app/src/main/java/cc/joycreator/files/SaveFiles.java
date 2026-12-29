package cc.joycreator.files;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Saves films and pictures into Downloads/Joy Creator, where every other app finds them: one job for the Library and
 * Detect. Goes on when the app is left, with a notice that says how far it is and can stop it. {@link SaveRun} does the work.
 */
public final class SaveFiles extends Service {
    private static final String TAG = "SaveFiles", CHANNEL = "save_files", CANCEL = "cancel";
    private static final int GOING = 4483, ENDED = 4484;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> new Thread(r, TAG));

    /** The run under way; null when nothing is being saved. Main thread. */
    @Nullable private static SaveRun now;
    private static volatile int permille;
    /** From the service's first start until it stops: stopping it before that would close the app. Main thread. */
    private static boolean up;

    /** What to save, gathered by the screen that asks. */
    public static final class Wanted {
        final List<SaveRun.Item> items = new ArrayList<>();

        /** @param size 0 when not known */
        @NonNull public Wanted add(@NonNull Uri from, @NonNull String name, long size, boolean move) {
            items.add(new SaveRun.Item(from.toString(), name, size, move));
            return this;
        }
    }

    /** "Downloads/Joy Creator", to say where things went. */
    @NonNull public static String where() {
        return "Downloads/" + Constants.PUBLIC_FOLDER_NAME;
    }

    @NonNull private static File folder() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), Constants.PUBLIC_FOLDER_NAME);
    }

    /** Main thread. Returns at once; what became of it is said when it ends. */
    public static void save(@NonNull Context c, @NonNull Wanted what) {
        if (what.items.isEmpty()) return;
        Context app = c.getApplicationContext();
        if (now != null && now.add(what.items)) return;
        SaveRun run = now = new SaveRun();
        permille = 0;
        run.add(what.items);
        show(app);
        WORK.execute(() -> {
            for (File half : SaveRun.halves(folder())) half.delete();
            SaveRun.Result r = run.run(folder(), new OnPhone(app));
            FLog.i(TAG, "saved " + r.saved + " of " + r.asked + (r.stayed > 0 ? ", originals that stayed: " + r.stayed : ""));
            MAIN.post(() -> {
                if (now == run) {
                    now = null;
                    if (up) app.stopService(new Intent(app, SaveFiles.class));     // else it stops itself when it comes
                }
                app.sendBroadcast(new Intent(Constants.ACTION_FILES_RESTORED).setPackage(app.getPackageName()));     // lists read again
                tell(app, r);
            });
        });
    }

    private static void show(Context app) {
        Intent i = new Intent(app, SaveFiles.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.startForegroundService(i); else app.startService(i);
        } catch (RuntimeException e) {                             // refused from the background: it still saves, unprotected
            FLog.w(TAG, "not in the foreground", e);
        }
    }

    private static void tell(Context app, SaveRun.Result r) {
        String said;
        if (r.cancelled) said = app.getString(R.string.save_files_stopped, r.saved, r.asked);
        else if (r.noRoom) said = app.getString(R.string.save_files_no_room, r.saved, r.asked);
        else if (r.saved < r.asked) said = app.getString(R.string.save_files_some, r.saved, r.asked);
        else if (r.stayed > 0) said = app.getString(R.string.save_files_stayed, r.stayed);
        else said = app.getResources().getQuantityString(R.plurals.save_files_done, r.saved, r.saved, where());
        JoyToast t = r.all() ? JoyToast.done(app, said, Toast.LENGTH_LONG) : JoyToast.warn(app, said, Toast.LENGTH_LONG);
        t.show();
        NotificationManager nm = notices(app);
        if (nm == null) return;
        PendingIntent open = PendingIntent.getActivity(app, 2, new Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            nm.notify(ENDED, new NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_notification)
                    .setContentTitle(said).setStyle(new NotificationCompat.BigTextStyle().bigText(said))
                    .setContentIntent(open).setAutoCancel(true).build());
        } catch (RuntimeException refused) {
            FLog.w(TAG, "no notice", refused);
        }
    }

    @Nullable private static NotificationManager notices(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, c.getString(R.string.save_files_channel), NotificationManager.IMPORTANCE_LOW));
        }
        return nm;
    }

    private static Notification going(Context c) {
        notices(c);
        PendingIntent stop = PendingIntent.getService(c, 1, new Intent(c, SaveFiles.class).setAction(CANCEL),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat_notification)
                .setContentTitle(c.getString(R.string.save_files_going, where()))
                .setProgress(1000, permille, permille == 0).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(0, c.getString(R.string.save_files_stop), stop).build();
    }

    // startForeground first, on every start: Android closes an app that does not answer.
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        up = true;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(GOING, going(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(GOING, going(this));
        } catch (RuntimeException e) {
            FLog.w(TAG, "startForeground refused", e);
        }
        if (intent != null && CANCEL.equals(intent.getAction()) && now != null) now.cancel();
        if (now == null) stopSelf();
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        up = false;
        super.onDestroy();
    }

    /** Android 15 allows such a service six hours a day: it goes, the saving itself goes on. */
    @Override public void onTimeout(int startId, int type) {
        stopSelf();
    }

    @Nullable @Override public IBinder onBind(Intent intent) {
        return null;
    }

    private static final class OnPhone implements SaveRun.Phone {
        private final Context app;
        private long told;

        OnPhone(Context app) {
            this.app = app;
        }

        @Override public InputStream open(String from) throws IOException {
            File f = file(from);
            return f != null ? new FileInputStream(f) : app.getContentResolver().openInputStream(Uri.parse(from));
        }

        @Override public long size(String from) {
            File f = file(from);
            if (f != null) return f.length();
            try (AssetFileDescriptor d = app.getContentResolver().openAssetFileDescriptor(Uri.parse(from), "r")) {
                return d == null ? 0 : Math.max(0, d.getLength());
            } catch (IOException | RuntimeException unknown) {
                return 0;
            }
        }

        @Override public boolean delete(String from) {
            File f = file(from);
            if (f != null) return f.delete();
            Uri u = Uri.parse(from);
            ContentResolver r = app.getContentResolver();
            try {
                return DocumentsContract.isDocumentUri(app, u) ? DocumentsContract.deleteDocument(r, u) : r.delete(u, null, null) > 0;
            } catch (IOException | RuntimeException e) {
                FLog.w(TAG, "the original stays", e);
                return false;
            }
        }

        @Nullable private static File file(String from) {
            Uri u = Uri.parse(from);
            return u.getScheme() == null ? new File(from) : "file".equals(u.getScheme()) && u.getPath() != null ? new File(u.getPath()) : null;
        }

        @Override public long room(File folder) {
            return folder.getUsableSpace();
        }

        @Override public void saved(File file) {
            MediaScannerConnection.scanFile(app, new String[]{file.getPath()}, null, null);
        }

        @Override public void progress(int done) {
            permille = done;
            long t = android.os.SystemClock.uptimeMillis();
            if (t - told < 500) return;                            // Android drops notices that come faster
            told = t;
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            MAIN.post(() -> {
                if (now != null && nm != null) nm.notify(GOING, going(app));
            });
        }
    }
}
