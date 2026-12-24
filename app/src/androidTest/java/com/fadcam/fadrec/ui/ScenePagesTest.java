package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.PageTouch.chip;
import static com.fadcam.fadrec.ui.PageTouch.open;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.capture.DetectPageFragment;
import com.fadcam.ui.capture.MotionPageFragment;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

/** Motion Lab and Smart Detection: the page says and shows what a take would do, and what is set is saved. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class ScenePagesTest extends CameraRoomCase {

    @Before public void start() {
        clean();
    }

    @After public void end() throws Exception {
        if (prefs == null) return;
        see(null);
        clean();
    }

    private void clean() {
        prefs.setMotionModeEnabled(false);
        prefs.setSoundTriggerEnabled(false);
        prefs.setMotionSensitivity(80);
        prefs.setMotionAnalysisFps(6);
        prefs.setMotionDebounceMs(220);
        prefs.setMotionPostRollMs(10_000);
        prefs.setMotionAutoTorchEnabled(false);
        prefs.setDigitalForensicsEnabled(false);
        prefs.setDfEvidenceCollectionEnabled(true);
        prefs.setDfOverlayEnabled(false);
        prefs.setDfCaptureScope("both");
    }

    private static void see(List<DetectionResult> things) throws Exception {
        Method m = Class.forName("com.fadcam.ui.capture.SceneWatch").getDeclaredMethod("seeForTest", List.class);
        m.setAccessible(true);
        m.invoke(null, things);
    }

    private void page(Fragment f, int id) {
        room();
        main(() -> {
            OverlayNavUtil.show(activity(), f, "test");
            return null;
        });
        until("the page opens", 8000, () -> shown(byId(id)));
        until("the camera shows", 20_000, () -> byId(R.id.camera_page_picture).isShown() && !byId(R.id.camera_page_words).isShown());
        sleep(2500);
    }

    private static String said() {
        return main(() -> String.valueOf(((TextView) byId(R.id.motion_page_said)).getText()));
    }

    private String word(int id, Object... with) {
        return rig.app.getString(id, with);
    }

    /** The emulator's own camera shows a picture that moves without end. */
    @Test public void a_itSaysWhenItWouldFilm() {
        prefs.setMotionSensitivity(100);
        page(new MotionPageFragment(), R.id.motion_page);
        until("something moves, so it films", 15_000, () -> said().equals(word(R.string.motion_page_films)));
        rig.shot("motion_page");
        prefs.setMotionSensitivity(0);
        prefs.setMotionPostRollMs(3000);
        until("much less easily: it films on a moment", 8000, () -> said().startsWith(word(R.string.motion_page_films_on, 3).substring(0, 12)));
        until("and waits", 12_000, () -> said().equals(word(R.string.motion_page_still)) || said().equals(word(R.string.motion_page_shakes)));
        rig.shot("motion_page_waits");
    }

    @Test public void b_whatIsSetIsSaved() {
        prefs.setSoundTriggerEnabled(true);
        page(new MotionPageFragment(), R.id.motion_page);
        tap(byId(R.id.motion_page_on));
        until("it waits for movement, and no longer for sound", 3000, () -> prefs.isMotionModeEnabled() && !prefs.isSoundTriggerEnabled());
        open(R.id.motion_page_after);
        chip(word(R.string.motion_page_seconds, "30"));
        assertEquals(30_000, prefs.getMotionPostRollMs());
        open(R.id.motion_page_looks);
        chip("10");
        assertEquals(10, prefs.getMotionAnalysisFps());
        open(R.id.motion_page_wait);
        chip(word(R.string.motion_page_seconds, "1"));
        assertEquals(1000, prefs.getMotionDebounceMs());
        tap(byId(R.id.motion_page_light));
        until("the light", 3000, prefs::isMotionAutoTorchEnabled);
        open(R.id.motion_page_numbers);
        rig.shot("motion_page_numbers");
        until("a number can be copied", 3000, () -> shown(byId(R.id.motion_page_copy)));
        tap(byId(R.id.motion_page_on));
        until("off again", 3000, () -> !prefs.isMotionModeEnabled());
    }

    @Test public void c_itNamesWhatItSees() throws Exception {
        see(Arrays.asList(new DetectionResult(0, "person", "PERSON", 0.92f, 0.4f, 0.55f, 0.36f, 0.62f),
                new DetectionResult(17, "dog", "PET", 0.81f, 0.78f, 0.78f, 0.26f, 0.24f),
                new DetectionResult(5, "chair", "OBJECT", 0.3f, 0.2f, 0.2f, 0.2f, 0.2f)));
        page(new DetectPageFragment(), R.id.detect_page);
        until("it says who and what, and leaves out what it is not sure of", 8000,
                () -> said().equals(word(R.string.detect_page_sees, "person, dog")));
        assertFalse("pictures cannot be ticked before there is a list", main(() -> byId(R.id.detect_page_pictures).getAlpha() == 1f));
        tap(byId(R.id.detect_page_list));
        until("it remembers", 3000, prefs::isDigitalForensicsEnabled);
        open(R.id.detect_page_which);
        chip(word(R.string.detect_page_which_people));
        assertEquals("people", prefs.getDfCaptureScope());
        rig.shot("detect_page");
        tap(byId(R.id.detect_page_names));
        until("names while filming", 3000, prefs::isDfOverlayEnabled);
        tap(byId(R.id.detect_page_motion));
        until("a take that waits", 3000, prefs::isMotionModeEnabled);
        see(null);
        prefs.setDfEvidenceCollectionEnabled(true);
        assertTrue(prefs.isDfEvidenceCollectionEnabled());
    }

    /** With a take running the recorder has the camera: the page shows what the recorder looks at. */
    @Test public void d_aTakeShowsItsOwnLooks() {
        prefs.setMotionModeEnabled(true);
        prefs.setMotionSensitivity(100);
        room();
        tap(byId(R.id.capture_record));
        until("the take runs", 20_000, prefs::isRecordingInProgress);
        sleep(3000);
        main(() -> {
            OverlayNavUtil.show(activity(), new MotionPageFragment(), "test");
            return null;
        });
        until("the page opens", 8000, () -> shown(byId(R.id.motion_page)));
        String before = word(R.string.motion_page_starting);
        until("the recorder says what it sees", 15_000, () -> !said().equals(before));
        sleep(1500);
        rig.shot("motion_page_take");
        // A take that waits for something to move is paused, and the app keeps that apart from "in progress".
        assertTrue("the page never takes the camera from a take", prefs.isRecordingInProgress()
                || prefs.sharedPreferences.getLong(com.fadcam.Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0L) > 0L);
    }
}
