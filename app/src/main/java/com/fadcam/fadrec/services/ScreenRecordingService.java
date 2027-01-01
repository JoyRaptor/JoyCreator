package com.fadcam.fadrec.services;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.ScreenRecordingState;
import com.fadcam.fadrec.ui.AnnotationService;
import com.fadcam.media.OldRecorder;
import com.fadcam.media.RecorderSays;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Films the screen, also with the app away. What it is asked for are the intents named ..._SCREEN_... in {@link Constants},
 * what it tells the local broadcasts. The filming itself is {@link ScreenSession}, or the one before it
 * ({@link OldScreenWork}) for somebody who wants that. It lives as long as a take does, or while it stays ready for the next.
 */
public class ScreenRecordingService extends Service {

    private static final String TAG = "ScreenRecordingService";
    /** "Turn off" while staying ready. */
    public static final String ACTION_END_READY = "com.fadcam.ACTION_SCREEN_RECORDING_END_READY";

    /** How long a Start waits for the last film to be whole, from the press on: the same as the camera's. */
    private static final long WAITS_MS = 10_000, LOOKS_MS = 250;

    /** Tests only: what broke while a take was ended. */
    public static final List<Throwable> brokeForTest = new CopyOnWriteArrayList<>();
    /** Tests only: where ending the next take breaks, once: "webcam" or "take". */
    @Nullable public static volatile String breakForTest;

    /** What everybody who asks is told. */
    private volatile ScreenRecordingState recordingState = ScreenRecordingState.NONE;
    private volatile boolean shown;
    /** When the pause it is in began, on the elapsed clock; 0 when it is in none. */
    private volatile long pausedSince;

    @Nullable private ScreenWork work;
    /** A Start pressed while the last take still finished its file, and when that was ({@code elapsedRealtime}). */
    @Nullable private volatile Intent next;
    private long nextAt;
    private int last;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look;

    @Override public int onStartCommand(@Nullable Intent asked, int flags, int id) {
        last = id;
        String what = asked == null ? null : asked.getAction();
        if (what == null) {
            if (work == null && next == null) stopSelf(id);
            return START_NOT_STICKY;
        }
        boolean start = Constants.INTENT_ACTION_START_SCREEN_RECORDING.equals(what);
        if (start) FLog.d(TAG, "handleStartRecording: Starting screen recording");
        if (start || Constants.INTENT_ACTION_STOP_SCREEN_RECORDING.equals(what) || ACTION_END_READY.equals(what)) {
            forget();           // the person wants no take any more, or wants it from now on
        }
        if (start && work != null && work.leaving()) {
            next = asked;       // the last take still finishes its file
            nextAt = SystemClock.elapsedRealtime();
            main.postDelayed(look, LOOKS_MS);
        } else if (work != null) {
            work.command(asked);
        } else if (start || Constants.INTENT_ACTION_START_SCREEN_PREVIEW_ONLY.equals(what)) {
            begin(asked);
        } else {
            nothingRuns(what, asked);
            if (next == null) stopSelf(id);
        }
        return START_NOT_STICKY;        // there is no take to go on with after the app was ended
    }

    private void begin(@NonNull Intent asked) {
        OldRecorder.read(this);
        // The screen shown on a page with nothing filmed: no button leads here; kept because nothing of the old app goes
        // without the owner's yes. Only the recorder before ours knows how, so it is woken for it whichever is chosen.
        boolean onlyShown = Constants.INTENT_ACTION_START_SCREEN_PREVIEW_ONLY.equals(asked.getAction());
        work = OldRecorder.screen() || onlyShown ? new OldScreenWork(this) : new ScreenSession(this);
        work.command(asked);
    }

    /** Asked for while nothing is filmed: a button that did not know is told how it is. */
    private void nothingRuns(@NonNull String what, @NonNull Intent asked) {
        switch (what) {
            case Constants.INTENT_ACTION_PAUSE_SCREEN_RECORDING: FLog.w(TAG, "Cannot pause: not in progress"); break;
            case Constants.INTENT_ACTION_RESUME_SCREEN_RECORDING: FLog.w(TAG, "Cannot resume: not paused"); break;
            case Constants.INTENT_ACTION_STOP_SCREEN_RECORDING: FLog.w(TAG, "No recording in progress"); break;
            case Constants.INTENT_ACTION_SET_SCREEN_RECORDING_MUTE:
                muted(asked.getBooleanExtra(Constants.EXTRA_SCREEN_RECORDING_MUTED, false));
                break;
            default: break;
        }
        if (Constants.INTENT_ACTION_QUERY_SCREEN_RECORDING_STATE.equals(what)) tellState();
    }

    // ---- from the take, on any thread

    /** It is over and its film whole. {@code stays}: Android's yes is kept for the next take. */
    void done(@NonNull ScreenWork which, boolean stays) {
        if (which != work) return;
        if (!stays) work = null;
        if (next != null) {
            if (work == null) new ScreenNotice(this).waiting();
            look();
        } else if (!stays) {
            stopSelf(last);
        }
    }

    /** A Start waits for the last film: the notification stays. */
    boolean waits() { return next != null; }

    /** Something broke while a take was ended. It goes on ending; this keeps what it was. */
    void broke(@NonNull String where, @NonNull RuntimeException e) {
        FLog.e(TAG, "while stopping: " + where, e);
        if (brokeForTest.size() < 50) brokeForTest.add(e);
    }

    static void mayBreak(@NonNull String where) {
        if (!where.equals(breakForTest)) return;
        breakForTest = null;
        throw new IllegalStateException("made by the test: " + where);
    }

    /** Whether the Start that waits may begin, or is not wanted any more. Nobody is filmed by surprise. */
    private void look() {
        main.removeCallbacks(look);
        Intent again = next;
        if (again == null) return;
        // on the clock that also runs while the phone sleeps: a pocketed phone does not film when it is opened hours later
        if (SystemClock.elapsedRealtime() - nextAt > WAITS_MS) {
            RecorderSays.warn(this, R.string.record_refused_still_saving);
            drop();
        } else if (again.getBooleanExtra(Constants.EXTRA_SCREEN_RECORDING_FROM_WIDGET, false) && !AnnotationService.isRunning) {
            drop();         // pressed on the widget, and the widget was closed after it
        } else if ((work == null || !work.leaving()) && !locked()) {
            forget();
            if (work == null) begin(again);
            else work.command(again);
        } else {
            main.postDelayed(look, LOOKS_MS);
        }
    }

    private void forget() {
        next = null;
        main.removeCallbacks(look);
    }

    private void drop() {
        forget();
        if (work != null) return;
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf(last);
    }

    /** The screen is off, or what is on it is the lock. */
    private boolean locked() {
        PowerManager p = getSystemService(PowerManager.class);
        KeyguardManager k = getSystemService(KeyguardManager.class);
        return p != null && !p.isInteractive() || k != null && k.isKeyguardLocked();
    }

    void now(@NonNull ScreenRecordingState state) {
        if (state != ScreenRecordingState.PAUSED) pausedSince = 0L;
        else if (recordingState != state) pausedSince = SystemClock.elapsedRealtime();
        recordingState = state;
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(this);
        p.setScreenRecordingState(state.name());
        p.setScreenRecordingInProgress(state != ScreenRecordingState.NONE);
    }

    /** The film is also shown on a page of the app. */
    void shown(boolean yes) { shown = yes; }

    void tell(@NonNull Intent i) { LocalBroadcastManager.getInstance(this).sendBroadcast(i); }

    void tellState() {
        tell(new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_STATE_CALLBACK).putExtra("recordingState", recordingState.name())
                .putExtra(Constants.EXTRA_SCREEN_PREVIEW_ONLY_ACTIVE, false).putExtra(Constants.EXTRA_SCREEN_PREVIEW_ENABLED, shown)
                // the start is moved on by every pause when it ends, so these two are the whole clock
                .putExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, SharedPreferencesManager.getInstance(this)
                        .sharedPreferences.getLong("screen_recording_start_time", 0L))
                .putExtra(Constants.INTENT_EXTRA_RECORDING_PAUSE_STARTED_AT, pausedSince));
    }

    void muted(boolean on) {
        SharedPreferencesManager.getInstance(this).setScreenRecordingMuted(on);
        tell(new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_MUTE_CHANGED).putExtra(Constants.EXTRA_SCREEN_RECORDING_MUTED, on));
    }

    /** What the notification is right now. */
    private Notification createNotification() { return new ScreenNotice(this).film(recordingState, SystemClock.elapsedRealtime()); }

    @Override public void onDestroy() {
        ScreenWork w = work;
        work = null;
        if (next != null) RecorderSays.warn(this, R.string.record_refused_still_saving);
        forget();
        if (w != null) w.over();
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent i) { return null; }
}
