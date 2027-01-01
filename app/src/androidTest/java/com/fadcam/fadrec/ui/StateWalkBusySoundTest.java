package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.media.SoundFeed;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, what a person sees when the sound's encoder takes nothing (CAP-soundhole, CAP-soundkeep). The stall is planted
 * ({@link SoundFeed#busyForTest}): since our recorder keeps 30 s of sound, a slow machine alone no longer brings the words up.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkBusySoundTest extends StateWalkTakeCase {

    /** Half a minute without the encoder: from there on sound is lost, and the words stand on the screen while it films. */
    @Test public void lostSoundIsSaidInTheTake() throws Exception {
        filmsWith(false);
        walkIn();
        hit(R.id.capture_record);
        until("filming, with the clock going", 40_000, () -> prefs.isRecordingInProgress() && clock() >= 3);
        SoundFeed.busyForTest = true;
        until("the words that sound was lost", 60_000, () -> says(word(R.string.sound_has_gaps)) != null);
        sleep(600);
        rig.shot(shot("sound_lost"));
        SoundFeed.busyForTest = false;
        sleep(3000);
        hit(R.id.capture_record);
        until("stopped", 40_000, () -> !prefs.isRecordingInProgress());
    }

    /** Stop while the sound still waits: the words on the screen, and in the notification with no clock that runs on. */
    @Test public void savingIsSaidAfterStop() throws Exception {
        filmsWith(false);
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        walkIn();
        mode(R.string.capture_ui_mode_screen_hint);
        hit(R.id.capture_record);
        until("filming, with the clock going", 40_000, () -> prefs.isScreenRecordingInProgress() && clock() >= 4);
        SoundFeed.busyForTest = true;
        sleep(1500);
        hit(R.id.capture_record);
        until("the words that it is saving", 9000, () -> says(word(R.string.sound_still_saving)) != null);
        rig.shot(shot("saving"));
        shell("cmd statusbar expand-notifications");
        sleep(1500);
        rig.shot(shot("saving_notification"));
        SoundFeed.busyForTest = false;
        shell("cmd statusbar collapse");
        until("the film is closed", 40_000, () -> !prefs.isScreenRecordingInProgress());
    }

    @After public void noTakeLeft() {
        SoundFeed.busyForTest = false;
        if (rig == null || !prefs.isScreenRecordingInProgress()) return;
        main(() -> {
            new MediaProjectionHelper(rig.app).stopScreenRecording();
            return null;
        });
        sleep(4000);
    }
}
