package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.capture.voice.VoiceEngine;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/**
 * Capture's three pages on its graffiti wall (owner, 2027-01-02: "spectacular ... let's do 1"), a picture of every state:
 * ready, recording and paused, upright and on its side, hidden, and on a small phone with big text. By the app's own views,
 * not by uiautomator, which waits for the screen to stand still and the reels never do.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class CaptureLookTest extends CameraRoomCase {
    @Test public void a_audio() {
        calm(true);
        mode("audio");
        VoiceEngine v = main(() -> VoiceEngine.get(rig.app));
        rig.shot("look_audio_1_ready");
        assertTrue("no camera picture behind the reels", main(() -> byId(R.id.capture_texture).getAlpha() == 0f));
        main(v::record);
        sleep(7000);
        himself();
        rig.shot("look_audio_2_recording");
        turn("lock 1");
        sleep(4000);
        rig.shot("look_audio_3_sideways");
        turn("lock 0");
        sleep(3000);
        main(() -> { v.pause(); return null; });
        sleep(1500);
        rig.shot("look_audio_4_paused");
        main(() -> { v.stop(); return null; });
        sleep(4000);
        rig.shot("look_audio_5_saved");
    }

    @Test public void b_screen() {
        calm(true);
        HoverRig.shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        mode("screen");
        rig.shot("look_screen_1_ready");
        turn("lock 1");
        sleep(4000);
        rig.shot("look_screen_2_sideways");
        turn("lock 0");
        sleep(3000);
        tap(byId(R.id.capture_record));
        until("the screen is filmed", 25_000, () -> prefs.isScreenRecordingInProgress());
        sleep(5000);
        rig.shot("look_screen_3_recording");
        if (shown(byId(R.id.capture_pause))) {
            tap(byId(R.id.capture_pause));
            sleep(2500);
            rig.shot("look_screen_4_paused");
        }
        tap(byId(R.id.capture_record));
        until("the film is saved", 25_000, () -> !prefs.isScreenRecordingInProgress());
    }

    @Test public void c_camera() {
        calm(true);
        mode("camera");
        until("live", 25_000, CameraRoomCase::live);
        rig.shot("look_camera_1_ready");
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        sleep(4000);
        himself();
        rig.shot("look_camera_2_recording");
        tap(byId(R.id.capture_pause));
        sleep(3000);
        rig.shot("look_camera_3_paused");
        tap(byId(R.id.capture_record));
        until("the take is over", 30_000, () -> !prefs.isRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
        sleep(6000);
        rig.shot("look_camera_4_after");
        turn("lock 1");
        sleep(4000);
        rig.shot("look_camera_5_sideways");
        tap(byId(R.id.capture_eye));
        sleep(2500);
        rig.shot("look_camera_6_sideways_hidden");
        turn("lock 0");
        sleep(3500);
        rig.shot("look_camera_7_hidden");
        tap(byId(R.id.capture_eye));
        sleep(2500);
        tap(byId(R.id.capture_settings));
        sleep(3000);
        rig.shot("look_camera_8_settings");
    }

    @Test public void d_smallPhoneBigText() {
        calm(true);
        HoverRig.shell("wm size 720x1280");
        HoverRig.shell("wm density 320");
        HoverRig.shell("settings put system font_scale 1.6");
        sleep(4000);
        for (String m : new String[]{"camera", "screen", "audio"}) {
            mode(m);
            rig.shot("look_small_" + m);
            for (int id : new int[]{R.id.capture_back, R.id.capture_modes}) assertTrue(m + ": everything on the page", HoverRig.whole(byId(id)));
        }
    }

    @After public void asItWas() {
        main(() -> { VoiceEngine v = VoiceEngine.get(rig.app); if (v.isActive()) v.stop(); return null; });
        HoverRig.shell("settings put system font_scale 1.0");
        HoverRig.shell("wm size reset");
        HoverRig.shell("wm density reset");
        turn("lock 0");
    }

    /** The room, and on to that page by its word. */
    private void mode(String key) {
        room();
        int k = key.equals("camera") ? 0 : key.equals("screen") ? 1 : 2;
        tap(main(() -> ((android.view.ViewGroup) byId(R.id.capture_modes)).getChildAt(k)));
        sleep(3000);
    }

    /** The big button is the red one here: Joybot stays white. */
    private void himself() {
        View joy = JoybotRecordsTest.orb();
        assertTrue("Joybot is there", shown(joy));
        assertFalse("and white", JoybotRecordsTest.red(joy));
    }
}
