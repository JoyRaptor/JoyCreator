package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.services.ScreenRecordingService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** The pictures stop reaching the file later in a take: what was filmed is kept, the take goes on in a new file, the person is told. */
@RunWith(AndroidJUnit4.class)
public class StallTest {
    private TakeTrouble t;

    @Before public void ready() { t = new TakeTrouble(); }

    @After public void back() { if (t != null) t.back(); }

    @Test public void cameraStalls() throws Exception { stalls(true); }

    @Test public void screenStalls() throws Exception { stalls(false); }

    /** A screen on which nothing moves is no fault. */
    @Test public void aStillScreen() throws Exception {
        t.go(false, true);
        t.filming();
        SystemClock.sleep(45_000);
        t.go(false, false);
        SystemClock.sleep(12_000);
        assertEquals("one take: " + t.rig.fresh(), 1, t.kept().size());
        assertEquals("nothing to say", "nothing", t.rig.heard());
    }

    private void stalls(boolean camera) throws Exception {
        t.go(camera, true);
        t.filming();
        SystemClock.sleep(12_000);
        Object recorder = camera ? TakeTrouble.field(TakeTrouble.service(RecordingService.class), "glRecordingPipeline")
                : TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "recordingPipeline");
        TakeTrouble.set(recorder, "filmless", true);
        boolean told = t.until(30, () -> t.heard("record_picture_stopped"));
        SystemClock.sleep(22_000);
        t.rig.ins.getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(2000);
        t.go(camera, false);
        SystemClock.sleep(14_000);
        List<TakeTrouble.Piece> all = t.kept();
        assertTrue("LOST: it ran on with no picture and nobody was told: " + t.rig.heard() + ", " + all, told);
        assertEquals("what was filmed before and after: " + all, 2, all.size());
        assertTrue("the first part is whole: " + all, all.get(0).pictureTo > 8);
        assertTrue("the second films: " + all, all.get(1).pictures > 3);
        assertFalse("it gave up: " + t.rig.heard(), t.heard("record_did_not_start"));
    }
}
