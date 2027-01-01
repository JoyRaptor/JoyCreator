package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.ui.HoverRig.C;
import com.fadcam.media.OldRecorder;
import com.fadcam.media.RecorderSays;
import com.fadcam.services.EndlessEncoder;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.HashSet;
import java.util.Set;

/**
 * CAP-screentail: Record pressed on the widget while the last pictures of the take before are still waited for, here as long as the
 * recorder ever waits. That press does no harm, and the widget films again right afterwards. What the press is told is not asked here:
 * the widget keeps it to itself until CAP-startrefused.
 */
@RunWith(AndroidJUnit4.class)
public class HoverScreenEndTest extends HoverCase {
    private static final String TAG = "ScreenEnd";
    private final Set<File> before = new HashSet<>();
    private SharedPreferencesManager prefs;
    private boolean pauses, had, was;

    @Override void before() {
        walk(rig.app.getExternalFilesDir(null), before);
        walk(rig.app.getFilesDir(), before);
        prefs = SharedPreferencesManager.getInstance(rig.app);
        pauses = prefs.isMenuAutoPauseEnabled();
        prefs.setMenuAutoPauseEnabled(false);
        had = OldRecorder.saved(rig.app);
        was = OldRecorder.on(rig.app);
        OldRecorder.set(rig.app, true);
        OldRecorder.wokeForTest = null;
        RecorderSays.saidForTest.clear();
    }

    @After public void settingsBack() throws Exception {
        EndlessEncoder.set(false);
        if (prefs == null) return;
        prefs.setMenuAutoPauseEnabled(pauses);
        if (had) OldRecorder.set(rig.app, was);
        else OldRecorder.forget(rig.app);
        for (File f : films()) f.delete();      // only what this test filmed
    }

    @Test @Covers("R6") public void menu() throws Exception { pressedInTheWait(C.RECORD, C.STOP); }

    @Test @Covers({"R6", "B1"}) public void smallBar() throws Exception {
        rig.press(C.COMPACT);
        until("the bar", 4000, () -> rig.shown(C.BAR));
        pressedInTheWait(C.BAR_RECORD, C.BAR_RECORD);
    }

    private void pressedInTheWait(C record, C stop) throws Exception {
        rig.openMenu();
        tap(rig.find(record));
        films(1);
        assertTrue("this app does not wait for the encoder's end", EndlessEncoder.set(true));
        rig.openMenu();
        tap(rig.find(stop));
        long asked = SystemClock.elapsedRealtime();
        until("LOST: the widget stops showing a take while it is saved", 3000, () -> !rig.shown(C.PAUSE) && !rig.shown(C.BAR_PAUSE));
        tap(rig.find(record));
        long pressed = SystemClock.elapsedRealtime() - asked;
        assertTrue("the test came too late: pressed " + pressed + " ms after Stop", prefs.isScreenRecordingInProgress());
        rig.shot("21_pressed_in_the_wait_" + record);
        until("the take is saved", 15_000, () -> !prefs.isScreenRecordingInProgress());
        Log.i(TAG, "widget, " + record + ": pressed " + pressed + " ms after Stop, saved after " + (SystemClock.elapsedRealtime() - asked)
                + " ms, words said: " + RecorderSays.saidForTest.size());
        EndlessEncoder.set(false);
        assertEquals("the press in the wait began a take", 1, films().size());

        rig.openMenu();
        until("LOST: ready to record again", 4000, () -> shown(rig.find(record)) && !rig.shown(C.STOP) && !rig.shown(C.BAR_PAUSE));
        tap(rig.find(record));
        films(2);
        rig.openMenu();
        tap(rig.find(stop));
        until("the next take is saved", 15_000, () -> !prefs.isScreenRecordingInProgress());
        assertEquals("the recorder that filmed", "old", OldRecorder.wokeForTest);
    }

    /** Waits until so many films have film in them and the widget shows a take. */
    private void films(int many) {
        until("LOST: take " + many + " begins", 40_000, () -> {
            Set<File> all = films();
            for (File f : all) if (f.length() < 5000) return false;
            return all.size() == many && prefs.isScreenRecordingInProgress();
        });
    }

    private Set<File> films() {
        Set<File> now = new HashSet<>();
        walk(rig.app.getExternalFilesDir(null), now);
        walk(rig.app.getFilesDir(), now);
        now.removeAll(before);
        return now;
    }

    private static void walk(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".mp4")) out.add(f);
        }
    }
}
