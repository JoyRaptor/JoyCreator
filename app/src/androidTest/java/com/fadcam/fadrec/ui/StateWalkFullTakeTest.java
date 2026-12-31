package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.R;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.HashSet;
import java.util.Set;

import cc.joycreator.avatar.emu.StateWalkFolder;

/**
 * STATE walk, a take on the whole screen with everything on: the teleprompter on a script from the folder, the picture filling
 * the screen, zoomed, paused and carried on, a photo during the take, the other camera and back, the picture hidden and shown.
 * Afterwards the one film plays to its end and the photo opens, both from the Library.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFullTakeTest extends StateWalkTakeCase {
    private static final String SCRIPT = "zzWALK";
    private Set<File> photosBefore;

    @After public void noPhotoLeft() {
        if (photosBefore != null) for (File f : photos()) if (!photosBefore.contains(f)) f.delete();
        shell("rm -f " + StateWalkFolder.PLACE + "/" + SCRIPT + ".md");
    }

    @Test public void everythingOnInOneTake() throws Exception {
        filmsWith(false);
        withFilms(this::walk);
    }

    @Test public void everythingOnInOneTakeOldRecorder() throws Exception {
        filmsWith(true);
        withFilms(this::walk);
    }

    private void walk() throws Exception {
        Log.i(TAG, "SKIPPED: the light: the emulator has no lamp, so its button is not pressed");
        picker(true);
        StateWalkFolder.choose(rig.app);
        picker(false);
        prefs.setCustomStorageUri(null);
        prefs.setStorageMode(com.fadcam.SharedPreferencesManager.STORAGE_MODE_INTERNAL); // films stay inside the app, as on a phone where nobody chose otherwise
        rig.app.getSharedPreferences("capture_prompter", 0).edit().clear().commit();
        StateWalkFolder.write(rig.app, SCRIPT + ".md", script());
        before = takes();
        photosBefore = photos();

        walkIn();
        mode(R.string.capture_ui_mode_camera_hint);
        until("the camera's picture", 30_000, CameraRoomCase::live);
        if (!shown(byId(R.id.capture_prompter_controls))) hit(R.id.capture_prompter_toggle);
        sleep(2000);
        if (startsWith(SCRIPT) == null) {
            until("the teleprompter's script button", 8000, () -> says(word(R.string.capture_prompter_pick_tip)) != null);
            tap(says(word(R.string.capture_prompter_pick_tip)));
        }
        until("the script is listed", 20_000, () -> startsWith(SCRIPT) != null);
        sleep(5000);        // the list is filled again, with the same rows, once the folder has been looked through
        rig.shot(shot("scripts"));
        tap(startsWith(SCRIPT));
        until("its words are on the picture", 15_000, () -> startsWith("Teleprompter: ") != null);
        sleep(2000);
        rig.shot(shot("prompter"));

        calm(true);
        Rect p = place(byId(R.id.capture_picture));
        for (int i = 0; i < 3 && !shown(byId(R.id.capture_full_bar)); i++) {        // below the words, which keep their taps
            doubleTap(p.exactCenterX(), p.top + p.height() * 0.8f);
            sleep(1000);
        }
        until("a double tap fills the screen", 5000, () -> shown(byId(R.id.capture_full_bar)) && !shown(byId(R.id.capture_top)));
        assertTrue("the words stay", startsWith("Teleprompter: ") != null);
        press(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 4);
        rig.shot(shot("filming"));

        Rect all = place(byId(R.id.capture_picture));
        pinchOut(all.width() * 0.5f, all.height() * 0.72f);
        until("a pinch zooms", 5000, () -> prefs.getSpecificZoomRatio(CameraType.BACK) > 1.1f);
        press(R.id.capture_pause);
        until("paused", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        sleep(1500);
        int at = clock();
        sleep(4000);
        assertEquals("the clock stands", at, clock());
        press(R.id.capture_pause);
        until("going again", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_pause) && clock() > at);

        press(R.id.capture_shot);
        until("a photo during the take", 20_000, () -> photo() != null);
        assertTrue("the take goes on after the photo", prefs.isRecordingInProgress() && clock() >= at);
        press(R.id.capture_flip);
        until("the front camera", 15_000, () -> prefs.getCameraSelection() == CameraType.FRONT);
        until("films on", 30_000, CameraRoomCase::live);
        int front = clock();
        until("a while", 20_000, () -> clock() >= front + 4);
        rig.shot(shot("front"));
        press(R.id.capture_flip);
        until("the back camera again", 15_000, () -> prefs.getCameraSelection() == CameraType.BACK);
        until("films on too", 30_000, CameraRoomCase::live);
        press(R.id.capture_eye);
        until("the picture is hidden", 5000, () -> shown(byId(R.id.capture_sleep)));
        sleep(3000);
        rig.shot(shot("hidden"));
        press(R.id.capture_eye);
        until("the picture is back", 30_000, () -> !shown(byId(R.id.capture_sleep)) && live());
        rig.shot(shot("before_stop"));
        int seen = clock();
        press(R.id.capture_record);
        int clock = stopped(seen, () -> !prefs.isRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
        File film = only();
        int length = finished(film, clock);
        press(R.id.capture_full_leave);
        until("the room", 5000, () -> shown(byId(R.id.capture_top)));
        calm(false);

        library(R.string.library_kind_recordings);
        open(bare(film));
        plays(length, true);
        chip(word(R.string.library_kind_photos) + ": ");
        open(bare(photo()));
        until("the photo opens", 15_000, () -> shown(byId(R.id.look_picture)));
        sleep(2500);
        rig.shot(shot("photo"));
    }

    private static String script() {
        StringBuilder s = new StringBuilder("# Walk\n\nGood morning. These words are for the person in front of the camera only.\n\n");
        for (int i = 1; i <= 30; i++) s.append("Line ").append(i).append(" rolls up past the reading line.\n\n");
        return s.toString();
    }

    private File photo() {
        for (File f : photos()) if (!photosBefore.contains(f) && f.length() > 0) return f;
        return null;
    }

    private Set<File> photos() {
        Set<File> out = new HashSet<>();
        pictures(rig.app.getExternalFilesDir(null), out);
        return out;
    }

    private static void pictures(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) pictures(f, out);
            else if (f.getName().endsWith(".jpg")) out.add(f);
        }
    }
}