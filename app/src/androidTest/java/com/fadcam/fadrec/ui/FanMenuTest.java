package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.event;
import static com.fadcam.fadrec.ui.HoverRig.firstOf;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.tapAt;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.fadrec.ui.HoverRig.C;
import com.fadcam.fadrec.ui.fan.FanLook;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** The fan answers the same contract as the classic menu, and what only the fan does. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class FanMenuTest extends HoverMenuTest {

    @Override boolean fan() { return true; }

    /** The fan has no sections to unfold: the ring holds what is used most, and two cards hold the rest. */
    @Override @Test @Covers({"M4", "M6"}) public void sectionsAndLabels() {
        rig.openMenu();
        for (C c : new C[]{C.RECORD, C.WEBCAM_ROW, C.VIS_ROW, C.ANNOTATE}) assertTrue("LOST: " + c + " is on the ring", rig.shown(c) && labelled(rig.find(c)));
        rig.shot("fan_01_open");
        for (C c : new C[]{C.PROJECT_ROW, C.PROJECT_LIST, C.HIDE_CANVAS, C.LAYERS, C.PAGES, C.COMPACT}) {
            rig.open(c);
            assertTrue("LOST: " + c + " has a hover label or a word on it", labelled(rig.find(c)));
        }
        sleep(1200);
        rig.shot("fan_02_drawings_card");
        rig.closeMenu();
        rig.drawingOn();
        sleep(500);
        rig.shot("fan_03_drawing_closed");
        rig.openMenu();
        rig.shot("fan_04_drawing_ring");
        for (C c : new C[]{C.UNDO, C.REDO, C.SELECT, C.PEN, C.ERASER, C.TEXT, C.SHAPE, C.RED, C.BLUE, C.GREEN, C.YELLOW, C.WHITE, C.BLACK, C.PALETTE,
                C.RECORD, C.SNAP, C.CLEAR, C.BOARD_NONE, C.BOARD_BLACK, C.BOARD_WHITE, C.LAYERS, C.PAGES, C.HIDE_CANVAS}) {
            rig.open(c);
            assertTrue("LOST: " + c + " has a hover label or a word on it", labelled(rig.find(c)));
        }
        sleep(1200);
        rig.shot("fan_05_more_card");
        for (C c : new C[]{C.THIN, C.MEDIUM, C.THICK, C.EXTRA}) {
            rig.open(c);
            assertTrue("LOST: " + c + " has a hover label", labelled(rig.find(c)));
        }
        sleep(1200);
        rig.shot("fan_06_thickness_card");
        rig.closeMenu();
    }

    /** Down on the tab, out to the button in one go, and let go there. */
    private void slideTo(C c) {
        rig.openMenu();
        Rect b = rig.place(c);
        rig.closeMenu();
        Rect t = rig.place(C.TAB);
        long at = SystemClock.uptimeMillis();
        float x = t.exactCenterX(), y = t.exactCenterY();
        event(at, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= 4; i++) event(at, MotionEvent.ACTION_MOVE, x - i * 6 * rig.dp, y);
        for (int i = 1; i <= 10; i++) {
            float k = i / 10f;
            event(at, MotionEvent.ACTION_MOVE, x - 24 * rig.dp + (b.exactCenterX() - x + 24 * rig.dp) * k, y + (b.exactCenterY() - y) * k);
            sleep(20);
        }
        sleep(500);
        assertTrue("it says what is under the finger", shown(byId(R.id.fan_say)));
        rig.shot("fan_07_sliding_onto_" + c.name().toLowerCase(java.util.Locale.US));
        event(at, MotionEvent.ACTION_UP, b.exactCenterX(), b.exactCenterY());
        sleep(500);
    }

    @Test @Covers({"F1", "F2"}) public void oneTouchDrawsAndOneStops() {
        slideTo(C.ANNOTATE);
        until("one touch starts drawing", 4000, () -> firstOf(AnnotationView.class).isEnabled());
        until("and the fan is gone", 3000, () -> !rig.menuOpen());
        rig.stroke(0.2f, 0.25f, 0.6f, 0.25f);
        assertEquals("it draws at once", 1, rig.things().size());
        rig.shot("fan_08_drew");
        slideTo(C.ANNOTATE);        // the same place says Stop drawing now
        until("one touch gives the app back", 4000, () -> !firstOf(AnnotationView.class).isEnabled() && !rig.menuOpen());
        rig.shot("fan_09_after_drawing");
        int was = rig.fellThrough;
        tapAt(rig.w * 0.4f, rig.h * 0.4f);
        assertEquals("the app below gets its touches", was + 1, rig.fellThrough);
    }

    @Test @Covers("F3") public void aTouchOnTheAppClosesItAndReachesTheApp() {
        rig.openMenu();
        int was = rig.fellThrough;
        tapAt(rig.w * 0.2f, rig.h * 0.9f);
        until("a touch beside it closes it", 3000, () -> !rig.menuOpen());
        assertEquals("the same touch works in the app", was + 1, rig.fellThrough);
        assertFalse("nothing is said about drawing being off", textShown(rig.app.getString(R.string.annotation_disabled_toast)));
    }

    @Test @Covers("F4") public void slidingCanBeOff() {
        FanLook.prefs(rig.app).edit().putBoolean(FanLook.SLIDE, false).commit();
        Rect t = rig.place(C.TAB);
        drag(t.exactCenterX(), t.exactCenterY(), rig.w * 0.5f, rig.h * 0.4f);
        assertFalse("it only moved", rig.menuOpen());
        assertEquals(rig.w * 0.5f, rig.place(C.TAB).exactCenterX(), 30 * rig.dp);
        rig.openMenu();
        rig.closeMenu();
    }

    /** Pausing with the button while the fan already holds the take: it stays paused when the fan goes. */
    @Test @Covers("R5") public void pauseStays() {
        say("IN_PROGRESS");
        int p = heard(PAUSED), r = heard(RESUMED);
        rig.openMenu();
        until("the take waits", 5000, () -> heard(PAUSED) == p + 1);
        say("PAUSED");
        rig.press(C.PAUSE);
        until("the fan goes", 3000, () -> !rig.menuOpen());
        sleep(1200);
        assertEquals("LOST: a pause you asked for is not undone", r, heard(RESUMED));
        rig.press(C.PAUSE);
        until("and the same button goes on", 5000, () -> heard(RESUMED) == r + 1);
        say("NONE");
    }

    @Test @Covers({"F5", "F8"}) public void statesInPictures() {
        String[] state = {"NONE", "IN_PROGRESS", "PAUSED"};
        for (int bot = 0; bot < 2; bot++) {
            FanLook.prefs(rig.app).edit().putBoolean(FanLook.JOYBOT_TAB, bot == 1).commit();
            sleep(600);
            for (String s : state) {
                say(s);
                Rect t = rig.place(C.TAB);
                assertEquals("LOST: red only while recording (" + s + ")", s.equals("IN_PROGRESS"), s.equals("IN_PROGRESS") ? glows(t, false) : warm(t, false) > 10);
                assertEquals("LOST: yellow only while paused (" + s + ")", s.equals("PAUSED"), s.equals("PAUSED") ? glows(t, true) : warm(t, true) > 10);
                rig.shot("fan_1" + bot + "_" + s + "_a");
                sleep(450);
                rig.shot("fan_1" + bot + "_" + s + "_b");
            }
            say("NONE");
        }
        com.fadcam.SharedPreferencesManager.getInstance(rig.app).setMenuAutoPauseEnabled(false);
        say("IN_PROGRESS");
        rig.openMenu();
        rig.shot("fan_12_ring_recording");
        say("PAUSED");
        sleep(400);
        rig.shot("fan_13_ring_paused");
        assertTrue("LOST: the tab says paused while the fan does", glows(rig.place(C.TAB), true) && warm(rig.place(C.TAB), false) <= 10);
        rig.closeMenu();
        rig.drawingOn();
        rig.openMenu();
        assertTrue("a take can be stopped while drawing", rig.shown(C.STOP) && rig.shown(C.PAUSE) && rig.shown(C.TIMER));
        rig.shot("fan_14_ring_drawing_in_a_take");
        rig.closeMenu();
        say("NONE");
    }

    /** Every button can be reached wherever the tab is. */
    @Test @Covers({"T5", "F6"}) public void fitsInTheCorners() {
        rig.drawingOn();
        float[][] to = {{0.98f, 0.06f}, {0.98f, 0.95f}, {0.02f, 0.06f}, {0.02f, 0.95f}, {0.12f, 0.97f}, {0.88f, 0.05f}};
        for (int i = 0; i < to.length; i++) {
            rig.dragTab(to[i][0] * rig.w, to[i][1] * rig.h);
            rig.openMenu();
            for (C c : new C[]{C.UNDO, C.REDO, C.ERASER, C.SHAPE, C.BLACK, C.PALETTE, C.ANNOTATE, C.RECORD}) {
                Rect r = rig.place(c);
                assertTrue("LOST: " + c + " is on the screen from corner " + i + ": " + r, r.left >= 0 && r.right <= rig.w && r.top >= 0 && r.bottom <= rig.h);
            }
            rig.shot("fan_15_corner_" + i);
            rig.closeMenu();
        }
    }

    @Test @Covers("F7") public void theOldOneIsOneSwitchAway() {
        FanLook.prefs(rig.app).edit().putBoolean(FanLook.FAN, false).commit();
        rig.fan = false;
        sleep(800);
        rig.openMenu();
        assertTrue("LOST: the classic menu", rig.shown(C.MENU) && rig.shown(C.HIDE_CANVAS));
        rig.shot("fan_16_classic_again");
        rig.closeMenu();
        FanLook.prefs(rig.app).edit().putBoolean(FanLook.FAN, true).commit();
        rig.fan = true;
        sleep(800);
        rig.openMenu();
        View menu = rig.find(C.MENU);
        assertTrue(place(menu).width() > 0);
        tap(rig.find(C.ANNOTATE));
        until("drawing", 3000, () -> firstOf(AnnotationView.class).isEnabled());
    }
}
