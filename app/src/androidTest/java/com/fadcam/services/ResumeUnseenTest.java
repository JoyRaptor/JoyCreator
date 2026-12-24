package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/** A camera take paused and resumed with no picture on screen (from the notification, or with the app out of sight) goes on filming. */
@RunWith(AndroidJUnit4.class)
public class ResumeUnseenTest {
    private static final long FIRST_MS = 14_000, PAUSED_MS = 5_000, REST_MS = 20_000;
    private TakeRig rig;

    @Before public void ready() { rig = new TakeRig(); }

    @After public void back() { if (rig != null) rig.back(); }

    @Test public void filmsOnAfterAResume() throws Exception {
        rig.camera(true);
        SystemClock.sleep(FIRST_MS);
        say(Constants.INTENT_ACTION_PAUSE_RECORDING);
        SystemClock.sleep(PAUSED_MS);
        say(Constants.INTENT_ACTION_RESUME_RECORDING);
        SystemClock.sleep(REST_MS);
        rig.camera(false);
        SystemClock.sleep(12_000);
        assertEquals("one take, one file", 1, rig.fresh().size());
        File film = rig.take();
        double[] seen = TakeRig.track(film, "video/");
        android.util.Log.i("ResumeUnseen", (int) seen[0] + " pictures, the last at " + seen[1] + " s");
        // Paused at 14 s at the latest: a picture well past that was filmed after the resume.
        assertTrue("LOST: nothing was filmed after the resume, the last picture is at " + seen[1] + " s", seen[1] > 20);
    }

    private void say(String action) {
        rig.app.startService(new Intent(rig.app, RecordingService.class).setAction(action));
    }
}
