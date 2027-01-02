package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.screen;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.opengl.PhoneHold;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/**
 * The owner's report of 1-1: on its side Capture did not turn the film, had no button for it, and the bars above and below
 * squeezed the picture. Here the phone is held both ways, and everything has to stay in sight and in reach.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class CaptureHeldTest extends CameraRoomCase {
    private static final int[] ALWAYS = {R.id.capture_back, R.id.capture_modes, R.id.capture_record, R.id.capture_torch,
            R.id.capture_flip, R.id.capture_shot, R.id.capture_eye, R.id.capture_turn};

    @After public void asItWas() {
        PhoneHold.holdForTest(-1);
        prefs.sharedPreferences.edit().remove(SharedPreferencesManager.PREF_VIDEO_ORIENTATION_FOLLOWS)
                .remove(SharedPreferencesManager.PREF_VIDEO_ORIENTATION).remove("film_way_turned_at").apply();
    }

    private boolean wide() {
        return SharedPreferencesManager.ORIENTATION_LANDSCAPE.equals(prefs.getVideoOrientation());
    }

    private void inSight(String how) { inSight(how, false); }

    /** @param script the teleprompter's own controls stand in the column; the three pages' words come back when it is closed */
    private void inSight(String how, boolean script) {
        Rect all = new Rect(0, 0, screen().getWidth(), screen().getHeight());
        for (int id : ALWAYS) {
            if (script && id == R.id.capture_modes) continue;
            Rect r = place(byId(id));
            assertTrue(how + ": in sight and whole: " + rig.app.getResources().getResourceEntryName(id) + " " + r + " in " + all,
                    shown(byId(id)) && !r.isEmpty() && all.contains(r));
        }
        android.view.ViewGroup top = (android.view.ViewGroup) byId(R.id.capture_top);
        Rect bar = place(top);
        for (int i = 0; i < top.getChildCount(); i++) {
            android.view.View v = top.getChildAt(i);
            if (!shown(v)) continue;
            Rect whole = new Rect(0, 0, v.getWidth(), v.getHeight());
            top.offsetDescendantRectToMyCoords(v, whole);
            assertTrue(how + ": whole in the top bar: " + v + " " + whole + " in " + bar, whole.left >= 0 && whole.right <= top.getWidth());
        }
        assertFalse(how + ": no bar of tabs under Capture", shown(byId(R.id.nav_container)));
    }

    @Test public void a_theFilmFollowsTheHand() {
        PhoneHold.holdForTest(0);
        room();
        until("held upright the film is tall", 8000, () -> !wide());
        until("the turn button", 8000, () -> shown(byId(R.id.capture_turn)));
        inSight("upright");
        assertTrue("the door to the settings", shown(byId(R.id.capture_settings)));
        rig.shot("held_1_upright");
        PhoneHold.holdForTest(90);                                   // the screen's own turning is locked
        until("on its side the film is wide", 8000, this::wide);
        until("and the picture comes back", 20_000, CameraRoomCase::live);
        tap(byId(R.id.capture_turn));
        until("the button turns it", 5000, () -> !wide());
        sleep(4000);
        assertFalse("and it stays so while the phone is not turned", wide());
        PhoneHold.holdForTest(0);
        sleep(3000);
        PhoneHold.holdForTest(90);
        until("turned again it follows again", 8000, this::wide);
        PhoneHold.holdForTest(0);
        until("and back", 8000, () -> !wide());
        prefs.setVideoOrientation(SharedPreferencesManager.ORIENTATION_PORTRAIT);
        PhoneHold.holdForTest(90);
        sleep(4000);
        assertFalse("one way chosen for good stays", wide());
    }

    @Test public void b_onItsSideThePictureHasTheHeight() {
        PhoneHold.holdForTest(90);
        room();
        turn("lock 1");
        sleep(4000);
        until("wide", 8000, this::wide);
        until("the picture", 20_000, CameraRoomCase::live);
        inSight("sideways");
        assertTrue("the door to the settings", shown(byId(R.id.capture_settings)));
        Rect p = place(byId(R.id.capture_picture));
        int tall = screen().getHeight();
        assertTrue("the picture takes the height: " + p + " of " + tall, p.height() > tall * 0.85f);
        rig.shot("held_2_sideways");
        tap(byId(R.id.capture_prompter_toggle));
        sleep(3000);
        rig.shot("held_3_sideways_words_asked");
        shell("input keyevent 4");
        sleep(2500);
        inSight("sideways with the teleprompter", shown(byId(R.id.capture_prompter_controls)));
        rig.shot("held_4_sideways_words");
        if (shown(byId(R.id.capture_prompter_controls))) tap(byId(R.id.capture_prompter_toggle));
        sleep(1500);
        inSight("sideways without it again");
        tap(byId(R.id.capture_record));
        until("a take", 20_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        assertFalse("no turning in a take", shown(byId(R.id.capture_turn)));
        PhoneHold.holdForTest(0);
        sleep(4000);
        assertTrue("a film that runs is not turned", wide());
        rig.shot("held_5_sideways_filming");
        tap(byId(R.id.capture_record));
        until("the take is over", 30_000, () -> !prefs.isRecordingInProgress());
        until("then it follows", 30_000, () -> !wide());
        turn("lock 0");
        sleep(4000);
        inSight("upright again");
        rig.shot("held_6_upright_again");
        assertEquals("the top bar is back on top", 0, ((android.view.ViewGroup) byId(R.id.capture_top).getParent()).indexOfChild(byId(R.id.capture_top)));
    }
}
