package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.WindowManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.capture.RecordButton;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Nobody has to guess what mode they are in: recording is red and swells, paused is yellow and blinks (owner, 12-23). */
@RunWith(AndroidJUnit4.class)
public class RecordStateTest {
    private static final int SIZE = 300;
    private HoverRig rig;
    private RecordButton button;

    @Before public void up() {
        assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        rig = new HoverRig();
        HoverRig.shell("appops set " + rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        HoverRig.until("overlay windows are allowed", 8000, () -> OverlayLauncher.canDraw(rig.app));
        main(() -> {
            button = new RecordButton(rig.app);
            wm().addView(button, new WindowManager.LayoutParams(SIZE, SIZE, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT));
            return null;
        });
        sleep(500);
    }

    @After public void down() {
        if (button != null) main(() -> { wm().removeViewImmediate(button); return null; });
    }

    private WindowManager wm() { return rig.app.getSystemService(WindowManager.class); }

    @Test public void recordingIsRedAndSwells() {
        set(true, false);
        int[] seen = watch("state_recording");
        assertTrue("red", seen[0] > 500);
        assertEquals("no yellow", 0, seen[1]);
        assertTrue("it swells through many shades: " + seen[2], seen[2] >= 5);
    }

    @Test public void pausedIsYellowAndBlinks() {
        set(true, true);
        int[] seen = watch("state_paused");
        assertTrue("no red, but for rounding at a dim edge: " + seen[0], seen[0] < 50);      // a red one has thousands
        assertTrue("yellow", seen[1] > 500);
        assertEquals("it blinks: lit or dim, nothing between", 2, seen[2]);
        set(true, false);
        assertTrue("red again when it goes on", watch(null)[0] > 500);
        set(true, true);
        set(false, false);
        set(true, false);
        assertEquals("a new take never starts yellow", 0, watch(null)[1]);
    }

    private void set(boolean recording, boolean paused) {
        main(() -> { button.setRecording(recording); button.setPaused(paused); return null; });
        sleep(300);
    }

    /** Three seconds of it: the most red pixels, the most yellow ones, and how many brightnesses his face had. */
    private int[] watch(String picture) {
        if (picture != null) rig.shot(picture);
        int red = 0, yellow = 0;
        java.util.Set<Long> shades = new java.util.HashSet<>();
        for (int i = 0; i < 30; i++) {
            Bitmap b = main(() -> {
                Bitmap x = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
                button.draw(new Canvas(x));
                return x;
            });
            int r = 0, y = 0;
            long light = 0;
            int[] p = new int[SIZE * SIZE];
            b.getPixels(p, 0, SIZE, 0, 0, SIZE, SIZE);
            for (int c : p) {
                int cr = Color.red(c), cg = Color.green(c);
                light += cr;
                if (cr < 40) continue;
                if (cg > cr * 0.4f) y++; else r++;      // red has a quarter as much green, yellow three quarters; a dim edge rounds
            }
            red = Math.max(red, r);
            yellow = Math.max(yellow, y);
            shades.add(light / 5000);
            sleep(100);
        }
        return new int[]{red, yellow, shades.size()};
    }
}
