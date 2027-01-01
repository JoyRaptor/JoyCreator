package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceUtils;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;

/**
 * CAP-leaveclose: Capture is left while a film is still being closed, and come back to. Runs on the app without the mend too: the
 * lines "PRESS" are then what it is measured against. The storage is made slow on the take's own file line.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class LeftAndBackTest extends LeftAndBackCase {
    static final int[] AFTER = {300, 1000, 3000};

    /** Left at once and back, Record again so long after Stop; the film closes as it always does. */
    @Test public void a_recordAgainAfterAnOrdinaryClose() throws Exception {
        for (int ms : AFTER) again("ordinary", ms, 0);
    }

    @Test public void b_recordAgainWhileItClosesSlowly() throws Exception {
        for (int ms : AFTER) again("slow", ms, 12_000);
    }

    /** The same by the phone's Home button and the app's icon. */
    @Test public void c_homeBackAndRecordWhileItCloses() throws Exception {
        begin();
        int clock = end(15_000);
        long stopped = SystemClock.elapsedRealtime();
        File first = only();
        homeAndBack(1000);
        press("home, slow", stopped);
        both("home, slow", first, clock);
    }

    /** Asked for out of sight, as Remote does, twice: it films once the film is closed, one take; not long after the press. */
    @Test public void h_askedForOutOfSight() throws Exception { outside(false, 0, 7000, 25_000); }

    /** The app's own button on the home screen: it has a screen of its own for a moment. */
    @Test public void i_theButtonOnTheHomeScreen() throws Exception { outside(true, 0, 15_000); }

    /** Closed at once: the words of the notification do not change before it goes. */
    @Test public void d_theNoticeOfAnOrdinaryClose() throws Exception {
        begin();
        end(0);
        List<String> seen = notices(6000);
        Log.i(TAG, "NOTICE ordinary: " + seen);
        assertEquals("the notification is gone", "none", seen.get(seen.size() - 1));
    }

    /** Away while it closes: one notification, with the words, until the film is closed; and the service with it. */
    @Test public void e_theNoticeWhileItClosesSlowly() throws Exception {
        begin();
        int clock = end(15_000);
        File film = only();
        shell("input keyevent 3");
        sleep(2000);
        for (int i = 0; i < 8; i++) {
            assertEquals("NOTICE slow, " + (i + 2) + " s after Stop", saving(), notice());
            assertTrue("the service is there", ServiceUtils.isServiceRunning(rig.app, RecordingService.class));
            sleep(1000);
        }
        until("the film is closed: the notification goes", 15_000, () -> notice().equals("none"));
        until("and the service", 3000, () -> !ServiceUtils.isServiceRunning(rig.app, RecordingService.class));
        whole("slow, left", film, clock);
    }

    /** What closes the film falls over: the notification goes all the same. */
    @Test public void f_theNoticeWhenClosingFails() throws Exception {
        begin();
        Object work = work();
        Field f = work.getClass().getDeclaredField("emptyTake");
        f.setAccessible(true);
        f.set(work, null);
        end(0);
        shell("input keyevent 3");
        until("the notification goes", 20_000, () -> notice().equals("none"));
        sleep(3000);
        assertEquals("and does not come back", "none", notice());
        until("and the service", 3000, () -> !ServiceUtils.isServiceRunning(rig.app, RecordingService.class));
    }

    /** It never comes to an end: after two minutes the notification goes, and the service. */
    @Test public void g_theNoticeAtTheLimit() throws Exception {
        begin();
        Object lock = field(field(field(work(), "glRecordingPipeline"), "mediaMuxer"), "muxerLock");
        Thread holds = new Thread(() -> {
            synchronized (lock) { SystemClock.sleep(150_000); }
        });
        holds.start();
        end(0);
        long stopped = SystemClock.elapsedRealtime();
        shell("input keyevent 3");
        sleep(105_000);
        assertEquals("NOTICE at 1 minute 45", saving(), notice());
        until("the notification goes at two minutes", 25_000, () -> notice().equals("none"));
        Log.i(TAG, "NOTICE gone " + (SystemClock.elapsedRealtime() - stopped) + " ms after Stop");
        holds.join();
        until("what closes the film has come to its end: the service goes", 15_000, () -> !ServiceUtils.isServiceRunning(rig.app, RecordingService.class));
        sleep(8000);
        assertEquals("and does not come back", "none", notice());
    }
}
