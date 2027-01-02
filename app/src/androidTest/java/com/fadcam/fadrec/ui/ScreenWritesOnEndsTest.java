package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.media.RecorderSays;
import com.fadcam.services.ClosingFilm;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.lang.reflect.Method;
import java.util.Collections;

/** CAP-screenslowclose: the screen recorder's service stays for a film, and never for longer than anybody waits for it. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class ScreenWritesOnEndsTest extends ScreenWritesOnCase {

    /** "Stay ready to record" is turned off while the film is still written. */
    @Test public void e_readyAndTurnedOff() throws Exception {
        MediaProjectionHelper.setStayReady(rig.app, true);
        screen();
        int clock = stopSlow();
        letGo();
        assertTrue("it does not stay ready: " + state(), MediaProjectionHelper.isReady() && foreground());
        MediaProjectionHelper.setStayReady(rig.app, false);
        sleep(1500);
        assertTrue("it is still ready", !MediaProjectionHelper.isReady());
        stays("turned off", 5000);
        assertTrue("the screen is still shared: " + state(), !shares());
        goOn();
        written(20_000);
        goes("the film is written", 8000);
        once("ready");
        kept("ready", only(), clock);
    }

    /** Ready, and it stays so: the end of the film changes nothing. */
    @Test public void f_readyAndStaysSo() throws Exception {
        MediaProjectionHelper.setStayReady(rig.app, true);
        screen();
        int clock = stopSlow();
        letGo();
        goOn();
        written(20_000);
        sleep(4000);
        assertTrue("it is no longer ready: " + state(), MediaProjectionHelper.isReady() && foreground());
        assertEquals("its notification", rig.app.getString(R.string.screen_ready_text), notice2());
        kept("stays ready", only(), clock);
        MediaProjectionHelper.setStayReady(rig.app, false);
        goes("turned off", 8000);
    }

    /** The storage never comes back: after two minutes nobody waits any longer, and it is said that it is not certain. */
    @Test public void g_theStorageNeverComesBack() throws Exception {
        screen();
        RecorderSays.saidForTest.clear();
        stopSlow();
        letGo();
        stays("long after Stop", 110_000 - (SystemClock.elapsedRealtime() - stopped));
        goes("after two minutes", 25_000);
        assertEquals("told that it is not certain", 1, Collections.frequency(RecorderSays.saidForTest, R.string.record_maybe_saved));
        assertEquals("called saved", "[]", said.toString());
        mine.addAll(fresh());
    }

    /** Whoever waits for the word "saved" breaks when it hears it: the person hears it all the same, the count goes down, nothing is left. */
    @Test public void h_anErrorInTheAnswer() throws Exception {
        screen();
        int clock = stopSlow();
        letGo();
        ScreenRecordingService service = theService();
        assertNotNull("the service has gone while the film was still being written", service);
        Method closes = ScreenRecordingService.class.getDeclaredMethod("closes", com.fadcam.services.EmptyTake.class);
        closes.setAccessible(true);
        int[] heard = {0};
        RecorderSays.saidForTest.clear();
        ClosingFilm other = (ClosingFilm) closes.invoke(service, (Object) null);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> other.closed(true, () -> {
            heard[0]++;
            throw new IllegalStateException("made by the test");
        }));
        stays("two films", 2000);
        goOn();
        written(20_000);
        goes("both are written", 8000);
        assertEquals("the error was made", 1, heard[0]);
        assertEquals("told that the film is saved", 1, Collections.frequency(RecorderSays.saidForTest, R.string.library_recording_saved));
        kept("error", only(), clock);
    }
}
