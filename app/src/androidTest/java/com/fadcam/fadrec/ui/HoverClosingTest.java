package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.C;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** The hover widget while a take's film is still being closed, and when it is opened in the middle of a take (CAP-startrefused). */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class HoverClosingTest extends HoverCase {
    private ClosingSlowly take;

    @Override void before() { SharedPreferencesManager.getInstance(rig.app).setMenuAutoPauseEnabled(false); }

    @After public void settingsBack() {
        if (rig == null) return;
        SharedPreferencesManager.getInstance(rig.app).setMenuAutoPauseEnabled(true);
        if (take != null) take.back();
    }

    @Test @Covers("R10") public void openedBeforeOld() throws Exception { openedBefore(true); }

    @Test @Covers("R10") public void openedBeforeOurs() throws Exception { openedBefore(false); }

    @Test @Covers({"R10", "R11"}) public void openedDuringOld() throws Exception { openedDuring(true); }

    @Test @Covers({"R10", "R11"}) public void openedDuringOurs() throws Exception { openedDuring(false); }

    @Test @Covers("R10") public void smallBarOld() throws Exception { smallBar(true); }

    @Test @Covers("R10") public void smallBarOurs() throws Exception { smallBar(false); }

    @Test @Covers("R10") public void widgetClosedOld() throws Exception { widgetClosed(true); }

    @Test @Covers("R10") public void widgetClosedOurs() throws Exception { widgetClosed(false); }

    @Test @Covers("R10") public void widgetClosedAppAskedOld() throws Exception { widgetClosedAppAsked(true); }

    @Test @Covers("R10") public void widgetClosedAppAskedOurs() throws Exception { widgetClosedAppAsked(false); }

    private void openedBefore(boolean old) throws Exception {
        take = new ClosingSlowly(rig.app, old);
        fromTheMenu();
        stopped();
        pressed(old, "before");
        take.letGo();
        take.filmsAfterwards();
        take.nothingWrong();
    }

    private void openedDuring(boolean old) throws Exception {
        rig.stop();
        take = new ClosingSlowly(rig.app, old);
        take.ask();
        take.filming();
        rig.start();
        rig.openMenu();
        sleep(1500);
        rig.shot("closing_opened_in_a_take_" + name(old));
        if (!rig.shown(C.STOP)) take.wrong("a widget opened in the middle of a take does not show that it films");
        rig.closeMenu();
        stopped();
        pressed(old, "during");
        take.letGo();
        take.filmsAfterwards();
        take.nothingWrong();
    }

    private void smallBar(boolean old) throws Exception {
        take = new ClosingSlowly(rig.app, old);
        rig.press(C.COMPACT);
        until("the bar", 4000, () -> rig.shown(C.BAR));
        String record = rig.words(C.BAR_RECORD);
        tap(rig.find(C.BAR_RECORD));
        take.filming();
        stopped();
        rig.openMenu();
        rig.shot("closing_bar_" + name(old));
        if (!record.equals(rig.words(C.BAR_RECORD))) take.wrong("the small bar shows Stop while the film is closed");
        int n = take.starts();
        tap(rig.find(C.BAR_RECORD));
        take.arrived(n);
        take.letGo();
        take.filmsAfterwards();
        take.nothingWrong();
    }

    /** The person closes the widget after the press: that take is not wanted any more. */
    private void widgetClosed(boolean old) throws Exception {
        take = new ClosingSlowly(rig.app, old);
        fromTheMenu();
        stopped();
        pressed(old, "closed");
        rig.stop();
        take.letGo();
        take.nobodyFilms(12, "the widget was closed after the Start");
        take.nothingWrong();
    }

    /** Record pressed in the app, and the widget closed after it: that is no Stop. */
    private void widgetClosedAppAsked(boolean old) throws Exception {
        take = new ClosingSlowly(rig.app, old);
        take.ask();
        take.filming();
        stopped();
        int n = take.starts();
        take.ask();
        take.arrived(n);
        rig.stop();
        take.letGo();
        take.filmsAfterwards();
        take.nothingWrong();
    }

    private void fromTheMenu() {
        rig.openMenu();
        tap(rig.find(C.RECORD));
        take.filming();
    }

    private void stopped() throws Exception {
        take.slow(false);
        take.noticeStop();
        take.closing();
        take.noticeIsQuiet("while the film is closed");
    }

    /** Record in the menu while the film is closed; false when there is no Record to press. */
    private boolean pressed(boolean old, String when) {
        rig.openMenu();
        rig.shot("closing_menu_" + when + "_" + name(old));
        if (rig.shown(C.STOP)) take.wrong("the widget shows Stop and a running take while the film is closed");
        if (!rig.shown(C.RECORD)) {
            take.wrong("the widget has no Record to press while the film is closed");
            return false;
        }
        int n = take.starts();
        tap(rig.find(C.RECORD));
        return take.arrived(n);
    }

    private static String name(boolean old) { return old ? "old" : "ours"; }
}
