package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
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
import com.fadcam.ui.livestrip.LiveJobs;
import com.fadcam.ui.livestrip.LiveStrip;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** CAP-savedtoosoon: "Recording saved" is said when the film is closed and the storage has all of it, once, and not before. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class SavedTooSoonTest extends LeftAndBackCase {
    private static final int SOON = 1, IN_TIME = 0;
    /** Each time the strip began to say it: whether a film was still being written then. */
    private final List<Integer> said = Collections.synchronizedList(new java.util.ArrayList<>());
    private volatile boolean stands;
    private long stopped;

    private final LiveJobs.Listener hears = () -> {
        LiveJobs.Job j = LiveStrip.JOBS.lead(SystemClock.elapsedRealtime());
        boolean now = j != null && j.kind == LiveJobs.Kind.RECORDING && j.state == LiveJobs.State.DONE;
        if (now && !stands) {
            said.add(FileLine.allWritten() ? IN_TIME : SOON);
            Log.i(TAG, "SAID SAVED | " + (stopped == 0 ? "before any Stop" : (SystemClock.elapsedRealtime() - stopped) + " ms after Stop") + " | all written " + FileLine.allWritten());
        }
        stands = now;
    };

    @Before public void listen() { LiveStrip.JOBS.addListener(hears); }

    @After public void listenNoMore() {
        LiveStrip.JOBS.removeListener(hears);
        FragmentFileWriter.fullAfterForTest = -1;
    }

    @Test public void a_aSlowFilm() throws Exception {
        begin();
        int clock = stop(12_000);
        written(40_000);
        once("a slow film");
        until("the words stand on the screen", 5000, () -> says(word(R.string.livestrip_done_recording)) != null);
        rig.shot(shot("saved"));
        whole("a slow film", mineToo(), clock);
    }

    /** The app is left and opened again meanwhile: it asks the recorder how it is, and hears that nothing films. */
    @Test public void b_leftAndBackWhileItCloses() throws Exception {
        begin();
        int clock = stop(18_000);
        covered();
        written(40_000);
        once("left and back");
        whole("left and back", mineToo(), clock);
    }

    /** The older film is closed while the next take runs: nothing is said then. Its own word comes after its own Stop. */
    @Test public void c_theNextTakeRunsWhenTheOlderIsClosed() throws Exception {
        begin();
        Object work = work();
        int first = stop(20_000);
        File one = mineToo();
        next();
        until("the older film is closed", 40_000, () -> !closes(work));
        sleep(4000);
        assertEquals("said while the next take runs (1 = too soon)", "[]", said.toString());
        int second = stop(0);
        written(20_000);
        once("the next take");
        whole("older", one, first);
        whole("newer", mineToo(), second);
    }

    /** The next take is over before the older film is closed: one word, when both are. */
    @Test public void d_bothClose() throws Exception {
        begin();
        int first = stop(25_000);
        File one = mineToo();
        next();
        sleep(3000);
        int second = stop(0);
        written(50_000);
        once("both");
        whole("older", one, first);
        whole("newer", mineToo(), second);
    }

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

    /** The storage does not answer for longer than anybody waits: the person hears that it is not certain, once, and never that it is saved. */
    @Test public void g_nobodyKnows() throws Exception {
        begin();
        RecorderSays.saidForTest.clear();
        stop(140_000);
        while (SystemClock.elapsedRealtime() - stopped < 117_000) sleep(500);
        int id = rig.app.getResources().getIdentifier("record_maybe_saved", "string", rig.app.getPackageName());
        int before = Collections.frequency(RecorderSays.saidForTest, id);
        sleep(6000);
        int after = Collections.frequency(RecorderSays.saidForTest, id);
        rig.shot(shot("not_certain"));
        written(40_000);
        sleep(3000);
        Log.i(TAG, "NOBODY KNOWS | said before two minutes " + before + ", after " + after + ", at the end " + Collections.frequency(RecorderSays.saidForTest, id) + " | saved " + said);
        mineToo();
        assertEquals("called saved", "[]", said.toString());
        assertTrue("this app has no such words", id != 0);
        assertEquals("before the two minutes", 0, before);
        assertEquals("after them", 1, after);
        assertEquals("once", 1, Collections.frequency(RecorderSays.saidForTest, id));
    }

    /** The last pieces do not fit any more: the film is kept and shorter, and that is said, once, and not that it is saved. */
    @Test public void h_theLastPiecesDoNotFit() throws Exception {
        begin();
        FileLine line = line(work(), 6);
        assertNotNull("the film's own file line", line);
        line.then(() -> FragmentFileWriter.fullAfterForTest = 1);
        RecorderSays.saidForTest.clear();
        stop(0);
        written(40_000);
        shortened();
        mineToo();
    }

    @Test public void i_theLastPiecesOfTheScreenDoNotFit() throws Exception {
        screen();
        FileLine line = line(work(ScreenRecordingService.class), 6);
        assertNotNull("the film's own file line", line);
        line.then(() -> FragmentFileWriter.fullAfterForTest = 1);
        RecorderSays.saidForTest.clear();
        stopped = SystemClock.elapsedRealtime();
        hit(R.id.capture_record);
        until("the take is over", 40_000, () -> !prefs.isScreenRecordingInProgress());
        written(40_000);
        shortened();
        mineToo();
    }

    // ----

    private void shortened() {
        sleep(4000);
        int told = Collections.frequency(RecorderSays.saidForTest, R.string.record_stopped_write_problem);
        boolean card = says(word(R.string.library_recording_saved)) != null;
        Log.i(TAG, "SHORTENED | told " + told + " | saved " + said + " | the card " + card + " | files " + fresh());
        rig.shot(shot("shortened"));
        assertEquals("called saved", "[]", said.toString());
        assertTrue("the card says it is saved", !card);
        assertEquals("told that it is shorter", 1, told);
    }

    private int stop(int slow) throws Exception {
        said.clear();
        stopped = SystemClock.elapsedRealtime();
        return end(slow);
    }

    private void written(long ms) {
        until("all is written", ms, FileLine::allWritten);
        Log.i(TAG, "ALL WRITTEN | " + (SystemClock.elapsedRealtime() - stopped) + " ms after Stop | said so far " + said);
    }

    private void once(String how) {
        long end = SystemClock.elapsedRealtime() + 8000;
        while (said.isEmpty() && SystemClock.elapsedRealtime() < end) sleep(100);
        sleep(2000);
        assertEquals(how + ": called saved (1 = while it was still being written, 0 = when it was)", "[0]", said.toString());
    }

    private File mineToo() {
        File f = only();
        before.add(f);
        mine.add(f);
        return f;
    }

    private void next() {
        covered();
        sleep(700);
        tap(byId(R.id.capture_record));
        until("the next take films", 40_000, () -> prefs.isRecordingInProgress() && !fresh().isEmpty());
    }

    private void toScreen() {
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        walkIn();
        mode(R.string.capture_ui_mode_screen_hint);
    }

    private void screen() {
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        toScreen();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> prefs.isScreenRecordingInProgress() && clock() >= 5);
    }

    private static Object work(Class<?> service) throws Exception {
        Object thread = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
        for (Object s : ((Map<?, ?>) field(thread, "mServices")).values()) if (service.isInstance(s)) return field(s, "work");
        throw new AssertionError("no " + service.getSimpleName());
    }

    /** Each recorder keeps it somewhere else. */
    private static FileLine line(Object in, int deep) throws Exception {
        if (in instanceof FileLine) return (FileLine) in;
        if (in == null || deep == 0) return null;
        for (Class<?> c = in.getClass(); c != null && (c.getName().startsWith("com.fadcam") || c.getName().startsWith("cc.joycreator")); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType().isPrimitive() || Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                FileLine found = line(f.get(in), deep - 1);
                if (found != null) return found;
            }
        }
        return null;
    }
}
