package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertTrue;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STATE walk, a take of the screen: Capture on Screen, started, muted and heard again, paused, carried on; the person looks at
 * the lobby and leaves the app, which is what gets filmed, and comes back; stopped. The film is in the Library under Recordings
 * and under Screen, opens, says how long it is and plays to its end; Capture still stands on Screen.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkScreenTakeTest extends StateWalkTakeCase {

    @After public void noTakeLeft() {
        if (rig == null || !prefs.isScreenRecordingInProgress()) return;
        main(() -> {
            new MediaProjectionHelper(rig.app).stopScreenRecording();
            return null;
        });
        sleep(4000);
    }

    @Test public void fromTheButtonToTheFilmPlayed() throws Exception {
        withFilms(this::walk);
    }

    private void walk() throws Exception {
        String pkg = rig.app.getPackageName();
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        shell("appops set " + pkg + " PROJECT_MEDIA allow");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        walkIn();
        mode(R.string.capture_ui_mode_screen_hint);
        until("it says what it films", 5000, () -> shown(byId(R.id.capture_screen_note)));
        rig.shot(shot("before"));
        hit(R.id.capture_record);
        until("filming, with the clock going", 30_000, () -> prefs.isScreenRecordingInProgress() && clock() >= 3);
        rig.shot(shot("filming"));

        hit(R.id.capture_torch);
        until("muted", 6000, () -> prefs.isScreenRecordingMuted());
        sleep(1500);
        hit(R.id.capture_torch);
        until("heard again", 6000, () -> !prefs.isScreenRecordingMuted());
        pauseAndGoOn();

        int at = clock();
        captureToLobby();
        rig.shot(shot("lobby"));
        lobbyToCapture();
        until("back in Capture the clock has gone on", 10_000, () -> clock() >= at + 3);
        int then = clock();
        homeAndBack(6000);
        until("back from the home screen the clock has gone on", 10_000, () -> clock() >= then + 6);
        rig.shot(shot("before_stop"));
        int seen = clock();
        hit(R.id.capture_record);
        int clock = stopped(seen, () -> !prefs.isScreenRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
        File film = only();
        int length = finished(film, clock);
        assertTrue("an upright phone's film is upright", shape(film) < 0);

        library(R.string.library_kind_recordings);
        chip("Recordings, " + word(R.string.library_source_screen) + ": ");
        open(bare(film));
        plays(length, true);
        outOfTheLibrary();
        lobbyToCapture();
        assertTrue("Capture still stands on Screen", says(word(R.string.capture_ui_mode_screen_hint)).isSelected());
    }
}