package com.fadcam.ui.capture;

import android.content.Context;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.ScreenRecordingState;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.motion.domain.trigger.CaptureTrigger;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.capture.voice.VoiceEngine;
import com.fadcam.utils.ServiceUtils;

/**
 * What one of our recorders is recording now, for a place that shows it and can stop it without opening Capture (the lobby).
 * It asks what the recorders already keep and changes nothing of theirs; a word left by one that broke off does not count.
 */
public final class Running {

    public enum What { CAMERA, SCREEN, VOICE }

    @NonNull public final What what;
    /** Stands still: paused, or ({@link #waits}) until something moves or is heard. */
    public final boolean paused, waits;
    /** How long it is, without its pauses; -1: not known (a screen film that stood still before anybody looked). */
    public final long ms;

    private Running(What what, boolean paused, boolean waits, long ms) {
        this.what = what;
        this.paused = paused;
        this.waits = waits;
        this.ms = ms;
    }

    /** When a screen film was last seen running, and when first at rest after that. Main thread. */
    private static long ranAt, stoodAt;

    /** Null: nothing is being recorded. Cheap while that is so: it may be asked every second. */
    @Nullable
    public static Running now(@NonNull Context c) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        long now = SystemClock.elapsedRealtime();
        if (p.isScreenRecordingInProgress() && ServiceUtils.isServiceRunning(c, ScreenRecordingService.class)) {
            boolean still = ScreenRecordingState.PAUSED.name().equals(p.getScreenRecordingState());
            long began = p.sharedPreferences.getLong("screen_recording_start_time", 0);
            if (!still) { ranAt = now; stoodAt = 0; }
            else if (stoodAt == 0 && now - ranAt < 2_500) stoodAt = now;       // the recorder keeps to itself since when it rests
            return new Running(What.SCREEN, still, false, began <= 0 || still && stoodAt == 0 ? -1 : Math.max(0, (still ? stoodAt : now) - began));
        }
        ranAt = stoodAt = 0;
        if (filming(c)) {
            boolean two = ServiceUtils.isServiceRunning(c, DualCameraRecordingService.class);
            if (two || ServiceUtils.isServiceRunning(c, RecordingService.class)) {
                long rests = p.sharedPreferences.getLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0);
                boolean waits = !two && CaptureTrigger.of(p.isMotionModeEnabled(), p.isSoundTriggerEnabled()) != CaptureTrigger.ALWAYS;
                return new Running(What.CAMERA, rests > 0, rests > 0 && waits, CaptureRule.elapsedMs(rests > 0, now,
                        p.sharedPreferences.getLong(Constants.PREF_RECORDING_START_TIME, 0), rests,
                        p.sharedPreferences.getLong(Constants.PREF_RECORDING_ACCUMULATED_PAUSED_DURATION, 0)));
            }
        }
        VoiceEngine v = VoiceEngine.atWork();
        return v == null ? null : new Running(What.VOICE, v.isPaused(), false, v.sessionMs());
    }

    /** A camera take is under way. The recorder's own word for that is off while the take is paused or waits for a sound. */
    static boolean filming(@NonNull Context c) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        return p.isRecordingInProgress() || p.sharedPreferences.getLong(Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0) > 0;
    }

    /** Stop and save, as that recorder's own button does. */
    public void stop(@NonNull Context c) {
        switch (what) {
            case SCREEN: new MediaProjectionHelper(c).stopScreenRecording(); break;
            case VOICE: VoiceEngine.get(c).stop(); break;
            default: CaptureCamera.stopRunning(c);
        }
    }

    /** Pause it, or let it go on, as that recorder's own button does. Not for one that {@link #waits}. */
    public void rest(@NonNull Context c, boolean rest) {
        switch (what) {
            case SCREEN:
                if (rest) new MediaProjectionHelper(c).pauseScreenRecording();
                else new MediaProjectionHelper(c).resumeScreenRecording();
                break;
            case VOICE:
                if (rest) VoiceEngine.get(c).pause();
                else VoiceEngine.get(c).record();
                break;
            default: CaptureCamera.restRunning(c, rest);
        }
    }

    /** Whoever opens Capture next finds it on the recorder that runs. */
    public void inFront(@NonNull Context c) {
        CaptureRule.Mode m = what == What.SCREEN ? CaptureRule.Mode.SCREEN : what == What.VOICE ? CaptureRule.Mode.AUDIO : CaptureRule.Mode.CAMERA;
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putString(CaptureFragment.PREF_MODE, m.key).apply();
    }
}
