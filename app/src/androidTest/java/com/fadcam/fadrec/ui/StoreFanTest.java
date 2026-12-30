package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.HoverRig.C;
import com.fadcam.fadrec.ui.fan.FanLook;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * SH2-g, not a check of anything: the floating recorder's fan over our own painting, for the store picture. A take is running and
 * yellow marks are drawn on top. Cloud emulator only, asked for by name. Pictures: files/avatar-emu/hover/store_fan_*.
 */
@RunWith(AndroidJUnit4.class)
public class StoreFanTest {
    private HoverRig rig;

    @Before public void ready() throws Exception {
        org.junit.Assume.assumeTrue("SKIPPED: emulators only", android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish"));
        rig = new HoverRig();
        String p = rig.app.getPackageName();
        shell("appops set " + p + " SYSTEM_ALERT_WINDOW allow");
        shell("appops set " + p + " PROJECT_MEDIA allow");
        shell("pm grant " + p + " android.permission.RECORD_AUDIO");
        shell("settings put global sysui_demo_allowed 1");
        shell("cmd overlay enable com.android.internal.systemui.navbar.gestural");
        sleep(4000);
        FanLook.prefs(rig.app).edit().putBoolean(FanLook.FAN, true).commit(); com.fadcam.SharedPreferencesManager.getInstance(rig.app).setMenuAutoPauseEnabled(false);  // his switch: the take runs on while the fan is open
        rig.fan = true;
        shell("input keyevent 3");
        rig.layFloor();
        Bitmap b;
        try (java.io.InputStream i = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("store/fox.jpg")) {
            b = BitmapFactory.decodeStream(i);
        }
        rig.floorPicture(new BitmapDrawable(rig.app.getResources(), b));
        rig.start();
    }

    @After public void back() {
        if (rig == null) return;
        rig.app.stopService(new android.content.Intent(rig.app, ScreenRecordingService.class));
        OverlayLauncher.stop(rig.app);
        rig.liftFloor();
    }

    private void take(String name) {
        for (String c : new String[]{"enter", "clock -e hhmm 1200", "battery -e level 100 -e plugged false",
                "network -e wifi show -e level 4 -e mobile hide", "notifications -e visible false"})
            shell("am broadcast -a com.android.systemui.demo -e command " + c);
        sleep(1200);
        rig.shot("store_fan_" + name);
    }

    @Test public void pictures() {
        take("0_tab");
        rig.openMenu();
        take("1_open");
        rig.press(C.RECORD);
        sleep(9000);
        rig.drawingOn();
        rig.press(C.YELLOW);
        try { rig.press(C.THICK); } catch (AssertionError ignored) { }      // thicker if it is there to press
        rig.closeMenu();
        float w = rig.w / 1080f, h = rig.h / 2280f;
        // a crown, an arrow to it, WOW
        line(w, h, new double[][]{{372, 925}, {350, 800}, {422, 868}, {470, 768}, {526, 862}, {600, 790}, {592, 918}, {480, 940}, {372, 925}});
        line(w, h, new double[][]{{165, 560}, {150, 640}, {165, 730}, {210, 820}, {280, 890}});
        line(w, h, new double[][]{{196, 900}, {240, 899}, {288, 896}, {286, 850}, {280, 800}});
        line(w, h, new double[][]{{90, 330}, {118, 420}, {140, 480}, {165, 415}, {182, 370}, {204, 425}, {228, 478}, {250, 410}, {272, 325}});
        double[][] o = new double[26][];
        for (int i = 0; i < o.length; i++) o[i] = new double[]{365 + 62 * Math.cos(-1.6 + i * .262), 402 + 78 * Math.sin(-1.6 + i * .262)};
        line(w, h, o);
        line(w, h, new double[][]{{462, 325}, {490, 415}, {512, 475}, {537, 410}, {554, 365}, {576, 420}, {600, 473}, {622, 405}, {644, 318}});
        take("2_marks");
        rig.openMenu();
        going();
        take("3_drawing_fan");
        rig.press(C.ANNOTATE);                      // drawing put away: the marks stay, the small ring is back
        sleep(1500);
        rig.openMenu();
        going();
        take("4_recording_fan");
    }

    /** The take runs: a touch meant for something else had paused it (12-24). */
    private void going() {
        if (!"PAUSED".equals(com.fadcam.SharedPreferencesManager.getInstance(rig.app).getScreenRecordingState())) return;
        rig.press(C.PAUSE);
        sleep(2500);
        rig.openMenu();
    }

    /** One finger, drawn as a hand would: many small moves along the points. */
    private void line(float sx, float sy, double[][] p) {
        long t = SystemClock.uptimeMillis();
        for (int i = 0; i + 1 < p.length; i++) {
            for (int k = 0; k < 6; k++) {
                double f = k / 6d, x = p[i][0] + (p[i + 1][0] - p[i][0]) * f, y = p[i][1] + (p[i + 1][1] - p[i][1]) * f;
                touch(t, i == 0 && k == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_MOVE, (float) x * sx, (float) y * sy);
                sleep(8);
            }
        }
        touch(t, MotionEvent.ACTION_UP, (float) p[p.length - 1][0] * sx, (float) p[p.length - 1][1] * sy);
        sleep(700);
    }

    private static void touch(long t, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        InstrumentationRegistry.getInstrumentation().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }
}
