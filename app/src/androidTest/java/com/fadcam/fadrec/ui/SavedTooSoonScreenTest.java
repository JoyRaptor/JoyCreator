package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.media.FileLine;
import com.fadcam.media.FragmentFileWriter;
import com.fadcam.media.RecorderSays;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** CAP-savedtoosoon with takes of the screen. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class SavedTooSoonScreenTest extends SavedTooSoonCase {
    /** A take of the screen with a storage slower than the recorder waits for. */
    @Test public void e_screenWithAVerySlowStorage() throws Exception {
        screen();
        FileLine line = line(work(ScreenRecordingService.class), 6);
        assertNotNull("the film's own file line", line);
        line.then(() -> SystemClock.sleep(45_000));
        stopped = SystemClock.elapsedRealtime();
        hit(R.id.capture_record);
        String card = null;
        while (!FileLine.allWritten()) {
            assertTrue("it is never written", SystemClock.elapsedRealtime() - stopped < 80_000);
            boolean up = says(word(R.string.library_recording_saved)) != null;
            if (up && card == null && !FileLine.allWritten()) card = (SystemClock.elapsedRealtime() - stopped) + " ms after Stop";
            sleep(300);
        }
        until("the notice", 10_000, () -> says(word(R.string.library_recording_saved)) != null);
        once("the screen");
        assertEquals("the notice said so before the film was written", null, card);
        mineToo();
    }

    /** Nothing of it fits on the phone: the take ends and holds nothing. */
    @Test public void f_screenWithoutAFilm() {
        FragmentFileWriter.fullAfterForTest = 1;
        toScreen();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> prefs.isScreenRecordingInProgress());
        stopped = SystemClock.elapsedRealtime();
        long end = stopped + 15_000;
        while (prefs.isScreenRecordingInProgress() && SystemClock.elapsedRealtime() < end) sleep(200);
        if (prefs.isScreenRecordingInProgress()) hit(R.id.capture_record);
        until("the take is over", 40_000, () -> !prefs.isScreenRecordingInProgress());
        sleep(6000);
        Log.i(TAG, "NO FILM | files " + fresh());
        assertEquals("a take without a film is called saved", "[]", said.toString());
        mine.addAll(fresh());
    }

    @Test public void i_theLastPiecesOfTheScreenDoNotFit() throws Exception {
        screen();
        somethingWritten();
        fullOnceStopped(line(work(ScreenRecordingService.class), 6));
        stopped = SystemClock.elapsedRealtime();
        hit(R.id.capture_record);
        sleep(1500);
        fullNow();
        until("the take is over", 40_000, () -> !prefs.isScreenRecordingInProgress());
        written(40_000);
        shortened();
        mineToo();
    }

    @Test public void k_nothingOfTheScreenFits() throws Exception {
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        toScreen();
        hit(R.id.capture_record);
        until("its file line", 30_000, () -> prefs.isScreenRecordingInProgress() && line(work(ScreenRecordingService.class), 6) != null);
        fullOnceStopped(line(work(ScreenRecordingService.class), 6));
        until("filming", 30_000, () -> clock() >= 4);
        stopped = SystemClock.elapsedRealtime();
        hit(R.id.capture_record);
        sleep(1500);
        fullNow();
        until("the take is over", 40_000, () -> !prefs.isScreenRecordingInProgress());
        written(40_000);
        nothingKept();
    }

    /** The storage stands still for longer than the recorder waits, and then it writes everything: nothing of the film may go. */
    @Test public void o_stuckAndThenItWritesEverything() throws Exception {
        toScreen();
        int clock = stuck();
        stoodStill("the screen");
        whole("the screen, stuck", mineToo(), clock);
    }

    /** The same with a film in a folder that the person chose, as on a card. */
    @Test public void p_stuckInAChosenFolder() throws Exception {
        androidx.documentfile.provider.DocumentFile root = chosenFolder();
        java.util.List<android.net.Uri> there = PressWaitsTest.films(root);
        try {
            icon();
            until("the app is back", 15_000, () -> HoverRig.main(() -> activity().hasWindowFocus()));
            toScreen();
            stoodStillIn(root, there, stuck());
        } finally {
            prefs.setCustomStorageUri(null);
        }
    }

    /** CAP-oldfilmstopsnew: with "Stay ready to record" the same recorder films the next take, and then the older film's write fails. */
    @Test public void q_theOlderFilmFails() throws Exception { olderFails(false); }

    /** After that the take that runs has its own misfortune: its last pieces do not fit. The person hears that it is shorter, once. */
    @Test public void r_itsOwnEndDoesNotFit() throws Exception { olderFails(true); }

    private void olderFails(boolean nextToo) throws Exception {
        com.fadcam.fadrec.MediaProjectionHelper.setStayReady(rig.app, true);
        try {
            toScreen();
            prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
            prefs.setScreenRecordingMuted(false);
            hit(R.id.capture_record);
            until("its file line", 30_000, () -> prefs.isScreenRecordingInProgress() && line(work(ScreenRecordingService.class), 6) != null);
            Object work = work(ScreenRecordingService.class);
            standsStill(line(work, 6), -1);
            until("filming", 30_000, () -> clock() >= 6);
            FragmentFileWriter older = find(FragmentFileWriter.class, work, 6);
            stopped = SystemClock.elapsedRealtime();
            hit(R.id.capture_record);
            until("the recorder waits no longer for the older film", 50_000, () -> !prefs.isScreenRecordingInProgress());
            mineToo();
            sleep(2000);
            hit(R.id.capture_record);
            until("the next take films", 40_000, () -> prefs.isScreenRecordingInProgress() && !fresh().isEmpty() && clock() >= 8);
            Log.i(TAG, "OLDER FAILS | the same recorder films the next take: " + (work == work(ScreenRecordingService.class)));
            failsNow("the screen", older, prefs::isScreenRecordingInProgress);
            if (nextToo) {
                somethingWritten();
                fullOnceStopped(line(field(work, work.getClass().getSimpleName().startsWith("Old") ? "recordingPipeline" : "film"), 6));
            }
            int second = clock();
            stopped = SystemClock.elapsedRealtime();
            hit(R.id.capture_record);
            if (nextToo) {
                sleep(1500);
                fullNow();
            }
            until("the take is over", 40_000, () -> !prefs.isScreenRecordingInProgress());
            written(40_000);
            sleep(3000);
            if (nextToo) {
                shortened();
                mineToo();
            } else whole("the next take", mineToo(), second);
        } finally {
            com.fadcam.fadrec.MediaProjectionHelper.setStayReady(rig.app, false);
        }
    }

    /** A take whose storage writes nothing from its first moment on, stopped. What the clock said. */
    private int stuck() throws Exception {
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        hit(R.id.capture_record);
        until("its file line", 30_000, () -> prefs.isScreenRecordingInProgress() && line(work(ScreenRecordingService.class), 6) != null);
        standsStill(line(work(ScreenRecordingService.class), 6), -1);
        until("filming", 30_000, () -> clock() >= 6);
        said.clear();
        int clock = clock();
        stopped = SystemClock.elapsedRealtime();
        hit(R.id.capture_record);
        return clock;
    }
}
