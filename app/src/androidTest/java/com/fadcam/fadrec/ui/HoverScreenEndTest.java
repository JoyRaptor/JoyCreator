package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.ui.HoverRig.C;
import com.fadcam.media.OldRecorder;
import com.fadcam.media.RecorderSays;
import com.fadcam.services.EndlessEncoder;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * CAP-screentail: the widget while the last pictures of a take are still waited for, here as long as the recorder ever waits. It goes on
 * showing Stop, a press on that does no harm, the notification says what is happening, and right afterwards the widget films again.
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
        CameraRoomCase.picker(true);
        if (had) OldRecorder.set(rig.app, was);
        else OldRecorder.forget(rig.app);
        for (File f : films()) f.delete();      // only what this test filmed
    }

    @Test @Covers("R6") public void menu() throws Exception { pressedInTheWait(C.RECORD, C.STOP, () -> rig.shown(C.STOP)); }

    @Test @Covers({"R6", "B1"}) public void smallBar() throws Exception {
        rig.press(C.COMPACT);
        until("the bar", 4000, () -> rig.shown(C.BAR));
        // one button for both, told by its icon; Pause is always there and only turns grey
        pressedInTheWait(C.BAR_RECORD, C.BAR_RECORD, () -> "stop".equals(rig.words(C.BAR_RECORD)));
    }

    /** Begun with the floating button, ended by the Stop in Joybot's chat: the widget shows at once that nothing is recorded. */
    @Test @Covers("R6") public void stoppedInTheApp() {
        prefs.sharedPreferences.edit().putBoolean(com.fadcam.Constants.FIRST_INSTALL_CHECKED_KEY, true)
                .putBoolean(com.fadcam.Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        rig.openMenu();
        tap(rig.find(C.RECORD));
        films(1);
        CameraRoomCase.picker(false);           // no folder picker: the app does not begin with the folder question
        rig.floorAside(true);
        rig.app.startActivity(new android.content.Intent(rig.app, com.fadcam.MainActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
        until("LOST: Joybot in the app", 40_000, () -> HoverRig.shown(JoybotRecordsTest.orb()));
        sleep(2500);
        org.junit.Assert.assertFalse("he stays himself in a film of the screen", JoybotRecordsTest.red(JoybotRecordsTest.orb()));
        rig.shot("22_take_shown_in_the_app");
        tap(JoybotRecordsTest.orb());
        until("LOST: his chat offers Stop", 15_000, () -> HoverRig.shown(HoverRig.byId(R.id.joybot_take_stop)));
        assertTrue("LOST: Stop stands first in his chat", JoybotRecordsTest.standsFirst(HoverRig.byId(R.id.joybot_take_stop)));
        sleep(1500);
        rig.shot("22b_his_chat");
        tap(HoverRig.byId(R.id.joybot_take_stop));
        until("the take is saved", 20_000, () -> !prefs.isScreenRecordingInProgress());
        assertEquals("one film", 1, films().size());
        rig.floorAside(false);
        rig.openMenu();
        until("LOST: ready to record again", 4000, () -> rig.shown(C.RECORD) && !rig.shown(C.STOP));
        rig.shot("23_ready_after_the_stop_in_the_app");
    }

    /** @param take true while the widget shows a take */
    private void pressedInTheWait(C record, C stop, BooleanSupplier take) throws Exception {
        rig.openMenu();
        tap(rig.find(record));
        films(1);
        assertTrue("this app does not wait for the encoder's end", EndlessEncoder.set(true));
        rig.openMenu();
        until("LOST: the widget shows the take", 8000, () -> take.getAsBoolean());
        tap(rig.find(stop));
        long asked = SystemClock.elapsedRealtime();
        boolean shows = take.getAsBoolean();
        boolean says = saving();
        tap(rig.find(stop));
        long pressed = SystemClock.elapsedRealtime() - asked;
        assertTrue("the test came too late: pressed " + pressed + " ms after Stop", prefs.isScreenRecordingInProgress());
        assertTrue("LOST: the widget shows Stop until the film is closed", shows && take.getAsBoolean());
        assertTrue("the notification does not say that the end is being saved", says);
        rig.shot("21_pressed_in_the_wait_" + stop);
        until("the take is saved", 15_000, () -> !prefs.isScreenRecordingInProgress());
        Log.i(TAG, "widget, " + stop + ": pressed " + pressed + " ms after Stop, saved after " + (SystemClock.elapsedRealtime() - asked)
                + " ms, words said: " + said() + " of " + RecorderSays.saidForTest.size());
        EndlessEncoder.set(false);
        assertEquals("said", "[]", said().toString());
        assertEquals("the press in the wait did something to the films", 1, films().size());

        rig.openMenu();
        until("LOST: ready to record again", 4000, () -> rig.shown(record) && !take.getAsBoolean());
        tap(rig.find(record));
        films(2);
        rig.openMenu();
        tap(rig.find(stop));
        until("the next take is saved", 15_000, () -> !prefs.isScreenRecordingInProgress());
        assertEquals("the recorder that filmed", "old", OldRecorder.wokeForTest);
    }

    /** What the person was told, by name; but for the sound a slow machine lost, which is true there and has nothing to do with this. */
    private List<String> said() {
        List<String> all = new ArrayList<>();
        for (int w : RecorderSays.saidForTest) if (w != R.string.sound_has_gaps) all.add(rig.app.getResources().getResourceEntryName(w));
        return all;
    }

    private boolean saving() {
        String want = rig.app.getString(R.string.sound_still_saving);
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (want.contentEquals(String.valueOf(n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT)))) return true;
        }
        return false;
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
