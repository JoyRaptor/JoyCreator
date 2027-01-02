package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;

/** CAP-screenslowclose: the screen recorder's service stays until the film is written, and a new take meets it. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class ScreenWritesOnTest extends ScreenWritesOnCase {

    /** Stop, and away to the home screen. Nothing is shared any more; the service stays for the film alone, and goes with it. */
    @Test public void a_leftWhileItIsWritten() throws Exception {
        screen();
        int clock = stopSlow();
        shell("input keyevent 3");
        letGo();
        stays("the app left", 10_000);
        assertTrue("the screen is still shared: " + state(), !shares());
        goOn();
        written(20_000);
        goes("the film is written", 8000);
        icon();
        once("left");
        kept("left", only(), clock);
    }

    /** A second take while the first is still written: it films at once, and neither the first one's end nor its own takes the service too early. */
    @Test public void b_aSecondTakeMeanwhile() throws Exception {
        screen();
        int first = stopSlow();
        letGo();
        File older = only();
        before.add(older);
        hit(com.fadcam.R.id.capture_record);
        films(4);
        assertTrue("the first one is written already, so this shows nothing", older.exists() && foreground());
        goOn();
        sleep(5000);
        assertTrue("the second take ended with the first one's film: " + state(), prefs.isScreenRecordingInProgress() && foreground());
        int second = stopWell();
        goes("both are written", 8000);
        kept("the first", older, first);
        kept("the second", only(), second);
    }

    /** The older film is written in the very moment a new take begins: asked for, the service told, nothing filmed yet. */
    @Test public void c_theLastOneClosesAsATakeBegins() throws Exception {
        for (int after : new int[]{0, 250}) {
            screen();
            int first = stopSlow();
            letGo();
            File older = only();
            before.add(older);
            Object service = theService();
            int had = service == null ? -1 : (int) field(service, "last");
            hit(com.fadcam.R.id.capture_record);
            long end = SystemClock.elapsedRealtime() + 20_000;
            while (SystemClock.elapsedRealtime() < end) {
                Object now = theService();
                if (now != null && (now != service || (int) field(now, "last") != had)) break;
                SystemClock.sleep(2);
            }
            boolean filmed = prefs.isScreenRecordingInProgress();
            SystemClock.sleep(after);
            goOn();
            Log.i(TAG, "WRITES ON | the service heard of the new take; the older film may be written " + after + " ms later; filmed already " + filmed + " | " + state());
            films(4);
            sleep(2000);
            assertTrue("the new take lost its service: " + state(), prefs.isScreenRecordingInProgress() && foreground());
            int second = stopWell();
            goes("both are written", 8000);
            kept("the older, " + after, older, first);
            kept("the new one, " + after, only(), second);
        }
    }

    /** The widget and the Capture room ask how it stands; a button that came too late says Stop. */
    @Test public void d_askedMeanwhile() throws Exception {
        screen();
        int clock = stopSlow();
        letGo();
        ask(Constants.INTENT_ACTION_QUERY_SCREEN_RECORDING_STATE);
        stays("after a question", 3000);
        ask(Constants.INTENT_ACTION_STOP_SCREEN_RECORDING);
        stays("after a late Stop", 3000);
        goOn();
        written(20_000);
        goes("the film is written", 8000);
        once("asked");
        kept("asked", only(), clock);
        assertEquals("another film", 0, fresh().size());
    }
}
