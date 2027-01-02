package com.fadcam.fadrec.services;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.ScreenRecordingState;
import com.fadcam.media.OldRecorder;
import com.fadcam.services.ClosingFilm;

/**
 * Films the screen, also with the app away. What it is asked for are the intents named ..._SCREEN_... in {@link Constants},
 * what it tells the local broadcasts. The filming itself is {@link ScreenSession}, or the one before it
 * ({@link OldScreenWork}) for somebody who wants that. It lives as long as a take does, or while it stays ready for the next.
 */
public class ScreenRecordingService extends Service {

    private static final String TAG = "ScreenRecordingService";
    /** "Turn off" while staying ready. */
    public static final String ACTION_END_READY = "com.fadcam.ACTION_SCREEN_RECORDING_END_READY";

    /** What everybody who asks is told. */
    private volatile ScreenRecordingState recordingState = ScreenRecordingState.NONE;
    private volatile boolean shown;
    /** When the pause it is in began, on the elapsed clock; 0 when it is in none. */
    private volatile long pausedSince;

    @Nullable private ScreenWork work;
    @Nullable private Intent next;
    private volatile int last;
    /** Films of stopped takes that are still being written; whether the service stays for them alone; whether Android has ended it. */
    private int writing;
    private boolean goes, gone;

    @Override public int onStartCommand(@Nullable Intent asked, int flags, int id) {
        last = id;
        String what = asked == null ? null : asked.getAction();
        if (what == null) {
            if (work == null) letGo();
            return START_NOT_STICKY;
        }
        boolean start = Constants.INTENT_ACTION_START_SCREEN_RECORDING.equals(what);
        if (start) FLog.d(TAG, "handleStartRecording: Starting screen recording");
        boolean shows = Constants.INTENT_ACTION_START_SCREEN_PREVIEW_ONLY.equals(what);
        if (start || shows) synchronized (this) { goes = false; }       // from here on the new take decides how long it stays
        if (start && work != null && work.leaving()) {
            next = asked;       // the last take still finishes its file
        } else if (work != null) {
            work.command(asked);
        } else if (start || shows) {
            begin(asked);
        } else {
            nothingRuns(what, asked);
            letGo();
        }
        if (goes()) letGo();        // it was told to go while this was on its way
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
        Intent again = next;
        next = null;
        if (again != null) {
            if (work == null) begin(again);
            else work.command(again);
        } else if (!stays) {
            letGo();
        }
    }

    /** The film of a take that is stopped now: the service stays until it is written, or nobody waits for it any longer. */
    @NonNull ClosingFilm closes(@Nullable com.fadcam.services.EmptyTake take) {
        // The phone stays awake for it, its screen may go off. Android itself lets go after the two minutes, whatever goes wrong here.
        PowerManager.WakeLock awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FadCam:ScreenFilmCloses");
        awake.setReferenceCounted(false);
        awake.acquire(ClosingFilm.AT_MOST_MS);
        ClosingFilm film = new ClosingFilm(this, take).whenOver(() -> {
            awake.release();
            synchronized (this) { writing--; }
            if (goes()) letGo();
        });
        synchronized (this) { writing++; }
        return film;
    }

    private synchronized boolean goes() { return goes; }

    /** Nothing is filmed and nothing stays ready. It goes, but not over a film that is still being written: Android may then end the app. */
    void letGo() {
        synchronized (this) {
            if (gone) return;
            goes = true;
            if (writing > 0) {
                new ScreenNotice(this).show(ScreenRecordingState.STOPPING, 0);
                return;
            }
        }
        if (stopSelfResult(last)) stopForeground(STOP_FOREGROUND_REMOVE);      // false: a new take is on its way here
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
        synchronized (this) { gone = true; }
        ScreenWork w = work;
        work = null;
        if (w != null) w.over();
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent i) { return null; }
}
