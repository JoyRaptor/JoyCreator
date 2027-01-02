package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.media.FileLine;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.livestrip.LiveJobs;
import com.fadcam.ui.livestrip.LiveStrip;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * CAP-heldcrash: the service of a take is gone before its film is closed, and then the recorder's last step comes to it. That ended
 * the app. The film must be whole and called saved, and the notification of a newer take is not touched.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class HeldCrashTest extends LeftAndBackCase {
    /** What the strip said of each recording that ended, as it changed. */
    private final List<LiveJobs.State> said = new CopyOnWriteArrayList<>();
    private final LiveJobs.Listener hears = () -> {
        LiveJobs.Job j = LiveStrip.JOBS.lead(SystemClock.elapsedRealtime());
        if (j != null && j.kind == LiveJobs.Kind.RECORDING && (said.isEmpty() || said.get(said.size() - 1) != j.state)) said.add(j.state);
    };

    @Before public void listen() { LiveStrip.JOBS.addListener(hears); }

    @After public void deaf() { LiveStrip.JOBS.removeListener(hears); }

    /** As it was seen: Stop, the picture asked for at once, the service ended from outside, and then the film is closed. */
    @Test public void a_theServiceIsEndedWhileTheFilmCloses() throws Exception {
        begin();
        Object work = work();
        int clock = end(6000);
        File film = only();
        mine.add(film);
        rig.app.startService(new Intent(rig.app, RecordingService.class).setAction(Constants.INTENT_ACTION_START_PREVIEW_ONLY));
        sleep(1000);
        rig.app.stopService(new Intent(rig.app, RecordingService.class));
        until("the service is gone", 5000, () -> gone(work));
        assertTrue("the film was closed too soon for this case", closes(work));
        until("the film is closed", 30_000, () -> !closes(work) && FileLine.allWritten());
        sleep(1500);
        Log.i(TAG, "HELD | ended from outside | said " + said);
        assertEquals("called saved", LiveJobs.State.DONE, said.get(said.size() - 1));
        whole("ended from outside", film, clock);
    }

    /** A newer take films when the older film is closed: its notification stays what it was. */
    @Test public void b_theNextTakesNotificationStays() throws Exception { next(false); }

    /** The same, and the older film was given up after its two minutes, before it was closed. */
    @Test public void c_givenUpAndClosedAfterAll() throws Exception { next(true); }

    private void next(boolean givenUp) throws Exception {
        begin();
        Object work = work();
        int clock = end(25_000);
        File first = only();
        before.add(first);
        mine.add(first);
        covered();
        sleep(1000);
        tap(byId(R.id.capture_record));
        until("the second films", 40_000, () -> prefs.isRecordingInProgress() && !fresh().isEmpty());
        sleep(3000);
        assertTrue("the older service is not gone", gone(work));
        assertTrue("the older film was closed too soon for this case", closes(work));
        String says = notice();
        assertFalse("no notification of the take: " + says, says.equals("none") || says.equals(saving()));
        if (givenUp) main(() -> {
            ((Runnable) field(field(work, "host"), "enough")).run();
            return null;
        });
        String wrong = null;
        boolean was = true;
        for (long end = SystemClock.elapsedRealtime() + 40_000, until = Long.MAX_VALUE; SystemClock.elapsedRealtime() < until; sleep(50)) {
            assertTrue("the older film is never closed", SystemClock.elapsedRealtime() < end);
            String now = notice();
            if (wrong == null && !now.equals(says)) wrong = "the notification of the take says " + now + " and not " + says;
            if (was && !closes(work)) {
                was = false;
                until = SystemClock.elapsedRealtime() + 2500;
            }
        }
        Log.i(TAG, "HELD | the next take films" + (givenUp ? ", the older given up" : "") + " | wrong: " + wrong);
        assertTrue("the newer take is over", prefs.isRecordingInProgress());
        int second = end(0);
        until("the newer film is closed", 30_000, () -> FileLine.allWritten() && !prefs.isRecordingInProgress());
        sleep(8000);
        mine.addAll(fresh());
        assertEquals("called saved", LiveJobs.State.DONE, said.get(said.size() - 1));
        whole("the older", first, clock);
        whole("the newer", fresh().iterator().next(), second);
        assertEquals("nothing went wrong on the way", null, wrong);
    }

    /** Android has ended the service this recorder belongs to. */
    private static boolean gone(Object work) {
        return main(() -> field(field(work, "host"), "work") == null);
    }
}