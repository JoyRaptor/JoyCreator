package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.media.FileLine;
import com.fadcam.media.FragmentFileWriter;
import com.fadcam.media.RecorderSays;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.util.Collections;

/** CAP-savedtoosoon: "Recording saved" is said when the film is closed and the storage has all of it, once, and not before. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class SavedTooSoonTest extends SavedTooSoonCase {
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
        somethingWritten();
        fullOnceStopped(line(field(work(), "glRecordingPipeline"), 4));
        stop(0);
        fullNow();
        written(40_000);
        shortened();
        mineToo();
    }

    /** The storage is full before the first piece of a short film is on it, and nobody knows before Stop: the film is lost, and that is said. */
    @Test public void j_nothingOfItFits() throws Exception {
        walkIn();
        mode(R.string.capture_ui_mode_camera_hint);
        until("the camera's picture", 30_000, CameraRoomCase::live);
        hit(R.id.capture_record);
        until("its file line", 30_000, () -> prefs.isRecordingInProgress() && line(field(work(), "glRecordingPipeline"), 4) != null);
        fullOnceStopped(line(field(work(), "glRecordingPipeline"), 4));
        until("filming", 30_000, () -> clock() >= 4);
        stop(0);
        fullNow();
        written(40_000);
        nothingKept();
    }

    /** The same with a storage so slow that the recorder no longer waits for it: one sentence, a true one, and none more at the next start. */
    @Test public void l_veryslowAndNothingOfItFits() throws Exception {
        walkIn();
        mode(R.string.capture_ui_mode_camera_hint);
        until("the camera's picture", 30_000, CameraRoomCase::live);
        hit(R.id.capture_record);
        until("its file line", 30_000, () -> prefs.isRecordingInProgress() && line(field(work(), "glRecordingPipeline"), 4) != null);
        fullOnceStopped(line(field(work(), "glRecordingPipeline"), 4));
        until("filming", 30_000, () -> clock() >= 4);
        stop(0);
        sleep(42_000);
        fullNow();
        written(40_000);
        for (File f : fresh()) Log.i(TAG, "VERY SLOW AND FULL | " + f.getName() + " " + f.length() + " bytes");
        nothingKept();
    }

    /** Two films in a row, each longer with the storage than the recorder waits, and nothing of either fits: each is told as lost, neither as kept. */
    @Test public void m_twoVerySlowAndNothingFits() throws Exception {
        walkIn();
        mode(R.string.capture_ui_mode_camera_hint);
        until("the camera's picture", 30_000, CameraRoomCase::live);
        hit(R.id.capture_record);
        until("its file line", 30_000, () -> prefs.isRecordingInProgress() && line(field(work(), "glRecordingPipeline"), 4) != null);
        Object work = work();
        fullOnceStopped(line(field(work, "glRecordingPipeline"), 4));
        until("filming", 30_000, () -> clock() >= 4);
        stop(0);
        File one = mineToo();
        until("the recorder waits no longer for the older film", 50_000, () -> !closes(work));
        next();
        until("the next one's file line", 30_000, () -> line(field(work(), "glRecordingPipeline"), 4) != null);
        fullOnceStopped(line(field(work(), "glRecordingPipeline"), 4));
        until("filming", 30_000, () -> clock() >= 4);
        stop(0);
        sleep(34_000);
        Log.i(TAG, "TWO VERY SLOW | said before the storage answers " + RecorderSays.saidForTest.size() + " | " + one.getName() + " " + one.length() + " bytes, and " + fresh());
        fullNow();
        written(40_000);
        nothingKept(2);
        assertTrue("the older film's empty file is still there", !one.exists());
    }

    /** The storage stands still for longer than the recorder waits, and then it writes everything: nothing of the film may go. */
    @Test public void o_stuckAndThenItWritesEverything() throws Exception {
        walkIn();
        mode(R.string.capture_ui_mode_camera_hint);
        int clock = stuck();
        stoodStill("the camera");
        whole("stuck", mineToo(), clock);
    }

    /** The same with a film in a folder that the person chose, as on a card. */
    @Test public void p_stuckInAChosenFolder() throws Exception {
        HoverRig.shell("mkdir -p /sdcard/JoyTest");
        java.lang.reflect.Method choose = Class.forName("cc.joycreator.avatar.emu.AvatarSendToStudioTest")
                .getDeclaredMethod("chooseFolder", android.content.Context.class, File.class, StringBuilder.class);
        choose.setAccessible(true);
        File out = new File(rig.app.getFilesDir(), "avatar-emu/folder");
        out.mkdirs();
        picker(true);           // the walk switches it off
        choose.invoke(null, rig.app, out, new StringBuilder());
        picker(false);
        android.net.Uri tree = com.fadcam.joyfolder.android.JoyFolderHome.treeUri(rig.app);
        prefs.setCustomStorageUri(String.valueOf(tree));
        androidx.documentfile.provider.DocumentFile root = androidx.documentfile.provider.DocumentFile.fromTreeUri(rig.app, tree);
        java.util.List<android.net.Uri> there = PressWaitsTest.films(root);
        try {
            icon();
            until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
            walkIn();
            mode(R.string.capture_ui_mode_camera_hint);
            int clock = stuck();
            while (SystemClock.elapsedRealtime() - stopped < 45_000) sleep(200);
            goesOn();
            written(40_000);
            sleep(4000);
            java.util.List<android.net.Uri> made = PressWaitsTest.films(root);
            made.removeAll(there);
            Log.i(TAG, "STUCK | a chosen folder | files " + made + " | said " + said + " " + RecorderSays.saidForTest);
            assertEquals("one new film in the folder", 1, made.size());
            try (android.os.ParcelFileDescriptor in = rig.app.getContentResolver().openFileDescriptor(made.get(0), "r")) {
                whole("stuck in a chosen folder", null, in.getFileDescriptor(), clock);
            }
            once("a chosen folder");
        } finally {
            prefs.setCustomStorageUri(null);
        }
    }

    /** A take whose storage writes nothing from its first moment on, stopped. What the clock said. */
    private int stuck() throws Exception {
        until("the camera's picture", 30_000, CameraRoomCase::live);
        hit(R.id.capture_record);
        until("its file line", 30_000, () -> prefs.isRecordingInProgress() && line(field(work(), "glRecordingPipeline"), 4) != null);
        standsStill(line(field(work(), "glRecordingPipeline"), 4), -1);
        until("filming", 30_000, () -> clock() >= 6);
        return stop(0);
    }
}
