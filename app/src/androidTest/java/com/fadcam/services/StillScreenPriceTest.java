package com.fadcam.services;

import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;

/**
 * CAP-stillscreen: how far whole pictures lie from each other when the screen stands, hardly moves (5 pictures a second, a page being
 * read) and moves; whether one comes when it is asked for while nothing moves; and what one every 2 s costs. See {@link StillScreenTake}.
 */
@RunWith(AndroidJUnit4.class)
public class StillScreenPriceTest extends StillScreenTake {
    private static final String[] NAME = {"still", "still, asked", "5 a second", "5 a second, asked", "moving", "moving, asked"};
    /** Long enough for two whole pictures if they are counted: 60 at one a second. */
    private static final int[] SECONDS = {75, 20, 30, 15, 20, 20};

    @Test public void oldWholePictures() throws Exception { price(true); }

    @Test public void oursWholePictures() throws Exception { price(false); }

    private void price(boolean old) throws Exception {
        begin(old, false, false);
        int parts = NAME.length;
        double[] at = new double[parts + 1];
        for (int part = 0; part < parts; part++) {
            boolean asks = part % 2 == 1;
            long end = SystemClock.elapsedRealtime() + SECONDS[part] * 1000L, next = 0;
            while (SystemClock.elapsedRealtime() < end) {
                if (asks && SystemClock.elapsedRealtime() >= next) {
                    next = SystemClock.elapsedRealtime() + 2000;
                    ask(old);
                }
                if (part >= 4) shade();
                else {
                    if (part >= 2) again(old);
                    SystemClock.sleep(200);
                }
            }
            at[part + 1] = filmed();
        }
        t.go(false, false);
        t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress());
        SystemClock.sleep(4000);
        File f = t.rig.take();
        int[] whole = new int[parts];
        for (int part = 0; part < parts; part++) {
            double from = part == 0 ? 0 : at[part] + 1, s = at[part + 1] - from;
            Kept k = read(f, from, at[part + 1]);
            whole[part] = k.whole;
            Log.i(TAG, String.format(Locale.US, "%s, %s: %.1f pictures a second, %.0f kbit/s; %s", old ? "old" : "ours", NAME[part], k.pictures / s, k.bytes * 8 / 1000.0 / s, k));
        }
        assertTrue("a whole picture asked for on a still screen does not come: " + whole[1] + " in 19 s", whole[1] >= 7);
    }

    /** The screen as it is, drawn once more: the recorder's own way with a still one. */
    private void again(boolean old) throws Exception {
        Object drawing = old ? null : TakeTrouble.field(film, "drawing");
        com.fadcam.opengl.FilmPainter p = (com.fadcam.opengl.FilmPainter) (old ? TakeTrouble.field(film, "glWatermarkRenderer") : made(drawing, "painter"));
        android.os.Handler h = (android.os.Handler) (old ? TakeTrouble.field(film, "glRenderHandler") : made(drawing, "handler"));
        h.post(() -> p.renderFrame(true));
    }

    private static Object made(Object of, String name) throws Exception {
        java.lang.reflect.Method m = of.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(of);
    }

    private void shade() {
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(900);
        t.rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(700);
    }
}
