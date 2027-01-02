package com.fadcam.services;

import android.Manifest;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import cc.joycreator.record.CameraSession;
import cc.joycreator.record.CameraWork;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.media.OldRecorder;
import com.fadcam.media.RecorderSays;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Films with one camera, also with the app away. This is the service Android knows, under the name every screen, widget and
 * shortcut starts; what it is asked for are the intents named in {@link com.fadcam.Constants}. The work itself is done by a
 * {@link CameraWork}: today the recorder that was there before ours ({@link OldCameraWork}), whose film, file and drawing
 * parts are ours unless the old recorder is ticked. Our own ({@link CameraSession}) is being built beside it.
 */
public class RecordingService extends Service {

    /** An idle picture asked for with this shows the whole stamp, its speed, compass, noise and weather too. */
    public static final String EXTRA_STAMP_SENSES = "STAMP_SENSES";
    /** The picture before a take shows all the camera sees, with the film in the middle of it. */
    public static final String EXTRA_SHOW_ALL = "SHOW_ALL";

    /** As in {@link OldCameraWork}. */
    private static final int NOTICE = 1;
    /** A film closed sooner than this changes no words: they would only flicker. */
    private static final long WORDS_AFTER_MS = 500;
    /** The recorder waits just under a minute at most for its encoders and the storage; what the storage still has then gets another. */
    static final long CLOSES_AT_MOST_MS = 120_000;

    /** A take asked for out of sight (Remote, another phone) waits this long for the film to be closed: later nobody expects it any more. */
    private static final long WAITS_AT_MOST_MS = 10_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable words = this::sayClosing;
    private final Runnable enough = () -> {
        FLog.w("RecordingService", "the film is not closed after two minutes: the service no longer waits for it");
        closed();
    };
    private final Runnable tooLate = () -> dropNext(R.string.record_refused_still_saving);
    @Nullable private CameraWork work;
    /** What is said while the last take's film is being closed; null when none is. Till then Android must not end the app. */
    @Nullable private volatile Notification closing;
    /** The work would have ended the service by now; it ends with the film. */
    private volatile boolean ends;
    /** This service is ending, and whatever is asked goes on to the next. */
    private boolean going;
    /** A take asked for from outside the app while it waits to end. */
    @Nullable private Intent next;
    /** One waits: nothing films yet, and a Stop from anywhere must still reach it. */
    private static volatile boolean waits;
    /** The phone was lit and open when it was asked for: locked since, nobody expects to be filmed. */
    private boolean wasOpen;
    private int last;

    /** The films of services that ended for a new one, still being closed. The service that is there now stays for them (CAP-twoclosing). Main thread only. */
    private static final Map<RecordingService, Notification> older = new LinkedHashMap<>();
    @Nullable private static RecordingService now;
    /** For them: a service that ends lets go of its own. */
    @Nullable private static PowerManager.WakeLock awake;
    /** It is this service's own film that is being closed. */
    private boolean mine;
    /** Android has ended this service; the film it began may still be closing. */
    private boolean gone;

    @Override public void onCreate() {
        super.onCreate();
        now = this;
        OldRecorder.read(this);
        // Ours only where a test asks for it, and never with the old recorder ticked: it cannot do all the old body does yet.
        work = !OldRecorder.camera() && CameraSession.chosen(this) ? new CameraSession(this) : new OldCameraWork(this);
    }

    @Override public int onStartCommand(@Nullable Intent asked, int flags, int id) {
        last = id;
        String what = asked == null ? null : asked.getAction();
        boolean take = Constants.INTENT_ACTION_START_RECORDING.equals(what);
        // The take that waits is meant; the film before it goes on closing. The work hears it too: it may be about to start its own take again.
        if (Constants.INTENT_ACTION_STOP_RECORDING.equals(what) && next != null) takeBack();
        boolean unseen = take && closing != null && !onScreen();
        // Only the closing film still needs this service, and a new one would leave it alone: no picture till it is closed, Capture asks again.
        if (!going && closing != null && ends && Constants.INTENT_ACTION_START_PREVIEW_ONLY.equals(what)) return START_STICKY;
        if (going || unseen || closing != null && ends && take) {
            if (!unseen || going) return afresh(asked, take);
            if (next == null) main.postDelayed(tooLate, WAITS_AT_MOST_MS);     // pressed twice it is still one take
            wasOpen = open();
            waits = true;
            next = asked;           // out of sight Android may not let another service begin: this one goes on when the film is closed
            answer();
            return START_STICKY;
        }
        if (take && !mine) forgetClosing();      // the take's own notification serves for the older film too
        CameraWork w = work;
        if (w != null) return w.command(asked, flags, id);
        stopSelf(id);
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        gone = true;
        if (now == this) now = null;
        if (!older.containsKey(this)) forgetClosing();      // the two minutes for its film go on without it
        forgetNext();
        CameraWork w = work;
        work = null;
        if (w != null) w.over();
        super.onDestroy();
    }

    // ---- a film being closed (CAP-leaveclose). Without its notification, and with Capture left, Android may end the app over it.

    /** The take is over, its film is not: {@code n} takes the place of the take's notification until {@link #closed}. */
    void closing(@NonNull Notification n) {
        forgetClosing();
        if (work == null) {         // Android is ending this service itself: nothing can be held
            stopForeground(true);
            return;
        }
        closing = n;
        mine = true;
        ends = false;
        main.postDelayed(words, WORDS_AFTER_MS);
        main.postDelayed(enough, CLOSES_AT_MOST_MS);
    }

    /** The film is closed, or could not be. */
    void closed() {
        if (older.remove(this) != null) {
            mine = false;
            olderClosed();
            return;
        }
        if (closing == null) return;
        mine = false;
        main.removeCallbacks(enough);
        if (!older.isEmpty()) return;       // notification and service stay for the film before this one
        forgetClosing();
        if (wasOpen && !open()) dropNext(R.string.record_next_dark);
        Intent asked = next;
        forgetNext();
        if (asked != null && work != null) {
            work.command(asked, 0, last);
            return;
        }
        endNotice(true);
        NotificationManagerCompat.from(this).cancel(NOTICE);
        if (ends) stopSelf(last);
    }

    /** The film of a service that is gone is closed. */
    private static void olderClosed() {
        if (!older.isEmpty()) return;
        if (awake != null && awake.isHeld()) awake.release();
        if (now != null && !now.mine) now.closed();
    }

    /** Whether a film still needs this service, its own or an older one. */
    private boolean held() {
        if (!mine && older.isEmpty()) return false;
        if (closing == null) {
            if (older.isEmpty()) return false;
            closing = older.values().iterator().next();
            answer();
        }
        return true;
    }

    /** This service ends over its film: the next one looks after it, and the phone stays awake for it as long as it may take. */
    private void handOver() {
        older.put(this, closing);
        main.removeCallbacks(words);
        closing = null;
        if (awake == null) {
            awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FadCam:RecordingService");
            awake.setReferenceCounted(false);       // one for all of them; asked for again, its time begins anew
        }
        awake.acquire(CLOSES_AT_MOST_MS);
    }

    /** The work has nothing more to do. Of a service that is gone it is its last step: what Android shows now belongs to another. */
    void end(int id) {
        if (gone) return;
        if (held()) ends = true;
        else stopSelf(id);
    }

    void endNotice(boolean remove) {
        if (gone) return;
        if (held()) sayClosing();
        else stopForeground(remove);
    }

    private void forgetClosing() {
        closing = null;
        main.removeCallbacks(words);
        main.removeCallbacks(enough);
    }

    private void forgetNext() {
        next = null;
        waits = false;
        main.removeCallbacks(tooLate);
    }

    private void dropNext(int why) {
        if (next == null) return;
        takeBack();
        RecorderSays.warn(this, why);
    }

    private void takeBack() {
        forgetNext();
        sayClosing();
        sendBroadcast(new Intent(Constants.BROADCAST_ON_RECORDING_STOPPED).putExtra(Constants.EXTRA_RECORDING_SUCCESS, false)
                .setPackage(getPackageName()));         // the button that asked is told that nothing films
    }

    /** What is said while the film closes; while a take waits for it, that too, with a Stop that takes it back. */
    @Nullable private Notification notice() {
        Notification n = closing;
        if (n == null || next == null) return n;
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_RECORDING),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Notification.Builder.recoverBuilder(this, n.clone()).addAction(new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.stop_rounded), getString(R.string.button_stop), stop).build());
        // Somebody who gave the notification other words keeps them.
        if (SharedPreferencesManager.NOTIFICATION_PRESET_DEFAULT.equals(SharedPreferencesManager.getInstance(this).getNotificationPreset())) {
            b.setContentText(getString(R.string.record_next_waits));
        }
        return b.build();
    }

    private void sayClosing() {
        Notification n = notice();
        if (n != null && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED)) NotificationManagerCompat.from(this).notify(NOTICE, n);
    }

    /** Somebody is back while the film closes: this service ends and a new one films, as it is after every take that was left. */
    private int afresh(@Nullable Intent asked, boolean take) {
        if (!going) {
            forgetNext();
            if (take) answer();
            going = true;
            if (mine) handOver();
            else forgetClosing();
            stopSelf();
        }
        try {
            if (take) ContextCompat.startForegroundService(this, asked);
            else if (asked != null) startService(asked);
        } catch (RuntimeException e) {
            FLog.e("RecordingService", "what was asked could not be passed on", e);
            if (take) {
                takeBack();
                RecorderSays.warn(this, R.string.camera_resources_cooldown);
            }
        }
        return START_NOT_STICKY;
    }

    /** Android ends an app that is asked for a take and never answers with a notification. */
    private void answer() {
        Notification n = notice();
        if (n == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTICE, n, getForegroundServiceType());
            else startForeground(NOTICE, n);
        } catch (RuntimeException e) {
            FLog.w("RecordingService", "Android would not take the notification", e);
        }
    }

    /** A take was asked for and begins when the last film is closed. */
    public static boolean takeWaits() { return waits; }

    private boolean open() {
        return getSystemService(PowerManager.class).isInteractive() && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private static boolean onScreen() {
        ActivityManager.RunningAppProcessInfo me = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(me);
        return me.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    @Nullable @Override public IBinder onBind(Intent i) { return null; }
}