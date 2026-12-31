package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;

/**
 * STATE walk, the take's notification, with the app out of sight: a take of the camera carried on and stopped from it, a take of
 * the screen paused, carried on and stopped from it. Each film has all that was filmed, is in the Library and plays. Pausing a take
 * of the camera from it is a walk of its own.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class StateWalkNoticeTest extends StateWalkMoreHands {

    @After public void noTakeLeft() {
        if (rig == null || !prefs.isScreenRecordingInProgress()) return;
        main(() -> {
            new MediaProjectionHelper(rig.app).stopScreenRecording();
            return null;
        });
        sleep(4000);
    }

    @Test public void a_cameraCarriedOnAndStopped() throws Exception {
        cameraRoom();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 6);
        hit(R.id.capture_pause);
        until("paused", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        sleep(1500);
        int at = clock();
        home();
        shade(word(R.string.notification_video_recording_paused_description));
        press(word(R.string.button_resume));
        until("the notification says it films", 15_000, () -> inShade(word(R.string.notification_video_recording_progress_description)) != null);
        closeShade();
        sleep(6000);
        comeBack();
        until("carried on from the notification", 10_000, () -> clock() >= at + 6);
        rig.shot(shot("carried_on"));
        int clock = stopFromTheShade(word(R.string.button_stop), () -> !prefs.isRecordingInProgress());
        toTheFilm(clock);
    }

    @Test public void b_screenPausedCarriedOnAndStopped() throws Exception {
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        walkIn();
        mode(R.string.capture_ui_mode_screen_hint);
        hit(R.id.capture_record);
        until("filming", 30_000, () -> prefs.isScreenRecordingInProgress() && clock() >= 5);
        home();
        shade(word(R.string.notification_video_recording_progress_description));
        press(word(R.string.button_pause));
        until("the notification says it is paused", 15_000, () -> inShade(word(R.string.notification_video_recording_paused_description)) != null);
        closeShade();
        comeBack();
        until("paused in Capture too", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        int at = clock();
        stands("paused from the notification", 6000);
        home();
        shade(word(R.string.notification_video_recording_paused_description));
        press(word(R.string.button_resume));
        until("the notification says it films", 15_000, () -> inShade(word(R.string.notification_video_recording_progress_description)) != null);
        closeShade();
        sleep(5000);
        comeBack();
        until("carried on from the notification", 10_000, () -> clock() >= at + 5);
        int clock = stopFromTheShade(word(R.string.notification_action_stop), () -> !prefs.isScreenRecordingInProgress());
        toTheFilm(clock);
    }

    @Test public void c_cameraPaused() {
        cameraRoom();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 4);
        home();
        shade(word(R.string.notification_video_recording_progress_description));
        press(word(R.string.button_pause));
        until("the notification says it is paused", 15_000, () -> inShade(word(R.string.notification_video_recording_paused_description)) != null);
    }

    /** Out of the app once more and stopped from the notification; how long the film should be, by the clock and the time since. */
    private int stopFromTheShade(String word, HoverRig.Is over) {
        int seen = clock();
        long since = SystemClock.elapsedRealtime();
        home();
        shade(word(R.string.notification_video_recording_progress_description));
        press(word);
        int clock = seen + Math.round((SystemClock.elapsedRealtime() - since) / 1000f);
        until("stopped from the notification", 30_000, over);
        Log.i(TAG, "the clock: " + seen + " s in the app, " + clock + " s at the finger on the notification");
        closeShade();
        comeBack();
        until("Capture says it is over", 15_000, () -> !shown(byId(R.id.capture_time_pill)));
        rig.shot(shot("stopped"));
        return clock;
    }

    private void toTheFilm(int clock) throws Exception {
        File film = only();
        int length = finished(film, clock);
        library(R.string.library_kind_recordings);
        open(bare(film));
        plays(length, true);
    }
}
