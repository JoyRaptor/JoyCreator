package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.database.Cursor;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.Log;
import com.fadcam.ui.DebugLogBottomSheetFragment;
import com.fadcam.ui.joybot.JoybotSwitch;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** The debug log as a person meets it: the switch on its page, what is then written, and looking through it. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class LogOnPhoneTest extends CameraRoomCase {

    @Before public void off() {
        if (prefs == null) return;
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_DEBUG_DATA, false).commit();
        Log.setDebugEnabled(false);
        sleep(600);
        Log.deleteLog(rig.app);
    }

    @After public void offAgain() { off(); }

    /** One of the lines the app really has (FragmentNav): of any other no word is kept. */
    private static final String LINE = "prewarmFragmentIfMissing: Failed for position ";

    @Test public void a_offWritesNothingAndMakesNoFile() {
        assertEquals("no file to begin with", 0, files());
        room();
        FLog.w("FragmentNav", LINE + 11);
        FLog.e("LogOnPhoneTest", "Camera failed", new IllegalStateException("closed"));
        Log.setRecordingActive(true);
        sheet();
        sleep(1500);
        rig.shot("log_off");
        assertEquals("nothing is written, and looking at it makes no file", 0, files());
        assertEquals("", Log.readLogAsHtml(rig.app));
    }

    @Test public void b_theSwitchTurnsItOn() {
        room();                          // today's app: the old Home, which used to start the log, is never opened
        sheet();
        tap(inSheet(JoybotSwitch.class));
        until("the choice is kept", 3000, () -> prefs.isDebugLoggingEnabled());
        FLog.w("FragmentNav", LINE + 11);
        FLog.w("FragmentNav", LINE + "of 'our last film' https://a.example/x?key=1 token=SECRETabc123");
        FLog.w("DocEdit", "could not read our last film");
        FLog.e("LogOnPhoneTest", "Camera failed", new IllegalStateException("closed"));
        until("what the app says is written", 8000, () -> Log.readLogAsHtml(rig.app).contains(LINE + 11));
        until("the start of a line about a film", 8000, () -> Log.readLogAsHtml(rig.app).contains("could not read"));
        until("faults too", 8000, () -> Log.readLogAsHtml(rig.app).contains("IllegalStateException"));
        String log = Log.readLogAsHtml(rig.app);
        for (String s : new String[]{"our last film", "a.example", "SECRET"}) assertFalse(s + " is in the log", log.contains(s));
        assertTrue("which app and phone", log.contains("Debug logging enabled. App="));
        assertEquals("one file", 1, files());

        close();
        sheet();
        sleep(2500);
        rig.shot("log_on");
        tap(inSheet(JoybotSwitch.class));
        until("off again", 3000, () -> !prefs.isDebugLoggingEnabled());
        sleep(1500);
        FLog.w("FragmentNav", LINE + 12);
        sleep(1500);
        assertFalse("nothing more is written", Log.readLogAsHtml(rig.app).contains(LINE + 12));
    }

    /** The places of the words were counted in the bare text, but the row shows it with its spaces drawn together. */
    @Test public void z_lookingForWordsKeepsTheAppOpen() {
        room();
        Log.init(rig.app);
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_DEBUG_DATA, true).commit();
        Log.setDebugEnabled(true);
        Log.w("FragmentNav", LINE + "1                                        222");
        until("the row is written", 8000, () -> Log.readLogAsHtml(rig.app).contains("222"));
        sheet();
        sleep(1500);
        EditText words = inSheet(EditText.class);
        main(() -> {
            words.setText("222");
            return null;
        });
        sleep(2500);
        rig.shot("log_search");
        assertTrue("the page is still there", shown(inSheet(EditText.class)));
    }

    private void sheet() {
        main(() -> {
            DebugLogBottomSheetFragment.newInstance().show(activity().getSupportFragmentManager(), "log_test");
            return null;
        });
        until("the log's page", 8000, () -> inSheet(JoybotSwitch.class) != null);
        main(() -> {        // pulled all the way up: on a wide tablet it opens as a strip at the bottom
            ((BottomSheetDialog) ((DebugLogBottomSheetFragment) activity().getSupportFragmentManager().findFragmentByTag("log_test")).getDialog())
                    .getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
            return null;
        });
        sleep(1200);
    }

    /** On the log's own page, and to be seen: the room under it has switches too, and the page's layout has a hidden one. */
    private <T extends View> T inSheet(Class<T> kind) {
        return main(() -> {
            Fragment f = activity().getSupportFragmentManager().findFragmentByTag("log_test");
            View top = f == null || f.getView() == null ? null : f.getView().getRootView();
            return top == null ? null : first(top, kind);
        });
    }

    private static <T extends View> T first(View v, Class<T> kind) {
        if (kind.isInstance(v) && shown(v)) return kind.cast(v);
        for (int i = 0; v instanceof ViewGroup && i < ((ViewGroup) v).getChildCount(); i++) {
            T t = first(((ViewGroup) v).getChildAt(i), kind);
            if (t != null) return t;
        }
        return null;
    }

    private void close() {
        main(() -> {
            ((DebugLogBottomSheetFragment) activity().getSupportFragmentManager().findFragmentByTag("log_test")).dismissNow();
            return null;
        });
        sleep(800);
    }

    private int files() {
        try (Cursor c = rig.app.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, new String[]{"_id"},
                "_display_name LIKE 'JoyCreator_debug%'", null, null)) {
            return c == null ? 0 : c.getCount();
        }
    }
}
