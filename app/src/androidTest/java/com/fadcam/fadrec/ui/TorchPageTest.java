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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.service.notification.StatusBarNotification;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.TorchToggleActivity;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.livepage.TorchPageFragment;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import cc.joycreator.light.Torch;

/**
 * One torch behind every door: the page, the home-screen button and the notification always agree; it goes off when told
 * to with the page long gone; and it blinks as it should. The lamp is a stand-in: the emulator has none.
 */
@RunWith(AndroidJUnit4.class)
public class TorchPageTest extends HoverCase {

    private static final String TITLE = "Torch is On";
    /** {when, 1 lit / 0 dark}, as told to the lamp. */
    private final List<long[]> told = Collections.synchronizedList(new ArrayList<>());
    private Torch torch;

    @Override boolean fan() { return true; }

    @Override void before() {
        SharedPreferencesManager.getInstance(rig.app).sharedPreferences.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true)
                .putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        CameraRoomCase.picker(false);
        torch = main(() -> Torch.of(rig.app));
        main(() -> {
            torch.lamps(new Torch.Lamps() {
                @Override public boolean any() { return true; }
                @Override public void light(boolean on) { told.add(new long[]{SystemClock.elapsedRealtime(), on ? 1 : 0}); }
            });
            torch.off();
            torch.how(Torch.STEADY);
            return null;
        });
    }

    @After public void dark() {
        if (torch != null) main(() -> {
            torch.off();
            torch.how(Torch.STEADY);
            return null;
        });
        if (rig != null) CameraRoomCase.picker(true);
    }

    private boolean lit() {
        synchronized (told) { return !told.isEmpty() && told.get(told.size() - 1)[1] == 1; }
    }

    private StatusBarNotification note() {
        NotificationManager all = (NotificationManager) rig.app.getSystemService(Context.NOTIFICATION_SERVICE);
        for (StatusBarNotification n : all.getActiveNotifications())
            if (TITLE.contentEquals(String.valueOf(n.getNotification().extras.getCharSequence("android.title")))) return n;
        return null;
    }

    private boolean saved() {
        return PreferenceManager.getDefaultSharedPreferences(rig.app).getBoolean(Constants.PREF_TORCH_STATE, false);
    }

    private String said() { return main(() -> ((TextView) byId(R.id.torch_page_said)).getText().toString()); }

    private void page() {
        rig.floorAside(true);
        rig.app.startActivity(new Intent(rig.app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        until("the app opens", 30_000, () -> byId(R.id.nav_container) != null && byId(R.id.nav_container).hasWindowFocus());
        sleep(4000);
        main(() -> {
            OverlayNavUtil.show(CameraRoomCase.activity(), new TorchPageFragment(), "torch_tool");
            return null;
        });
        until("the page", 8000, () -> shown(byId(R.id.torch_page_torch)));
        sleep(1500);
    }

    @Test public void oneTorchBehindEveryDoor() throws Exception {
        page();
        rig.shot("torch_1_off");
        assertFalse("dark at first", lit());
        tap(byId(R.id.torch_page_torch));
        until("a tap lights it", 5000, this::lit);
        until("with a notification", 8000, () -> note() != null);
        assertTrue("the camera screens hear of it", saved());
        assertTrue("the page says so: " + said(), said().startsWith("On"));
        rig.shot("torch_2_on");

        open(R.id.torch_page_after);
        chip("30 seconds");
        until("it counts down: " + said(), 5000, () -> said().contains("0:2"));
        rig.shot("torch_3_counting");
        chip("Stays on");
        until("and stops counting", 5000, () -> !said().contains(":"));

        rig.app.startActivity(new Intent(rig.app, TorchToggleActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("the home-screen button puts it out", 8000, () -> !lit() && !torch.isOn());
        until("its notification goes", 8000, () -> note() == null);
        assertFalse("the camera screens hear of that too", saved());
        rig.app.startActivity(new Intent(rig.app, TorchToggleActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("and lights it again", 8000, () -> lit() && note() != null);
        note().getNotification().contentIntent.send();
        until("a tap on the notification puts it out", 8000, () -> !lit() && note() == null);
    }

    /** FadCam's timer and notification went with its page while the light stayed on. */
    @Test public void itGoesOffWithThePageGone() {
        page();
        main(() -> {
            torch.toggle();
            torch.offAfter(9000);
            return null;
        });
        until("on", 5000, this::lit);
        tap(byId(R.id.livepage_back));
        until("the page is gone", 5000, () -> !shown(byId(R.id.torch_page)));
        sleep(1500);
        assertTrue("still lit", lit());
        assertNotNull("still in the notifications", note());
        until("off by itself", 15_000, () -> !lit() && !torch.isOn());
        until("and its notification gone", 8000, () -> note() == null);
        assertEquals("for that one time", 0L, (long) main(() -> torch.leftMs()));
    }

    @Test public void itBlinksAsItShould() {
        page();
        open(R.id.torch_page_how);
        tap(byId(R.id.torch_page_torch));
        until("on", 5000, this::lit);
        chip("Strobe");
        told.clear();
        sleep(3000);
        int flashes = told.size();
        assertTrue("about ten changes a second: " + flashes + " in 3 s", flashes >= 15 && flashes <= 34);
        rig.shot("torch_4_strobe");
        chip("SOS");
        told.clear();
        until("a whole call", 20_000, () -> told.size() >= 19);
        long[] want = Torch.steps(Torch.SOS);
        assertEquals("three letters of three, lit and dark", 18, want.length);
        List<long[]> got = new ArrayList<>(told);
        long dots = 0, dashes = 0;
        int from = 0;
        while (got.get(from)[1] != 1) from++;
        for (int i = from; i + 1 < got.size(); i++) {
            assertEquals("lit and dark take turns", 1 - got.get(i)[1], got.get(i + 1)[1]);
            long ms = got.get(i + 1)[0] - got.get(i)[0];
            if (got.get(i)[1] == 1) { if (ms > 450) dashes++; else dots++; }
        }
        assertTrue("short ones and long ones: " + dots + ", " + dashes, dots >= 5 && dashes == 3);
        rig.shot("torch_5_sos");
        tap(byId(R.id.torch_page_torch));
        until("off", 5000, () -> !torch.isOn());
        sleep(500);
        int then = told.size();
        sleep(2500);
        assertEquals("and stays dark", then, told.size());
        assertFalse(lit());
    }

    @Test public void quickPressesDoNoHarm() {
        page();
        for (int i = 0; i < 21; i++) {
            main(() -> {
                torch.toggle();
                return null;
            });
            sleep(i % 3 * 40);
        }
        sleep(12_000);             // a service that was stopped too early closes the app within ten seconds
        assertTrue("on after an odd number", lit() && torch.isOn());
        assertNotNull("with its notification", note());
        main(() -> {
            torch.off();
            return null;
        });
        until("off", 8000, () -> !lit() && note() == null);
    }

    @Test public void theScreenAsALight() {
        page();
        tap(byId(R.id.torch_page_screen));
        sleep(2500);
        android.graphics.Bitmap b = HoverRig.screen();
        assertEquals("white", 0xFFFFFFFF, b.getPixel(b.getWidth() / 2, b.getHeight() / 3));
        rig.shot("torch_6_screen");
        HoverRig.ui().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
        sleep(1500);
        assertTrue("Back returns to the page", shown(byId(R.id.torch_page_torch)));
    }
}
