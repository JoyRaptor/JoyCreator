package cc.joycreator.portal;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;
import com.fadcam.R;

/** Android wants a notice for as long as an app may see the screen. It says whether somebody looks, and has Stop. */
public final class PortalShowService extends Service {

    private static final String STOP = "cc.joycreator.portal.SHOW_STOP";
    private static final String RESULT = "result";
    private static final String DATA = "data";
    private static final String CHANNEL = "portal_show";
    private static final int ID = 7723;

    @Nullable private static PortalShowService live;

    static void begin(Context c, int result, Intent data) {
        try {
            ContextCompat.startForegroundService(c,
                    new Intent(c, PortalShowService.class).putExtra(RESULT, result).putExtra(DATA, data));
        } catch (RuntimeException e) {
            FLog.w("Portal", "showing the screen was refused: " + e.getClass().getSimpleName());
            PortalShow.of(c).no();
        }
    }

    /** Somebody looks now, or no longer. Any thread. */
    static void look(Context c) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (live != null) PortalShow.notices(c).notify(ID, live.notice());
        });
    }

    static void end(Context c) {
        new Handler(Looper.getMainLooper()).post(() -> c.stopService(new Intent(c, PortalShowService.class)));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel c = new NotificationChannel(CHANNEL, getString(R.string.portal_show_channel),
                    NotificationManager.IMPORTANCE_LOW);
            c.setShowBadge(false);
            PortalShow.notices(this).createNotificationChannel(c);
        }
        live = this;
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        PortalShow show = PortalShow.of(this);
        if (intent == null || STOP.equals(intent.getAction())) {
            show.stop();
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            ServiceCompat.startForeground(this, ID, notice(), Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION : 0);
            Intent data = intent.getParcelableExtra(DATA);
            MediaProjection p = data == null ? null
                    : ((MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE))
                            .getMediaProjection(intent.getIntExtra(RESULT, 0), data);
            if (p == null) throw new IllegalStateException("no projection");
            show.yes(p);
        } catch (RuntimeException e) {
            FLog.e("Portal", "the screen cannot be shown", e);
            show.no();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private Notification notice() {
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, PortalShowService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 6, PortalActivity.intent(this), PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle(getString(PortalShow.of(this).watched()
                        ? R.string.portal_show_on : R.string.portal_show_ready))
                .setOngoing(true)
                .setSilent(true)
                .setShowWhen(false)
                .setContentIntent(open)
                .addAction(0, getString(R.string.portal_show_stop), stop);
        if (PortalHands.live() == null) {
            b.addAction(0, getString(R.string.portal_hands_action), PendingIntent.getActivity(this, 7,
                    PortalShow.handsSettings(), PendingIntent.FLAG_IMMUTABLE));
        }
        return b.build();
    }

    @Override
    public void onDestroy() {
        live = null;
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
