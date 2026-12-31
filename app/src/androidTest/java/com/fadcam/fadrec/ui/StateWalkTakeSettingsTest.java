package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STATE walk, the film's settings: Settings, Camera and video, set to 3:4 before a take; while that take runs, set to 9:16,
 * lying on its side and 16 Mbps. The running film keeps the shape it began with, the next one has the new, the choices are still
 * there afterwards, and both films are in the Library and play.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTakeSettingsTest extends StateWalkTakeCase {

    @Test public void setBeforeAndDuringATake() throws Exception {
        filmsWith(false);
        withFilms(this::walk);
    }

    @Test public void setBeforeAndDuringATakeOldRecorder() throws Exception {
        filmsWith(true);
        withFilms(this::walk);
    }

    private void walk() throws Exception {
        Log.i(TAG, "SKIPPED: how much detail the 16 Mbps give: the emulator's drawn picture needs less than that");
        walkIn();
        mode(R.string.capture_ui_mode_camera_hint);
        until("the camera's picture", 30_000, CameraRoomCase::live);
        settings();
        choose(R.id.camera_page_way, word(R.string.camera_page_upright));
        choose(R.id.camera_page_shape, "3:4");
        rig.shot(shot("page_before"));
        backToCapture();
        until("the camera's picture again", 40_000, CameraRoomCase::live);

        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 3);
        settings();
        choose(R.id.camera_page_shape, "9:16");
        choose(R.id.camera_page_way, word(R.string.camera_page_sideways));
        choose(R.id.camera_page_detail, "16 Mbps");
        rig.shot(shot("page_in_the_take"));
        assertTrue("the take goes on", prefs.isRecordingInProgress());
        backToCapture();
        until("the clock goes on", 10_000, () -> clock() >= 8);
        rig.shot(shot("filming"));
        File first = stop();
        int firstLasts = lasts;
        assertEquals("the film keeps the shape it began with, 3:4 upright", -4f / 3, shape(first), 0.05f);

        sleep(4000);
        until("the camera's picture after the take", 40_000, CameraRoomCase::live);
        before.add(first);
        File second;
        try {
            hit(R.id.capture_record);
            until("filming again", 30_000, () -> clock() >= 9);
            rig.shot(shot("filming_again"));
            second = stop();
        } finally {
            before.remove(first);
        }
        int secondLasts = lasts;
        assertEquals("the next film lies on its side, 16:9", 16f / 9, shape(second), 0.05f);

        library(R.string.library_kind_recordings);
        open(bare(first));
        plays(firstLasts, true);
        open(bare(second));
        plays(secondLasts, true);
        outOfTheLibrary();
        lobbyToCapture();
        settings();
        PageTouch.open(R.id.camera_page_detail);
        assertTrue("the detail is still chosen", picked("16 Mbps"));
        PageTouch.open(R.id.camera_page_way);
        assertTrue("and the way up", picked(word(R.string.camera_page_sideways)));
        rig.shot(shot("page_after"));
    }

    private int lasts;

    private File stop() throws Exception {
        int seen = clock();
        hit(R.id.capture_record);
        int clock = stopped(seen, () -> !prefs.isRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
        File film = only();
        lasts = finished(film, clock);
        return film;
    }

    /** By the row of rooms at the foot of the screen to Settings, and there Camera and video. */
    private void settings() {
        hit(R.id.navigation_settings);
        hit(R.id.group_video_quick);
        until("the page", 10_000, () -> shown(byId(R.id.camera_page_quality)));
        sleep(3000);
    }

    /** The page's own back arrow, then the phone's Back to the lobby, and in again. */
    private void backToCapture() {
        tap(byId(R.id.livepage_back));
        until("Settings again", 8000, () -> !shown(byId(R.id.camera_page)) && shown(byId(R.id.group_video_quick)));
        sleep(800);
        shell("input keyevent 4");
        until("the lobby", 8000, () -> shown(byId(R.id.lobby_new_row)));
        sleep(2500);
        lobbyToCapture();
    }

    private void choose(int row, String word) {
        PageTouch.open(row);
        PageTouch.chip(word);
        until(word + " is chosen", 5000, () -> picked(word));
        sleep(1500);
    }

    private static boolean picked(String word) {
        for (android.widget.TextView t : PageTouch.chips()) {
            if (word.contentEquals(t.getText())) return t.isSelected() || ((com.google.android.material.chip.Chip) t).isChecked();
        }
        return false;
    }
}