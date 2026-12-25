package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;

import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.ScreenRecordingState;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.capture.CameraPageFragment;
import com.fadcam.ui.livepage.ScreenPageFragment;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** What only the old camera Home did, done where it belongs now. Ids by name, so that it also compiles, and fails, on the app before. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class HomeLeanTest extends CameraRoomCase {

    private static final String MODE = "capture_ui_mode";

    @Before public void start() {
        String pkg = rig.app.getPackageName();
        shell("appops set " + pkg + " PROJECT_MEDIA allow");
        shell("appops set " + pkg + " SYSTEM_ALERT_WINDOW allow");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        waves(false, null);
    }

    @After public void end() {
        if (rig == null) return;
        stop();
        prefs.setScreenRecordingMuted(false);
        waves(false, null);
        prefs.sharedPreferences.edit().putString(MODE, "camera").commit();
    }

    private void waves(boolean on, String id) {
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_FADREC_LIVE_VIZ, on).putString(Constants.PREF_FADREC_LIVE_VIZ_STYLE, id).commit();
    }

    private View named(String id) {
        int n = rig.app.getResources().getIdentifier(id, "id", rig.app.getPackageName());
        assertTrue("there is no " + id, n != 0);
        return byId(n);
    }

    private void take() {
        rig.app.startActivity(new Intent(rig.app, TransparentPermissionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(TransparentPermissionActivity.EXTRA_START_HERE, true));
        until("a take of the screen", 20_000, () -> prefs.isScreenRecordingInProgress());
        sleep(2500);
    }

    private void stop() {
        if (!prefs.isScreenRecordingInProgress()) return;
        main(() -> {
            new MediaProjectionHelper(rig.app).stopScreenRecording();
            return null;
        });
        until("it stops", 20_000, () -> !prefs.isScreenRecordingInProgress());
        sleep(2500);
    }

    /** Muted once, for one take or because the microphone was not allowed that day, and every film after it was silent. */
    @Test public void a_aNewTakeIsHeard() {
        room();
        prefs.setScreenRecordingMuted(true);
        take();
        assertFalse("the new take is still muted", prefs.isScreenRecordingMuted());
        stop();
    }

    @Test public void b_muteInTheTake() {
        prefs.sharedPreferences.edit().putString(MODE, "screen").commit();
        room();
        View mute = named("capture_torch");
        assertFalse("nothing to mute between takes", shown(mute));
        take();
        until("the sound's button", 8000, () -> shown(named("capture_torch")));
        rig.shot("mute_off");
        tap(named("capture_torch"));
        until("muted", 5000, () -> prefs.isScreenRecordingMuted());
        sleep(1500);
        rig.shot("mute_on");
        tap(named("capture_torch"));
        until("heard again", 5000, () -> !prefs.isScreenRecordingMuted());
        stop();
        until("gone with the take", 8000, () -> !shown(named("capture_torch")));
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_NONE);
        take();
        assertFalse("a silent take has nothing to mute", shown(named("capture_torch")));
        stop();
    }

    private void page(Fragment f, String id) {
        room();
        main(() -> {
            OverlayNavUtil.show(activity(), f, "test");
            return null;
        });
        until("the page", 8000, () -> shown(named(id)));
        sleep(1500);
    }

    private void reach(View v) {
        main(() -> v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true));
        sleep(600);
    }

    @Test public void c_longTakes() {
        for (Fragment f : new Fragment[]{new CameraPageFragment(), new ScreenPageFragment()}) {
            page(f, f instanceof ScreenPageFragment ? "screen_page" : "camera_page");
            View row = named("long_takes");
            assertNotNull("the row", row);
            reach(row);
            rig.shot("long_takes_" + f.getClass().getSimpleName());
            tap(row);
            // Android's question is only looked at: it is never answered by a script.
            until("Android asks", 8000, () -> !main(() -> activity().hasWindowFocus()));
            sleep(800);
            rig.shot("long_takes_asks");
            shell("input keyevent 4");
            until("back on the page", 8000, () -> main(() -> activity().hasWindowFocus()));
        }
    }

    @Test public void d_theSoundOnTheFilm() {
        page(new ScreenPageFragment(), "screen_page");
        View row = named("screen_page_waves");
        assertNotNull("the row", row);
        PageTouch.open(row.getId());
        rig.shot("waves_off");
        View card = main(() -> cardAfter(named("screen_page"), rig.app.getString(rig.app.getResources()
                .getIdentifier("screen_page_waves_none", "string", rig.app.getPackageName()))));
        assertNotNull("a wave to choose", card);
        String name = card.getContentDescription().toString();
        tap(card);
        until("it is chosen", 4000, () -> prefs.sharedPreferences.getBoolean(Constants.PREF_FADREC_LIVE_VIZ, false));
        assertNotNull(name, prefs.sharedPreferences.getString(Constants.PREF_FADREC_LIVE_VIZ_STYLE, null));
        sleep(900);
        rig.shot("waves_on");
        take();
        assertEquals("a take runs with it", ScreenRecordingState.IN_PROGRESS.name(),
                prefs.sharedPreferences.getString(Constants.PREF_SCREEN_RECORDING_STATE, ""));
        stop();
    }

    /** The card beside the one of that name. */
    private static View cardAfter(View v, String name) {
        if (!(v instanceof ViewGroup)) return null;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            View k = g.getChildAt(i);
            if (k.isClickable() && name.contentEquals(String.valueOf(k.getContentDescription())) && i + 1 < g.getChildCount()) return g.getChildAt(i + 1);
            View deeper = cardAfter(k, name);
            if (deeper != null) return deeper;
        }
        return null;
    }
}
