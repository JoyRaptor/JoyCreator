package com.fadcam.ui.capture;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.ScreenRecordingState;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.utils.ServiceUtils;

/**
 * The Capture screen's line to the screen recorder: Android's consent (reused within a session where Android
 * allows it), start / pause / resume / stop through {@link MediaProjectionHelper}, and its state from the local
 * broadcasts, exactly as the classic screen-recording home does (FadRecHomeFragment).
 */
final class CaptureScreen {

    private static final String TAG = "CaptureScreen";

    ScreenRecordingState state = ScreenRecordingState.NONE;
    /** Times on the elapsed clock; the recorder's answer brings them right, between answers pauses are summed here. */
    long startedAt, pauseStartedAt, pausedTotal;

    private final CaptureCamera.Listener listener;
    private boolean registered;
    private boolean forceNoAudio;
    private boolean asking;   // Android's question is on its way or open

    CaptureScreen(@NonNull CaptureCamera.Listener listener) {
        this.listener = listener;
    }

    boolean live() {
        return state == ScreenRecordingState.IN_PROGRESS || state == ScreenRecordingState.PAUSED;
    }

    /** Nobody told this page what happened while it was away: a take stopped meanwhile (the lobby, the notification) is over here too. */
    void catchUp(@NonNull Context c) {
        if (!live() || SharedPreferencesManager.getInstance(c).isScreenRecordingInProgress()) return;
        state = ScreenRecordingState.NONE;
        startedAt = pauseStartedAt = pausedTotal = 0L;
    }

    boolean paused() {
        return state == ScreenRecordingState.PAUSED;
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String a = intent.getAction();
            if (a == null) return;
            long now = SystemClock.elapsedRealtime();
            switch (a) {
                case Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED: {
                    long s = intent.getLongExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, 0L);
                    state = ScreenRecordingState.IN_PROGRESS;
                    startedAt = s > 0L ? s : now;
                    pauseStartedAt = pausedTotal = 0L;
                    break;
                }
                case Constants.BROADCAST_ON_SCREEN_RECORDING_PAUSED:
                    if (state != ScreenRecordingState.PAUSED) pauseStartedAt = now;
                    state = ScreenRecordingState.PAUSED;
                    break;
                case Constants.BROADCAST_ON_SCREEN_RECORDING_RESUMED:
                    if (state == ScreenRecordingState.PAUSED && pauseStartedAt > 0L) pausedTotal += now - pauseStartedAt;
                    pauseStartedAt = 0L;
                    state = ScreenRecordingState.IN_PROGRESS;
                    break;
                case Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED:
                    state = ScreenRecordingState.NONE;
                    startedAt = pauseStartedAt = pausedTotal = 0L;
                    break;
                case Constants.BROADCAST_ON_SCREEN_RECORDING_STATE_CALLBACK: {
                    ScreenRecordingState s = parse(intent.getStringExtra("recordingState"));
                    if (s == ScreenRecordingState.NONE) {
                        startedAt = pauseStartedAt = pausedTotal = 0L;
                    } else if (intent.getLongExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, 0L) > 0L) {
                        // The recorder's own clock. This page may have been away while the take was paused or went on.
                        startedAt = intent.getLongExtra(Constants.INTENT_EXTRA_RECORDING_START_TIME, 0L);
                        pauseStartedAt = intent.getLongExtra(Constants.INTENT_EXTRA_RECORDING_PAUSE_STARTED_AT, 0L);
                        pausedTotal = 0L;       // already taken out of the start
                        if (s == ScreenRecordingState.PAUSED && pauseStartedAt <= 0L) pauseStartedAt = now;
                    } else if (startedAt <= 0L) {
                        startedAt = now;      // joined a take already running: count from now (no start time sent)
                        if (s == ScreenRecordingState.PAUSED) pauseStartedAt = now;
                    }
                    state = s;
                    break;
                }
                case Constants.BROADCAST_ON_SCREEN_RECORDING_MUTE_CHANGED:
                    break;
                default:
                    return;
            }
            listener.onCameraChanged();
        }
    };

    private static ScreenRecordingState parse(@Nullable String name) {
        if (name == null) return ScreenRecordingState.NONE;
        try {
            return ScreenRecordingState.valueOf(name);
        } catch (IllegalArgumentException e) {
            return ScreenRecordingState.NONE;
        }
    }

    void register(@NonNull Context c) {
        if (registered) return;
        IntentFilter f = new IntentFilter();
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_STARTED);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_STOPPED);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_PAUSED);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_RESUMED);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_STATE_CALLBACK);
        f.addAction(Constants.BROADCAST_ON_SCREEN_RECORDING_MUTE_CHANGED);
        LocalBroadcastManager.getInstance(c).registerReceiver(receiver, f);
        registered = true;
    }

    void unregister(@NonNull Context c) {
        if (!registered) return;
        LocalBroadcastManager.getInstance(c).unregisterReceiver(receiver);
        registered = false;
    }

    void query(@NonNull Context c) {
        if (!ServiceUtils.isServiceRunning(c, ScreenRecordingService.class)) {
            state = ScreenRecordingState.NONE;
            startedAt = pauseStartedAt = pausedTotal = 0L;
            listener.onCameraChanged();
            return;
        }
        try {
            c.startService(new Intent(c, ScreenRecordingService.class)
                    .setAction(Constants.INTENT_ACTION_QUERY_SCREEN_RECORDING_STATE));
        } catch (Exception e) {
            FLog.w(TAG, "query: " + e.getMessage());
        }
    }

    /**
     * Start a screen take: the session's consent when Android lets it be reused, otherwise Android's consent
     * screen through {@code consent} (its answer comes back to {@link #onConsent}). Without the microphone the
     * take records muted rather than failing, and says so.
     */
    void start(@NonNull Context c, @NonNull ActivityResultLauncher<Intent> consent) {
        MediaProjectionHelper helper = new MediaProjectionHelper(c);
        if (!helper.isAvailable()) {
            JoyToast.error(c, R.string.capture_ui_screen_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        String source = SharedPreferencesManager.getInstance(c).getScreenRecordingAudioSource();
        boolean wantsMic = Constants.AUDIO_SOURCE_MIC.equals(source) || Constants.AUDIO_SOURCE_INTERNAL.equals(source);
        forceNoAudio = wantsMic && ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED;
        if (forceNoAudio) JoyToast.makeText(c, R.string.capture_ui_screen_muted, Toast.LENGTH_LONG).show();
        Intent reusable = MediaProjectionHelper.reusableGrant();
        if (reusable != null) {
            helper.startScreenRecording(Activity.RESULT_OK, reusable, forceNoAudio);
            return;
        }
        if (asking) return;   // a second tap before Android's question covers the button asked it twice
        Intent ask = helper.createScreenCaptureIntent();
        if (ask == null) {
            JoyToast.error(c, R.string.capture_ui_screen_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            asking = true;
            consent.launch(ask);
        } catch (Exception e) {
            asking = false;
            FLog.w(TAG, "consent: " + e.getMessage());
        }
    }

    void onConsent(@NonNull Context c, int resultCode, @Nullable Intent data) {
        asking = false;
        if (resultCode != Activity.RESULT_OK || data == null) return;
        new MediaProjectionHelper(c).startScreenRecording(Activity.RESULT_OK, data, forceNoAudio);
    }

    /** The take has sound that can be muted. */
    boolean hears(@NonNull Context c) {
        return !Constants.AUDIO_SOURCE_NONE.equals(SharedPreferencesManager.getInstance(c).getScreenRecordingAudioSource())
                && ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    boolean muted(@NonNull Context c) { return SharedPreferencesManager.getInstance(c).isScreenRecordingMuted(); }

    /** For the rest of this take, or until it is pressed again. */
    void mute(@NonNull Context c, boolean on) { new MediaProjectionHelper(c).setScreenRecordingMuted(on); }

    void stop(@NonNull Context c) { new MediaProjectionHelper(c).stopScreenRecording(); }

    void pause(@NonNull Context c) { new MediaProjectionHelper(c).pauseScreenRecording(); }

    void resume(@NonNull Context c) { new MediaProjectionHelper(c).resumeScreenRecording(); }
}
