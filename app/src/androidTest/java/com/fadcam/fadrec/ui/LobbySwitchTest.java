package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.HoverRig.whole;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Intent;
import android.os.Build;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The floating recorder goes on and off from the lobby's first screen, whatever room is showing: one touch each way. */
@RunWith(AndroidJUnit4.class)
public class LobbySwitchTest {
    private HoverRig rig;

    @Before public void ready() {
        assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        rig = new HoverRig();
        shell("appops set " + rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        SharedPreferencesManager.getInstance(rig.app).sharedPreferences.edit()
                .putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        com.fadcam.ui.lobby.comic.OldLobby.open();
        picker(false);      // no folder picker: the "choose where your work lives" page does not cover the lobby
        main(() -> { OverlayLauncher.stop(rig.app); return null; });
    }

    private static void picker(boolean on) {
        for (String p : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            shell("pm " + (on ? "enable" : "disable-user") + " --user 0 " + p);
        }
        sleep(1000);
    }

    @After public void back() {
        com.fadcam.ui.lobby.comic.OldLobby.back();
        picker(true);
        shell("wm size reset");
        shell("wm density reset");
        if (rig != null) main(() -> { OverlayLauncher.stop(rig.app); return null; });
    }

    @Test public void onAndOffFromTheFirstScreen() {
        lobby();
        rig.shot("lobby_switch_off");
        assertFalse("off", isOn());
        assertFalse("the worded pill belongs to the Capture room: this is the first screen as it opens",
                shown(byId(R.id.lobby_hero_overlay)));
        tap(byId(R.id.lobby_overlay_switch));
        until("one touch brings the recorder", 15_000, () -> AnnotationService.isRunning && rig.shown(HoverRig.C.TAB));
        sleep(1500);
        assertTrue("and the switch says so", isOn());
        rig.shot("lobby_switch_on");
        tap(byId(R.id.lobby_overlay_switch));
        until("one touch puts it away", 10_000, () -> !AnnotationService.isRunning);
        sleep(1500);
        assertFalse("and the switch says so", isOn());
    }

    /** Changed from Android's quick settings while the lobby is open: right again when the shade closes. */
    @Test public void changedFromOutside() {
        lobby();
        shell("cmd statusbar expand-notifications");
        sleep(2000);
        main(() -> { OverlayLauncher.start(rig.app); return null; });
        sleep(4000);
        shell("cmd statusbar collapse");
        until("the switch follows", 8000, this::isOn);
    }

    /** A small phone: the switch, search and Joybot are all whole, and none lies on another. */
    @Test public void smallPhone() {
        shell("wm size 720x1280");
        shell("wm density 360");      // 320 dp wide
        sleep(3000);
        lobby();
        rig.shot("lobby_switch_small_phone");
        int[] ids = {R.id.lobby_wordmark, R.id.lobby_overlay_switch, R.id.lobby_search, R.id.lobby_bot};
        int right = 0;
        for (int id : ids) {
            View v = byId(id);
            assertTrue(rig.app.getResources().getResourceEntryName(id) + " is cut off", whole(v));
            assertTrue("one lies on another", HoverRig.place(v).left >= right - 1);
            right = HoverRig.place(v).right;
        }
        assertEquals("as big as search", byId(R.id.lobby_search).getWidth(), byId(R.id.lobby_overlay_switch).getWidth());
    }

    private boolean isOn() {
        View v = byId(R.id.lobby_overlay_switch);
        return v != null && v.isSelected()
                && rig.app.getString(R.string.lobby_a11y_overlay_on).contentEquals(String.valueOf(v.getContentDescription()));
    }

    private void lobby() {
        rig.app.startActivity(new Intent(rig.app, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        until("the lobby opens with the switch in its top bar", 30_000, () -> shown(byId(R.id.lobby_overlay_switch)));
        sleep(3500);
        assertTrue("the lobby is what is on the screen", main(() -> byId(R.id.lobby_overlay_switch).hasWindowFocus()));
    }
}
