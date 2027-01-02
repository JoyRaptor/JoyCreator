package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.quickTap;
import static com.fadcam.fadrec.ui.HoverRig.screen;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.HoverRig.whole;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.R;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** Capture's picture filling the screen, by touch: in and out, a whole take, every tool, and lying on its side. */
// The take comes last: the Library then reads it with FFmpeg, which the x86 emulator cannot run (SIGILL in ndk_translation).
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class FullCameraTest extends CameraRoomCase {
    @Test public void inAndOut() {
        room();
        Rect roomPicture = place(byId(R.id.capture_picture)), roomRow = place(byId(R.id.capture_record));
        Rect dock = place(byId(R.id.nav_container));
        rig.shot("full_0_the_room");
        fill();
        rig.shot("full_1_just_in");
        Bitmap all = screen();
        assertEquals("the picture reaches every edge", new Rect(0, 0, all.getWidth(), all.getHeight()),
                place(byId(R.id.capture_picture)));
        assertFalse("the dock is out of the way", Rect.intersects(place(byId(R.id.nav_container)),
                place(byId(R.id.capture_picture))));
        apart(ROW, TOOLS, CORNERS);

        until("the buttons go by themselves", 12_000, () -> !shown(byId(R.id.capture_full_bar)));
        sleep(500);
        rig.shot("full_2_quiet");
        quickTap(all.getWidth() / 2f, all.getHeight() * 0.9f);
        until("a tap brings them back", 3000, () -> shown(byId(R.id.capture_full_bar)));
        calm(true);

        shell("input keyevent 4");
        until("Back goes to the room, not the lobby", 5000, () -> shown(byId(R.id.capture_top)));
        sleep(1500);
        assertEquals("the picture is where it was", roomPicture, place(byId(R.id.capture_picture)));
        assertEquals("the record button is where it was", roomRow, place(byId(R.id.capture_record)));
        assertEquals("the dock is where it was", dock, place(byId(R.id.nav_container)));
        rig.shot("full_3_the_room_again");

        fill();
        Rect p = place(byId(R.id.capture_picture));
        for (int i = 0; i < 3 && !shown(byId(R.id.capture_top)); i++) {      // a stalled emulator reads two slow taps
            doubleTap(p.exactCenterX(), p.height() * 0.4f);
            sleep(1000);
        }
        until("a double tap leaves too", 5000, () -> shown(byId(R.id.capture_top)));
        fill();
        press(R.id.capture_full_leave);
        until("and so does its button", 5000, () -> shown(byId(R.id.capture_top)));
    }

    /** What the old view could not do: a whole take without leaving. */
    @Test public void theWholeTake() throws Exception {
        calm(true);
        room();
        fill();
        press(R.id.capture_record);
        until("one touch starts it", 20_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        sleep(3000);
        awake();
        rig.shot("full_4_filming");
        apart(new int[]{R.id.capture_shot, R.id.capture_torch, R.id.capture_record, R.id.capture_pause, R.id.capture_flip},
                TOOLS, CORNERS);
        Rect all = place(byId(R.id.capture_picture));
        quickTap(all.width() / 2f, all.height() * 0.05f);
        until("a tap at the edge sends the buttons away", 5000, () -> !shown(byId(R.id.capture_full_bar)));
        calm(false);
        assertTrue("the time stays", shown(byId(R.id.capture_time_pill)));
        assertTrue("the red line stays", shown(byId(R.id.capture_rec_line)));
        rig.shot("full_5_filming_quiet");
        press(R.id.capture_pause);
        until("paused", 8000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        sleep(6000);
        assertTrue("paused, the buttons stay", shown(byId(R.id.capture_full_bar)));
        rig.shot("full_6_paused");
        calm(true);
        press(R.id.capture_pause);
        until("going again", 8000, () -> said(R.id.capture_pause, R.string.capture_ui_pause));
        sleep(3000);
        turn("lock 1");
        sleep(3000);
        until("turned mid-take it is still full", 8000, () -> shown(byId(R.id.capture_full_leave)));
        until("and still filming, with the time on it", 8000,
                () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        until("and the picture goes on", 20_000, CameraRoomCase::live);
        awake();
        rig.shot("full_13_filming_sideways");
        turn("lock 0");
        sleep(3000);
        until("and back", 8000, () -> shown(byId(R.id.capture_full_leave)) && prefs.isRecordingInProgress());
        press(R.id.capture_record);
        until("one touch stops it", 20_000, () -> !shown(byId(R.id.capture_time_pill)));
        assertTrue("still full screen", shown(byId(R.id.capture_full_leave)));
        until("the take is there, with pictures in it", 20_000, () -> pictures() > 5);      // the emulator films about one a second
    }

    @Test public void everyTool() {
        calm(true);
        room();
        fill();
        flips(R.id.capture_full_tap_focus, () -> prefs.isFullscreenTapToFocusEnabled());
        flips(R.id.capture_full_hold_focus, () -> prefs.getSavedAfMode() == 0);
        flips(R.id.capture_full_hold_light, () -> prefs.isAeLockedSaved());
        assertFalse("no mirror for the back camera", shown(byId(R.id.capture_full_mirror)));

        Rect p = place(byId(R.id.capture_picture));
        drag(p.width() * 0.5f, p.height() * 0.55f, p.width() * 0.5f, p.height() * 0.30f);
        until("a slide up brightens and says so", 4000, () -> prefs.getSavedExposureCompensation() > 0
                && shown(byId(R.id.capture_full_light)));
        pinchOut(p.width() * 0.5f, p.height() * 0.4f);
        until("a pinch zooms and says so", 4000, () -> prefs.getSpecificZoomRatio(CameraType.BACK) > 1.1f
                && shown(byId(R.id.capture_full_zoom)));
        rig.shot("full_7_zoomed_and_brighter");
        apart(new int[]{R.id.capture_full_zoom, R.id.capture_full_light}, ROW, TOOLS);
        press(R.id.capture_full_zoom);
        until("one touch puts the zoom back", 3000, () -> prefs.getSpecificZoomRatio(CameraType.BACK) == 1f
                && !shown(byId(R.id.capture_full_zoom)));
        press(R.id.capture_full_light);
        until("one touch puts the light back", 3000, () -> prefs.getSavedExposureCompensation() == 0
                && !shown(byId(R.id.capture_full_light)));

        calm(false);
        drag(p.width() * 0.5f, p.height() * 0.4f, p.width() * 0.5f, p.height() * 0.4f, 900);
        until("holding hides the picture", 4000, () -> !prefs.isPreviewEnabled() && shown(byId(R.id.capture_sleep)));
        sleep(6000);
        assertTrue("the buttons stay with it hidden", shown(byId(R.id.capture_full_bar)));
        rig.shot("full_8_asleep");
        calm(true);
        clearWords();
        press(R.id.capture_eye);
        until("the eye brings it back", 6000, () -> prefs.isPreviewEnabled() && !shown(byId(R.id.capture_sleep)));

        press(R.id.capture_flip);
        until("the front camera", 10_000, () -> prefs.getCameraSelection() == CameraType.FRONT);
        sleep(2500);
        awake();
        until("has a mirror", 4000, () -> shown(byId(R.id.capture_full_mirror)));
        rig.shot("full_9_front");
        flips(R.id.capture_full_mirror, () -> prefs.isFrontVideoMirrorEnabled());
    }

    @Test public void onItsSide() {
        calm(true);
        turn("lock 1");
        sleep(2500);
        room();
        fill();
        sleep(1000);
        awake();
        rig.shot("full_10_sideways");
        Bitmap all = screen();
        assertTrue("on its side", all.getWidth() > all.getHeight());
        assertEquals("the picture reaches every edge", new Rect(0, 0, all.getWidth(), all.getHeight()),
                place(byId(R.id.capture_picture)));
        apart(ROW, TOOLS, CORNERS);
        press(R.id.capture_eye);
        sleep(2500);
        rig.shot("full_12_sideways_asleep");
        clearWords();
        press(R.id.capture_eye);
        turn("lock 0");
        sleep(3000);
        until("turned upright it is still full", 5000, () -> shown(byId(R.id.capture_full_leave)));
        until("and the picture is live again", 20_000, CameraRoomCase::live);
        apart(ROW, TOOLS, CORNERS);
        rig.shot("full_11_turned_upright");
        shell("input keyevent 4");
        until("and Back finds the room whole", 5000, () -> shown(byId(R.id.capture_top)) && whole(byId(R.id.capture_record)));
    }

    /** A take that waits says so: on the page, on its side, on the full picture, and after the press; never "Paused". */
    @Test public void saysWhatItWaitsFor() {
        calm(true);
        prefs.setSoundTriggerEnabled(true);
        String wait = rig.app.getString(R.string.capture_waits_sound);
        try {
            room();
            until("live", 25_000, CameraRoomCase::live);
            until("the page says it", 8000, () -> says(R.id.capture_status, wait));
            rig.shot("waits_1_the_page");
            fill();
            until("the full picture says it", 8000, () -> says(R.id.capture_status, wait));
            apart(ROW, TOOLS, CORNERS);
            rig.shot("waits_2_full");
            awake();
            press(R.id.capture_record);
            until("after the press it says what it waits for", 25_000, () -> says(R.id.capture_stands, wait));
            sleep(1500);
            rig.shot("waits_3_full_pressed");
            shell("input keyevent 4");
            until("the page", 5000, () -> shown(byId(R.id.capture_top)));
            until("there too", 5000, () -> says(R.id.capture_stands, wait));
            sleep(1500);
            rig.shot("waits_4_the_page_pressed");
            tap(byId(R.id.capture_record));
            until("stopped", 30_000, () -> !prefs.isRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
            turn("lock 1");
            sleep(4000);
            until("on its side", 8000, () -> says(R.id.capture_status, wait));
            rig.shot("waits_5_sideways");
            tap(byId(R.id.capture_record));
            until("on its side after the press", 25_000, () -> says(R.id.capture_stands, wait));
            sleep(1500);
            rig.shot("waits_6_sideways_pressed");
            tap(byId(R.id.capture_record));
            until("stopped again", 30_000, () -> !prefs.isRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
        } finally {
            prefs.setSoundTriggerEnabled(false);
            turn("lock 0");
        }
    }

    private static boolean says(int id, String words) {
        android.view.View v = byId(id);
        return shown(v) && HoverRig.main(() -> words.contentEquals(((android.widget.TextView) v).getText()));
    }

    /** Pictures of FadCam's view, for the side by side. It opens from the Classic Capture screen only. */
    @Test public void theOldOne() {
        rig.app.startActivity(new Intent(rig.app, com.fadcam.ui.FullscreenPreviewActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        until("it opens", 20_000, () -> byId(R.id.bottomDock) != null);
        sleep(2500);
        rig.shot("full_old");
        shell("input keyevent 4");
        sleep(500);
        shell("input keyevent 4");
        sleep(1000);
    }
}
