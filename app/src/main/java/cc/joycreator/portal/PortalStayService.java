package cc.joycreator.portal;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;
import com.fadcam.R;

/**
 * "Stay connected": one quiet notice that keeps the engine running while Joy Portal is closed, so the owner's own
 * devices can reach this phone. Off until he turns it on. It holds no lock while nothing moves. Its service type is
 * "special use" (a permission the app already has), because Android 15 ends a data-sync service after six hours.
 */
public final class PortalStayService extends Service {

    private static final String OFF = "cc.joycreator.portal.STAY_OFF";
    private static final String PREFS = "portal_stay";
    private static final String ON = "on";
    private static final String CHANNEL = "portal_stay";
    private static final int ID = 7721;
    private static final long LOOK_MS = 5_000;
    private static final long OPENED_MS = 1_500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look;
    private PortalHub hub;
    private PowerManager.WakeLock awake;
    @Nullable private WifiManager.WifiLock wifi;

    static boolean on(Context c) {
        return c.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(ON, false);
    }

    /** The owner's switch. */
    static void set(Context c, boolean on) {
        c.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(ON, on).apply();
        if (on) begin(c);
        else c.stopService(new Intent(c, PortalStayService.class));
    }

    /** Start it if the switch is on. Android may refuse from the background: then it waits for the next opening. */
    static void begin(Context c) {
        if (!on(c)) return;
        try {
            ContextCompat.startForegroundService(c, new Intent(c, PortalStayService.class));
        } catch (RuntimeException e) {
            FLog.w("Portal", "stay connected could not start: " + e.getClass().getSimpleName());
        }
    }

    /**
     * Joy Creator came to the front, whatever room it shows. After a restart of the phone or a force stop his other
     * devices reach it from then on, and Joy Portal is connected already when he opens it. A little later, so that
     * the start of the app itself is not slowed down; from the background Android would refuse it.
     */
    public static void appOpened(androidx.fragment.app.FragmentActivity a) {
        if (!on(a)) return;
        a.getWindow().getDecorView().postDelayed(() -> {
            if (a.getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) begin(a);
        }, OPENED_MS);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        hub = PortalHub.of(this);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel c = new NotificationChannel(CHANNEL, getString(R.string.portal_stay_channel),
                    NotificationManager.IMPORTANCE_LOW);
            c.setShowBadge(false);
            getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
        awake = ((PowerManager) getSystemService(POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "joyportal:stay");
        awake.setReferenceCounted(false);
        WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (w != null) {
            wifi = w.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "joyportal:stay");
            wifi.setReferenceCounted(false);
        }
        hub.watch(look);
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        if (intent != null && OFF.equals(intent.getAction())) {
            set(this, false);
            return START_NOT_STICKY;
        }
        try {
            ServiceCompat.startForeground(this, ID, notice(),
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                            ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0);
        } catch (RuntimeException e) {
            FLog.w("Portal", "stay connected was refused: " + e.getClass().getSimpleName());
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!on(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        hub.stay(true);
        PortalAutoCopy.stayed(this, true);
        // Any command starts the engine. If it cannot start, the notice must not say it is connected.
        new Thread(() -> {
            String said = hub.engine.command("{\"cmd\":\"devices\",\"args\":{}}");
            if (said.contains("\"ok\":false")) main.post(this::stopSelf);
        }, "portal-stay").start();
        look();
        return START_STICKY;
    }

    /** Awake and on fast Wi-Fi only while something moves. */
    private void look() {
        main.removeCallbacks(look);
        if (hub.jobs.busy(PortalHub.now())) {
            awake.acquire(10 * 60 * 1000L);
            if (wifi != null && !wifi.isHeld()) wifi.acquire();
            main.postDelayed(look, LOOK_MS);
        } else {
            unlock();
        }
    }

    private void unlock() {
        if (awake.isHeld()) awake.release();
        if (wifi != null && wifi.isHeld()) wifi.release();
    }

    private Notification notice() {
        PendingIntent open = PendingIntent.getActivity(this, 0, PortalActivity.intent(this),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent off = PendingIntent.getService(this, 2,
                new Intent(this, PortalStayService.class).setAction(OFF), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent add = PendingIntent.getActivity(this, 3,
                new Intent(this, PortalAddActivity.Read.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
                .setContentTitle(getString(R.string.portal_stay_notice))
                .setOngoing(true)
                .setSilent(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(open)
                .addAction(0, getString(R.string.portal_tile), add)
                .addAction(0, getString(R.string.portal_stay_off), off)
                .build();
    }

    @Override
    public void onDestroy() {
        hub.unwatch(look);
        main.removeCallbacks(look);
        unlock();
        PortalAutoCopy.stayed(this, false);
        hub.stay(false);
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
