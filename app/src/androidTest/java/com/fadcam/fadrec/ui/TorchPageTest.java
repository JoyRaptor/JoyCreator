package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.PageTouch.chip;
import static com.fadcam.fadrec.ui.PageTouch.open;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.NotificationManager;
import android.content.Intent;
import android.preference.PreferenceManager;
import android.service.notification.StatusBarNotification;
import android.view.KeyEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.TorchToggleActivity;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.livepage.LockPageFragment;
import com.fadcam.ui.miniapps.TorchToolFragment;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.util.concurrent.atomic.AtomicInteger;

import cc.joycreator.torch.Lamp;
import cc.joycreator.torch.TorchBeat;

/** The torch on a phone, with a pretend lamp: an emulator has none. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class TorchPageTest extends CameraRoomCase {

    private volatile boolean burns, refuses;
    private final AtomicInteger flashes = new AtomicInteger(), outs = new AtomicInteger();

    @Before public void lamp() {
        Lamp.pretend = on -> {
            if (on && refuses) return false;
            if (on && !burns) flashes.incrementAndGet();
            if (!on) outs.incrementAndGet();
            burns = on;
            return true;
        };
        Lamp.of(rig.app).beat(TorchBeat.STEADY);
    }

    @After public void dark() {
        Lamp l = Lamp.of(rig.app);
        l.out();
        l.offAfter(0);
        l.beat(TorchBeat.STEADY);
        sleep(500);
        Lamp.pretend = null;
    }

    private void page() {
        room();
        main(() -> {
            OverlayNavUtil.show(activity(), TorchToolFragment.newInstance(), "torch_tool");
            return null;
        });
        until("the page", 8000, () -> shown(byId(R.id.torch_page)));
        sleep(1200);
    }

    private void light() {
        tap(byId(R.id.torch_page_look));
        until("it burns", 4000, () -> burns);
        sleep(500);
    }

    private boolean noted() {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications())
            if (rig.app.getString(R.string.torch_notification_title).contentEquals(
                    String.valueOf(n.getNotification().extras.getCharSequence("android.title")))) return true;
        return false;
    }

    private boolean saved() { return PreferenceManager.getDefaultSharedPreferences(rig.app).getBoolean(Constants.PREF_TORCH_STATE, false); }

    @Test public void t1_theButtonLightsItAndPutsItOut() {
        page();
        rig.shot("torch_off");
        light();
        rig.shot("torch_on");
        assertTrue("the rest of the app is told", saved());
        until("a notification", 4000, this::noted);
        tap(byId(R.id.torch_page_look));
        until("it is out", 4000, () -> !burns);
        until("no notification", 4000, () -> !noted());
        assertFalse(saved());
    }

    @Test public void t2_itFlashes() {
        page();
        light();
        chip(rig.app.getString(R.string.torch_pattern_strobe));
        int before = flashes.get();
        sleep(2000);
        assertTrue("it blinked " + (flashes.get() - before) + " times", flashes.get() - before >= 5);
        rig.shot("torch_strobe");
        chip(rig.app.getString(R.string.torch_pattern_steady));
        sleep(600);
        before = flashes.get();
        sleep(1000);
        assertEquals("steady", before, flashes.get());
        assertTrue(burns);
    }

    @Test public void t3_itGoesOutByItself() {
        page();
        open(R.id.torch_page_time);
        chip(rig.app.getString(R.string.torch_timer_30s));
        assertFalse("a time alone lights nothing", burns);
        light();
        sleep(2000);
        rig.shot("torch_time");
        long left = Lamp.of(rig.app).left();
        assertTrue("" + left, left > 20000 && left < 29000);
        Lamp.of(rig.app).offAfter(1500);
        until("it is out", 5000, () -> !burns);
        sleep(800);     // the page lays its choices out anew when the lamp goes out
        chip(rig.app.getString(R.string.torch_timer_custom_duration));
        chip(rig.app.getString(R.string.torch_custom_unit_minutes));
        sleep(1500);
        rig.shot("torch_own_time");
        rig.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
    }

    @Test public void t4_theScreenIsALight() {
        page();
        tap(byId(R.id.torch_page_screen));
        until("white", 4000, () -> shown(byId(R.id.torch_screen_light)));
        sleep(800);
        rig.shot("torch_screen");
        rig.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        until("back on the page", 4000, () -> !shown(byId(R.id.torch_screen_light)));
        assertTrue(shown(byId(R.id.torch_page)));
    }

    @Test public void t5_leavingThePageLeavesItOn() {
        page();
        light();
        tap(byId(R.id.livepage_back));
        until("the page is gone", 4000, () -> !shown(byId(R.id.torch_page)));
        sleep(500);
        assertTrue("the arrow leaves it", burns);
        page();
        assertTrue("and the page knows it", main(() -> ((View) byId(R.id.torch_page_look)).isSelected()));
        rig.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        until("the page is gone again", 4000, () -> !shown(byId(R.id.torch_page)));
        sleep(500);
        assertTrue("Back leaves it too, as it always did: the room closes the page itself", burns);
    }

    @Test public void t6_aLampThatRefuses() {
        page();
        refuses = true;
        tap(byId(R.id.torch_page_look));
        sleep(700);
        rig.shot("torch_refused");
        assertFalse(main(() -> ((View) byId(R.id.torch_page_look)).isSelected()));
        assertFalse(saved());
    }

    @Test public void t7_theHomeScreensButton() {
        room();
        Intent i = new Intent(rig.app, TorchToggleActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        rig.app.startActivity(i);
        until("it burns", 6000, () -> burns);
        until("a notification", 4000, this::noted);
        sleep(1500);
        rig.app.startActivity(i);
        until("it is out", 6000, () -> !burns);
    }

    /** Android ended the app in a take: "a recording is on" stays saved, and the recorder that has nothing to do is no recorder to ask. */
    @Test public void t9_anEndedAppDoesNotLockIt() {
        page();
        rig.app.startService(new Intent(rig.app, RecordingService.class));
        prefs.setRecordingInProgress(true);
        sleep(1000);
        tap(byId(R.id.torch_page_look));
        until("it burns", 5000, () -> burns);
        prefs.setRecordingInProgress(false);
    }

    /** With the screen off the phone sleeps: nothing would blink, and nothing would put the lamp out. */
    @Test public void ta_itBlinksWithTheScreenOff() {
        page();
        light();
        assertFalse("a steady lamp needs nobody awake", awake_());
        chip(rig.app.getString(R.string.torch_pattern_strobe));
        until("the phone is kept awake", 3000, TorchPageTest::awake_);
        chip(rig.app.getString(R.string.torch_pattern_steady));
        until("and let go", 3000, () -> !awake_());
        Lamp.of(rig.app).offAfter(60_000);
        until("a time to go out needs it too", 3000, TorchPageTest::awake_);
        tap(byId(R.id.torch_page_look));
        until("out: let go", 3000, () -> !awake_());
    }

    private static boolean awake_() { return HoverRig.shell("dumpsys power").contains("'JoyCreator:torch'"); }

    /** Android's own switch lit it: the page shows it, and its button puts it out. */
    @Test public void tb_litBySomebodyElse() {
        page();
        View look = byId(R.id.torch_page_look);
        Lamp.of(rig.app).heard("0", true);
        until("the page shows it", 3000, () -> main(look::isSelected));
        int before = outs.get();
        tap(look);
        until("the button puts it out", 3000, () -> outs.get() > before);
        assertEquals("and does not light it", 0, flashes.get());
        Lamp.of(rig.app).heard("0", false);
        until("the page shows that", 3000, () -> !main(look::isSelected));
    }

    @Test public void tc_theNotificationCountsDown() {
        page();
        light();
        until("a notification", 4000, this::noted);
        assertFalse(countsDown());
        Lamp.of(rig.app).offAfter(60_000);
        until("it counts down", 4000, this::countsDown);
        Lamp.of(rig.app).offAfter(0);
        until("and stops", 4000, () -> noted() && !countsDown());
    }

    private boolean countsDown() {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications())
            if (n.getNotification().extras.getBoolean("android.chronometerCountDown")) return true;
        return false;
    }

    /** One of our best pages, to look at beside it. */
    @Test public void t8_theLockPageBesideIt() {
        room();
        main(() -> {
            OverlayNavUtil.show(activity(), new LockPageFragment(), "test");
            return null;
        });
        sleep(2500);
        rig.shot("torch_beside_lock");
    }
}
