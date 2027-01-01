package com.fadcam.services;

import android.Manifest;
import android.app.ActivityManager;
import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import cc.joycreator.record.CameraSession;
import cc.joycreator.record.CameraWork;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.media.OldRecorder;
import com.fadcam.media.RecorderSays;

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
    private static final long CLOSES_AT_MOST_MS = 120_000;

    /** A take asked for out of sight (Remote, another phone) waits this long for the film to be closed: later nobody expects it any more. */
    private static final long WAITS_AT_MOST_MS = 10_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable words = this::sayClosing;
    private final Runnable enough = () -> {
        FLog.w("RecordingService", "the film is not closed after two minutes: the service no longer waits for it");
        closed();
    };
    private final Runnable tooLate = this::dropNext;
    @Nullable private CameraWork work;
    /** What is said while the last take's film is being closed; null when none is. Till then Android must not end the app. */
    @Nullable private volatile Notification closing;
    /** The work would have ended the service by now; it ends with the film. */
    private volatile boolean ends;
    /** This service is ending, and whatever is asked goes on to the next. */
    private boolean going;
    /** A take asked for from outside the app while it waits to end. */
    @Nullable private Intent next;
    private int last;

    @Override public void onCreate() {
        super.onCreate();
        OldRecorder.read(this);
        // Ours only where a test asks for it, and never with the old recorder ticked: it cannot do all the old body does yet.
        work = !OldRecorder.camera() && CameraSession.chosen(this) ? new CameraSession(this) : new OldCameraWork(this);
    }

    @Override public int onStartCommand(@Nullable Intent asked, int flags, int id) {
        last = id;
        String what = asked == null ? null : asked.getAction();
        boolean take = Constants.INTENT_ACTION_START_RECORDING.equals(what);
        if (Constants.INTENT_ACTION_STOP_RECORDING.equals(what)) forgetNext();
        boolean unseen = take && closing != null && !onScreen();
        if (going || unseen || closing != null && ends && (take || Constants.INTENT_ACTION_START_PREVIEW_ONLY.equals(what))) {
            if (!unseen || going) return afresh(asked, take);
            if (next == null) main.postDelayed(tooLate, WAITS_AT_MOST_MS);     // pressed twice it is still one take
            next = asked;           // out of sight Android may not let another service begin: this one goes on when the film is closed
            answer();
            return START_STICKY;
        }
        CameraWork w = work;
        if (w != null) return w.command(asked, flags, id);
        stopSelf(id);
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        forgetClosing();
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
        ends = false;
        main.postDelayed(words, WORDS_AFTER_MS);
        main.postDelayed(enough, CLOSES_AT_MOST_MS);
    }

    /** The film is closed, or could not be. */
    void closed() {
        if (closing == null) return;
        forgetClosing();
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

    /** The work has nothing more to do. */
    void end(int id) {
        if (closing == null) stopSelf(id);
        else ends = true;
    }

    void endNotice(boolean remove) {
        if (closing == null) stopForeground(remove);
        else sayClosing();
    }

    private void forgetClosing() {
        closing = null;
        main.removeCallbacks(words);
        main.removeCallbacks(enough);
    }

    private void forgetNext() {
        next = null;
        main.removeCallbacks(tooLate);
    }

    private void dropNext() {
        if (next == null) return;
        forgetNext();
        RecorderSays.warn(this, R.string.camera_resources_cooldown);
        sendBroadcast(new Intent(Constants.BROADCAST_ON_RECORDING_STOPPED).putExtra(Constants.EXTRA_RECORDING_SUCCESS, false)
                .setPackage(getPackageName()));         // the button that asked is told that nothing films
    }

    private void sayClosing() {
        Notification n = closing;
        if (n != null && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED)) NotificationManagerCompat.from(this).notify(NOTICE, n);
    }

    /** Somebody is back while the film closes: this service ends and a new one films, as it is after every take that was left. */
    private int afresh(@Nullable Intent asked, boolean take) {
        if (!going) {
            if (take) answer();
            going = true;
            forgetClosing();
            stopSelf();
        }
        try {
            if (take) ContextCompat.startForegroundService(this, asked);
            else if (asked != null) startService(asked);
        } catch (RuntimeException e) {
            FLog.e("RecordingService", "what was asked could not be passed on", e);
        }
        return START_NOT_STICKY;
    }

    /** Android ends an app that is asked for a take and never answers with a notification. */
    private void answer() {
        Notification n = closing;
        if (n == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTICE, n, getForegroundServiceType());
            else startForeground(NOTICE, n);
        } catch (RuntimeException e) {
            FLog.w("RecordingService", "Android would not take the notification", e);
        }
    }

    private static boolean onScreen() {
        ActivityManager.RunningAppProcessInfo me = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(me);
        return me.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    @Nullable @Override public IBinder onBind(Intent i) { return null; }
}