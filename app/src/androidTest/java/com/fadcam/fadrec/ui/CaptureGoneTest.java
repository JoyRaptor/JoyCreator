package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.Process;
import android.util.Log;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.services.RecordingService;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Method;

/**
 * CAP-openclose: Capture's page is laid out anew (the phone is turned, it has just opened) and closed in the same moment, while a take
 * runs. The places of its buttons are then still to be given; the app fell over that, and the take with it.
 */
@RunWith(AndroidJUnit4.class)
public final class CaptureGoneTest extends LeftAndBackCase {
    @Test public void closedJustAsItIsLaidOut() throws Exception {
        begin();
        int pid = Process.myPid();
        main(() -> {
            FragmentManager all = activity().getSupportFragmentManager();
            Fragment page = null;
            for (Fragment f : all.getFragments()) if (f.getClass().getSimpleName().equals("CaptureFragment")) page = f;
            assertTrue("Capture is there", page != null);
            Method arrange = page.getClass().getDeclaredMethod("arrange");
            arrange.setAccessible(true);
            arrange.invoke(page);
            all.beginTransaction().remove(page).commitNow();
            return null;
        });
        sleep(4000);
        Log.i(TAG, "PAGE GONE | the app lives " + (pid == Process.myPid()) + " | the take runs " + prefs.isRecordingInProgress());
        assertTrue("the take goes on", prefs.isRecordingInProgress());
        rig.app.startService(new Intent(rig.app, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_RECORDING));
        until("the take is over", 10_000, () -> !prefs.isRecordingInProgress());
        sleep(8000);
        assertEquals("one film", 1, fresh().size());
        File film = only();
        mine.add(film);
        whole("the page closed in the take", film, 9);
    }
}
