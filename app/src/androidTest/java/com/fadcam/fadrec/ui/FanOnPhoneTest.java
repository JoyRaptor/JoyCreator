package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.HoverRig.C;
import com.fadcam.fadrec.ui.fan.FanLook;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Two real takes with the fan on a real phone, the second right after the first. Unlike the contract tests it wipes nothing and grants
 * nothing: the person must have allowed both beforehand, or it stops before touching Record. On a phone it is asked for by name only,
 * {@code -e phoneTakes true}; on the cloud emulator it allows itself and is a rehearsal. The script that runs it finds the two films, looks at them and takes them away.
 */
@RunWith(AndroidJUnit4.class)
public class FanOnPhoneTest {
    private static final String TAG = "FanOnPhone";
    private HoverRig rig;
    private SharedPreferencesManager state;
    private Boolean fanWas;
    private final Handler paint = new Handler(Looper.getMainLooper());
    private boolean painting;

    @Before public void ready() {
        boolean emulator = Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");
        assumeTrue("SKIPPED: emulators, or a phone asked with phoneTakes", emulator || "true".equals(InstrumentationRegistry.getArguments().getString("phoneTakes")));
        HoverRig r = new HoverRig();
        if (emulator) {
            shell("appops set " + r.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
            shell("appops set " + r.app.getPackageName() + " PROJECT_MEDIA allow");
            shell("pm grant " + r.app.getPackageName() + " android.permission.RECORD_AUDIO");
            sleep(2000);
        }
        assertTrue("SETUP: display over other apps is not allowed", OverlayLauncher.canDraw(r.app));
        assertTrue("SETUP: recording the screen is not allowed beforehand",
                shell("appops get " + r.app.getPackageName() + " PROJECT_MEDIA").contains("allow"));
        state = SharedPreferencesManager.getInstance(r.app);
        rig = r;
        SharedPreferences p = FanLook.prefs(rig.app);
        fanWas = p.contains(FanLook.FAN) ? p.getBoolean(FanLook.FAN, true) : null;
        p.edit().putBoolean(FanLook.FAN, true).commit();
        rig.fan = true;
        shell("input keyevent 3");
        rig.layFloor();
        painting = true;
        paint.post(colours);
        rig.start();
    }

    @After public void back() {
        painting = false;
        if (rig == null) return;
        rig.app.stopService(new Intent(rig.app, ScreenRecordingService.class));
        OverlayLauncher.stop(rig.app);
        rig.liftFloor();
        SharedPreferences.Editor e = FanLook.prefs(rig.app).edit();
        if (fanWas == null) e.remove(FanLook.FAN); else e.putBoolean(FanLook.FAN, fanWas);
        e.commit();
        sleep(1500);
    }

    /** A still screen sends no pictures: the pretend app below changes colour five times a second. */
    private final Runnable colours = new Runnable() {
        int n;

        @Override public void run() {
            if (!painting) return;
            rig.floorColour(android.graphics.Color.HSVToColor(new float[]{n++ * 24 % 360, 0.5f, 0.6f}));
            paint.postDelayed(this, 200);
        }
    };

    @Test @Covers({"R3", "R6"}) public void twoTakes() {
        take(1, true);
        take(2, false);
    }

    private void take(int n, boolean withPause) {
        long asked = System.currentTimeMillis();
        try {
            rig.openMenu();
        } catch (AssertionError e) {
            rig.shot("phone_lost");
            throw new AssertionError(e.getMessage() + "; tab at " + rig.place(C.TAB).toShortString() + ", touches that fell through: " + rig.fellThrough
                    + ", locked: " + rig.app.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked(), e);
        }
        rig.press(C.RECORD);
        until("take " + n + " starts, or Android asks", 25_000, () -> recording() || questionUp());
        if (questionUp()) {
            shell("input keyevent 4");                  // closes the question; it is never answered here
            throw new AssertionError("take " + n + ": Android asked to record the screen");
        }
        Log.i(TAG, "take " + n + " started after " + (System.currentTimeMillis() - asked) + " ms, no question");
        sleep(6000);
        assertFalse("take " + n + ": Android asked late", questionUp());
        if (withPause) {
            rig.shot("phone_take_" + n);
            rig.press(C.PAUSE);
            sleep(1500);
            until("take " + n + " is paused", 6000, () -> "PAUSED".equals(state.getScreenRecordingState()));
            sleep(3000);
            rig.press(C.PAUSE);
            sleep(500);
            rig.closeMenu();
            until("take " + n + " goes on", 6000, this::recording);
            sleep(5000);
        }
        rig.press(C.STOP);
        until("take " + n + " ends", 20_000, () -> "NONE".equals(state.getScreenRecordingState()));
        sleep(4000);
        Log.i(TAG, "take " + n + " stopped");
        Log.i(TAG, "FILMED " + asked + " " + System.currentTimeMillis());     // the script takes away only what was made in here
    }

    private boolean recording() { return "IN_PROGRESS".equals(state.getScreenRecordingState()); }

    /** Allowed beforehand, Android's screen for it passes by without ever drawing; the question itself has a window. */
    private static boolean questionUp() {
        for (String line : shell("dumpsys window windows").split("\n")) {
            if (line.contains("Window{") && line.contains("MediaProjectionPermission")) return true;
        }
        return false;
    }
}
