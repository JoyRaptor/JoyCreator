package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STATE walk, a take with the camera: from the lobby into Capture, started, paused, carried on; the person goes to the lobby
 * and out of the app and comes back, the picture is hidden and shown; stopped. The film is in the Library under Recordings and
 * under Camera, opens, says how long it was filmed and plays to its end. Then a second one, right after.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkCameraTakeTest extends StateWalkTakeCase {

    @Test public void fromTheButtonToTheFilmPlayed() throws Exception {
        filmsWith(false);
        withFilms(this::walk);
    }

    @Test public void fromTheButtonToTheFilmPlayedOldRecorder() throws Exception {
        filmsWith(true);
        withFilms(this::walk);
    }

    private void walk() throws Exception {
        walkIn();
        mode(R.string.capture_ui_mode_camera_hint);
        until("the camera's picture", 30_000, CameraRoomCase::live);
        rig.shot(shot("before"));
        File first = take(true);
        File second = null;
        before.add(first);
        try {
            lobbyToCapture();
            until("the camera's picture again", 40_000, CameraRoomCase::live);
            second = take(false);
        } finally {
            before.remove(first);       // both go when the test is over
        }
        assertTrue("both films are there", first.length() > 0 && second.length() > 0);
    }

    private File take(boolean away) throws Exception {
        hit(R.id.capture_record);
        until("filming, with the clock on the picture", 30_000, () -> clock() >= 3);
        rig.shot(shot("filming"));
        if (away) {
            pauseAndGoOn();
            int at = clock();
            captureToLobby();
            assertTrue("the take goes on in the lobby", prefs.isRecordingInProgress());
            rig.shot(shot("lobby"));
            lobbyToCapture();
            until("back in Capture the clock has gone on", 10_000, () -> clock() >= at + 3);
            int then = clock();
            homeAndBack(6000);
            until("back from the home screen the clock has gone on", 10_000, () -> clock() >= then + 6);
            until("and the picture is there", 30_000, CameraRoomCase::live);
            hit(R.id.capture_eye);
            until("the picture is hidden", 5000, () -> shown(byId(R.id.capture_sleep)));
            sleep(2500);
            hit(R.id.capture_eye);
            until("the picture is back", 30_000, () -> !shown(byId(R.id.capture_sleep)) && live());
        } else {
            until("a while", 30_000, () -> clock() >= 9);
        }
        rig.shot(shot("before_stop"));
        int seen = clock();
        hit(R.id.capture_record);
        int clock = stopped(seen, () -> !prefs.isRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
        int length = finished(only(), clock);
        File film = only();
        library(R.string.library_kind_recordings);
        chip("Recordings, " + word(R.string.library_source_camera) + ": ");
        open(bare(film));
        plays(length, true);
        outOfTheLibrary();
        return film;
    }
}