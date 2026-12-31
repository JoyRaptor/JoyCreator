package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.lang.reflect.Field;

/**
 * STATE walk, the notification of a take with both cameras: paused and carried on from it, also when only one of the two
 * cameras opens; and gone when none does.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class StateWalkBothNoticeTest extends StateWalkMoreHands {
    /** The old recorder shows a take of two cameras under 2, ours under 12. */
    private String shownNow() { return notice(com.fadcam.media.OldRecorder.on(rig.app) ? 2 : 12); }

    @After public void camerasAsBefore() throws Exception {
        secondRefuses(false);
        if (rig != null) shell("appops set --uid " + rig.app.getPackageName() + " CAMERA allow");
    }

    @Test public void a_pausedAndCarriedOnFromIt() { pauseAndGoOnFromIt(); }

    /** The second camera will not open beside the first: the take goes on with one, and its notification is as good. */
    @Test public void b_onlyOneOpens() throws Exception {
        secondRefuses(true);
        pauseAndGoOnFromIt();
    }

    /** No camera opens (another app has them, or the phone's switch is off): no take, and nothing left up there. */
    @Test public void c_noneOpens() {
        both();
        shell("appops set --uid " + rig.app.getPackageName() + " CAMERA ignore");
        hit(R.id.capture_record);
        until("the take is given up", 40_000, () -> !prefs.isRecordingInProgress() && shownNow().equals("none")
                && !shown(byId(R.id.capture_time_pill)));
        sleep(5000);
        rig.shot(shot("given_up"));
        assertEquals("no notification of a take that never began", "none", shownNow());
        assertTrue("a file is left: " + fresh(), fresh().isEmpty());
    }

    private void pauseAndGoOnFromIt() {
        String pause = "[" + word(R.string.button_pause) + "]", on = "[" + word(R.string.button_resume) + "]";
        both();
        hit(R.id.capture_record);
        until("filming", 40_000, () -> clock() >= 4);
        String films = shownNow();
        Log.i(TAG, "while it films: " + films);
        assertTrue("while it films: " + films, films.contains(pause) && !films.contains(on) && hasStop(films));
        home();
        shade();
        press(word(R.string.button_pause));
        until("paused, it offers to carry on", 15_000, () -> shownNow().contains(on));
        String rests = shownNow();
        Log.i(TAG, "paused: " + rests);
        assertTrue("paused: " + rests, !rests.contains(pause) && hasStop(rests));
        sleep(3000);
        press(word(R.string.button_resume));
        until("carried on, it offers Pause again", 15_000, () -> shownNow().contains(pause));
        assertTrue("carried on: " + shownNow(), !shownNow().contains(on) && hasStop(shownNow()));
        closeShade();
        comeBack();
        int at = clock();
        until("the clock goes on", 10_000, () -> clock() >= at + 2);
        stopByFinger();
        until("and with the take it goes", 15_000, () -> shownNow().equals("none"));
    }

    /** The two recorders have their own word for it. */
    private boolean hasStop(String notice) {
        return notice.contains("[" + word(R.string.button_stop) + "]") || notice.contains("[" + word(R.string.stop_recording) + "]");
    }

    private void both() {
        cameraRoom();
        hit(R.id.capture_lens_both);
        until("both are chosen", 8000, () -> prefs.getCameraSelection().isDual() && shown(byId(R.id.capture_both_box)));
        sleep(4000);
        until("the picture is live", 30_000, CameraRoomCase::live);
    }

    private static void secondRefuses(boolean yes) throws Exception {
        Field f = Class.forName("com.fadcam.dualcam.service.TwoCameras").getDeclaredField("secondRefusesForTest");
        f.setAccessible(true);
        f.setBoolean(null, yes);
    }
}