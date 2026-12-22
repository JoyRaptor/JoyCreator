package com.fadcam.streaming;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.fadcam.FLog;
import com.fadcam.MainActivity;
import com.fadcam.R;

import java.io.IOException;

import cc.joycreator.net.LanAddress;
import cc.joycreator.remote.RemoteHttpServer;
import cc.joycreator.remote.RemoteRing;

/**
 * Remote, while it is on: keeps the page's server running with the screen off, and says so in a notice that shows the
 * address, how many are watching, and Turn off. Turned on only from this phone's own Remote screen.
 */
public class RemoteStreamService extends Service {

    private static final String TAG = "RemoteStreamService";
    private static final String CHANNEL = "remote_streaming_channel";
    private static final int NOTICE = 2001;
    private static final int FIRST_PORT = 8080, PORTS = 10;
    private static final long LOOK_MS = 3000L;

    private static final String COPY = "cc.joycreator.remote.COPY", OFF = "cc.joycreator.remote.OFF",
            QUIET = "cc.joycreator.remote.QUIET";

    private final IBinder binder = new LocalBinder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private RemoteRing ring;
    @Nullable private RemoteHttpServer server;
    private String shown;

    /** While Remote is on, every change of network looks again at "Trust this Wi-Fi". */
    @Nullable private ConnectivityManager.NetworkCallback trustWatch;

    private final Runnable look = new Runnable() {
        @Override
        public void run() {
            tell();
            main.postDelayed(this, LOOK_MS);
        }
    };

    public class LocalBinder extends Binder {
        public RemoteStreamService getService() {
            return RemoteStreamService.this;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ring = new RemoteRing(this);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.remote_card_title),
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(getString(R.string.remote_notice_channel));
            ch.setShowBadge(false);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        RemoteStreamManager.getInstance().setContext(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTICE, notice());                   // first of all, whatever was asked: Android insists
        String act = intent == null ? null : intent.getAction();
        if (OFF.equals(act)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (QUIET.equals(act)) ring.stop();
        if (COPY.equals(act) && getStreamUrl() != null) {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("address", getStreamUrl()));
        }
        if (server == null) {
            if (act != null || !open()) {                    // a button on an old notice must not turn Remote on
                stopSelf();
                return START_NOT_STICKY;
            }
            watchNetworkForTrust();
            RemoteStreamManager.getInstance().setStreamingEnabled(true);
            main.postDelayed(look, LOOK_MS);
        }
        tell();
        return START_STICKY;
    }

    private boolean open() {
        for (int port = FIRST_PORT; port < FIRST_PORT + PORTS; port++) {
            RemoteHttpServer s = new RemoteHttpServer(this, port, ring, () -> main.post(this::tell));
            try {
                s.start();
                server = s;
                getSharedPreferences("FadCamPrefs", MODE_PRIVATE).edit().putInt("stream_server_port", port).apply();
                return true;
            } catch (IOException e) {
                s.stop();                                    // another app has this one: try the next
            }
        }
        FLog.w(TAG, "No free port for Remote");
        return false;
    }

    private void watchNetworkForTrust() {
        RemoteAuthManager.getInstance(this).recheckTrust();
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (trustWatch != null || cm == null) return;
        ConnectivityManager.NetworkCallback watch = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onLinkPropertiesChanged(@NonNull Network n, @NonNull LinkProperties p) {
                RemoteAuthManager.getInstance(RemoteStreamService.this).recheckTrust();
            }
        };
        try {
            cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), watch);
            trustWatch = watch;
        } catch (RuntimeException e) {
            FLog.w(TAG, "Cannot watch the network; trust is still checked on every request");
        }
    }

    /** Android 15: this kind of service may run six hours a day; told to stop, it must, or the app is closed. */
    @Override
    public void onTimeout(int startId, int fgsType) {
        stopSelf();   // onDestroy stops the server
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (server != null) server.stop();
        server = null;
        ring.stop();
        if (trustWatch != null) {
            try {
                getSystemService(ConnectivityManager.class).unregisterNetworkCallback(trustWatch);
            } catch (RuntimeException ignored) {
                // already gone
            }
            trustWatch = null;
        }
        RemoteStreamManager.getInstance().setStreamingEnabled(false);
        stopForeground(true);
        super.onDestroy();
    }

    public boolean isServerRunning() {
        return server != null && server.isAlive();
    }

    /** "192.168.1.20:8080", or null while Remote is off or the phone is on no Wi-Fi. */
    @Nullable
    public String getDeviceIpWithPort() {
        String at = server == null ? null : LanAddress.now();
        return at == null ? null : at + ":" + server.getListeningPort();
    }

    @Nullable
    public String getStreamUrl() {
        String at = getDeviceIpWithPort();
        return at == null ? null : "http://" + at;
    }

    // ---- the notice ----

    /** Shown again only when its words change. */
    private void tell() {
        if (server == null) return;
        String now = words() + ring.ringing();
        if (now.equals(shown)) return;
        shown = now;
        getSystemService(NotificationManager.class).notify(NOTICE, notice());
    }

    private String words() {
        String at = getStreamUrl();
        if (at == null) return getString(server == null ? R.string.remote_notice_starting : R.string.remote_notice_no_wifi);
        int n = RemoteStreamManager.getInstance().watchers.now(SystemClock.elapsedRealtime());
        return n == 0 ? at : at + "  ·  " + getResources().getQuantityString(R.plurals.remote_watching, n, n);
    }

    private Notification notice() {
        Intent open = new Intent(this, MainActivity.class).putExtra("navigate_to_tab", 2)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
                .setContentTitle(getString(ring.ringing() ? R.string.remote_notice_ringing : R.string.remote_notice_on))
                .setContentText(words())
                .setSmallIcon(R.drawable.ic_broadcast_on_personal_24)
                .setContentIntent(PendingIntent.getActivity(this, 0, open,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW);
        if (ring.ringing()) b.addAction(0, getString(R.string.remote_notice_quiet), button(QUIET));
        b.addAction(0, getString(R.string.remote_card_copy_address), button(COPY));
        b.addAction(0, getString(R.string.remote_notice_off), button(OFF));
        return b.build();
    }

    private PendingIntent button(String act) {
        return PendingIntent.getService(this, 0, new Intent(this, RemoteStreamService.class).setAction(act),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
