package cc.joycreator.portal;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.OpenableColumns;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps Portal alive while files move, after Share or the room closes: one quiet notification with progress and
 * Cancel. It also makes the copies of what is being sent, so that the permission another app gave for its files
 * lasts until they are read. It stops as soon as nothing is moving.
 */
public final class PortalService extends Service {

    private static final String SEND = "cc.joycreator.portal.SEND";
    private static final String CANCEL = "cc.joycreator.portal.CANCEL";
    private static final String TO = "to";
    private static final String CHANNEL = "portal_transfer";
    private static final int ID = 7719;
    /** Room left free on the phone after the copies. */
    private static final long SPARE = 200L * 1024 * 1024;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final Runnable look = this::look;
    private final Runnable changed = () -> {
        main.removeCallbacks(this.look);
        main.postDelayed(this.look, 500);       // progress comes often: the notification need not
    };
    private PortalHub hub;
    @Nullable private PowerManager.WakeLock awake;
    @Nullable private WifiManager.WifiLock wifi;
    /** Counts cancels: a copy that began before the last one stops. */
    private volatile int cancels;
    /** Sends not yet handed to the engine. Main thread only. */
    private int preparing;

    static Intent watch(Context c) {
        return new Intent(c, PortalService.class);
    }

    static Intent cancel(Context c) {
        return watch(c).setAction(CANCEL);
    }

    /** Send these content URIs; the read permission travels with the intent. */
    static Intent send(Context c, String to, List<Uri> uris) {
        ClipData clip = ClipData.newRawUri("files", uris.get(0));
        for (int i = 1; i < uris.size(); i++) clip.addItem(new ClipData.Item(uris.get(i)));
        Intent out = new Intent(c, PortalService.class).setAction(SEND).putExtra(TO, to);
        out.setClipData(clip);
        out.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return out;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        hub = PortalHub.of(this);
        hub.serviceRunning = true;
        hub.acquire();
        hub.watch(changed);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel c = new NotificationChannel(CHANNEL, getString(R.string.portal_title),
                    NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        awake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "joyportal:move");
        awake.setReferenceCounted(false);
        WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (w != null) {
            wifi = w.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "joyportal:move");
            wifi.setReferenceCounted(false);
            wifi.acquire();
        }
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        // First of all: Android gives only seconds for this.
        try {
            ServiceCompat.startForeground(this, ID, notice(hub.jobs.summary(PortalHub.now())),
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0);
        } catch (RuntimeException e) {
            FLog.e("Portal", "could not go to the foreground", e);   // e.g. Android 15's daily allowance is used up
            stopSelf();
            return START_NOT_STICKY;
        }
        // Never longer than the longest a phone would take over one transfer.
        if (awake != null) awake.acquire(60 * 60 * 1000L);
        String action = intent == null ? null : intent.getAction();
        if (CANCEL.equals(action)) {
            cancels++;
            hub.cancel(hub.jobs.active(PortalHub.now()));
        } else if (SEND.equals(action)) {
            ClipData clip = intent.getClipData();
            String to = intent.getStringExtra(TO);
            if (clip != null && to != null) {
                List<Uri> uris = new ArrayList<>();
                for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
                preparing++;
                int mine = cancels;
                work.execute(() -> {
                    send(to, uris, mine);
                    main.post(() -> {
                        preparing--;
                        changed.run();
                    });
                });
            }
        }
        changed.run();
        return START_NOT_STICKY;
    }

    /** Stream the files into Portal's own folder, then queue them. */
    private void send(String to, List<Uri> uris, int mine) {
        String copy = "copy-" + UUID.randomUUID();
        File folder = new File(hub.outgoing(), copy);
        String name = getString(R.string.portal_share_copying);
        long total = 0;
        boolean handedOver = false;
        try {
            List<String> names = new ArrayList<>();
            for (Uri uri : uris) {
                String n = uri.getLastPathSegment();
                long size = 0;
                try (Cursor c = getContentResolver().query(uri,
                        new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        if (!c.isNull(0)) n = c.getString(0);
                        if (!c.isNull(1)) size = Math.max(0, c.getLong(1));
                    }
                } catch (RuntimeException e) {
                    FLog.w("Portal", "no name for a shared file: " + e);
                }
                names.add(n);
                total += size;
            }
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no room for the copies");
            if (total + SPARE > folder.getUsableSpace()) {
                say(R.string.portal_no_room);
                return;
            }
            final long all = total;
            final long[] done = {0, 0};          // copied, last told
            hub.job(copy, name, 0, all, "moving", "out");
            JSONArray paths = new JSONArray();
            Set<String> taken = new HashSet<>();
            for (int i = 0; i < uris.size(); i++) {
                File target = new File(folder, PortalNames.safe(names.get(i), taken));
                try (InputStream in = getContentResolver().openInputStream(uris.get(i));
                     OutputStream out = new FileOutputStream(target)) {
                    if (in == null) throw new IOException("nothing to read");
                    PortalFiles.copy(in, out, n -> {
                        if (cancels != mine) throw new IOException("cancelled");
                        done[0] += n;
                        if (done[0] - done[1] > 4 * 1024 * 1024) {
                            done[1] = done[0];
                            hub.job(copy, name, done[0], Math.max(all, done[0]), "moving", "out");
                        }
                    });
                }
                paths.put(target.getAbsolutePath());
            }
            JSONObject reply = new JSONObject(hub.engine.command(new JSONObject().put("cmd", "send_files")
                    .put("args", new JSONObject().put("to", to).put("paths", paths)).toString()));
            if (!reply.optBoolean("ok")) throw new IOException(reply.optString("error"));
            String job = String.valueOf(reply.getJSONObject("data").opt("job"));
            PortalFiles.mark(folder, job);
            handedOver = true;
            String first = new File(paths.getString(0)).getName();
            hub.job(job, paths.length() > 1 ? first + " +" + (paths.length() - 1) : first, 0, done[0], "waiting", "out");
        } catch (IOException | JSONException | RuntimeException e) {
            if (cancels == mine) {
                FLog.e("Portal", "send failed", e);
                say(R.string.portal_share_failed);
            }
        } finally {
            hub.forgetJob(copy);
            if (!handedOver) PortalFiles.delete(folder);
        }
    }

    private void say(int words) {
        main.post(() -> JoyToast.error(getApplicationContext(), words, Toast.LENGTH_LONG).show());
    }

    private void look() {
        long now = PortalHub.now();
        if (preparing == 0 && !hub.jobs.busy(now)) {
            stop();
            return;
        }
        NotificationManager n = getSystemService(NotificationManager.class);
        n.notify(ID, notice(hub.jobs.summary(now)));
        main.removeCallbacks(look);
        main.postDelayed(look, 5000);           // the minute a waiting job counts for runs out without news
    }

    private void stop() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @NonNull
    private Notification notice(PortalJobs.Summary s) {
        PendingIntent open = PendingIntent.getActivity(this, 0, PortalActivity.intent(this),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent cancel = PendingIntent.getService(this, 1, cancel(this),
                PendingIntent.FLAG_IMMUTABLE);
        String text = s.count == 0 ? getString(R.string.portal_share_copying)
                : s.waiting ? getString(R.string.portal_waiting_for, s.name)
                : s.count == 1 ? s.name : getString(R.string.portal_many, s.count);
        return new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle(getString(R.string.portal_title))
                .setContentText(text)
                .setProgress(100, Math.max(0, s.percent), s.percent < 0 || s.waiting)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(0, getString(R.string.portal_cancel), cancel)
                .build();
    }

    /** Android 15: the day's allowance for this kind of service ran out. What is left goes on when Portal is opened. */
    @Override
    public void onTimeout(int startId, int fgsType) {
        stop();
    }

    @Override
    public void onDestroy() {
        cancels++;                              // a copy still running has lost its permission with the service
        hub.unwatch(changed);
        main.removeCallbacks(look);
        work.shutdown();
        if (awake != null && awake.isHeld()) awake.release();
        if (wifi != null && wifi.isHeld()) wifi.release();
        hub.serviceRunning = false;
        hub.release();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
