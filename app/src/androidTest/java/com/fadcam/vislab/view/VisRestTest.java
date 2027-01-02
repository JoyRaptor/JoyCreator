package com.fadcam.vislab.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.vislab.audio.Features;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/**
 * HOV-visualstill: after a frame that took very long the others get a turn; a pause, hiding, a new size and the end of
 * the picture each end that turn at once; a touch gets through in it, and no frame is drawn in its way. Here a slow frame is one whose sound takes {@link #SLOW_MS} to come, and the turn is
 * let as long, so that "at once" and "after the turn" cannot be mixed up on a slow machine.
 */
@RunWith(AndroidJUnit4.class)
public class VisRestTest {
    private static final long SLOW_MS = 8000, AT_ONCE_MS = 4000;

    private final Instrumentation in = InstrumentationRegistry.getInstrumentation();
    private final Context app = in.getTargetContext();
    private final AtomicInteger asked = new AtomicInteger(), answered = new AtomicInteger(), shown = new AtomicInteger();
    private volatile boolean slow;
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private VisTextureView view;

    @Before public void lay() throws Exception {
        assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        ParcelFileDescriptor p = in.getUiAutomation().executeShellCommand("appops set " + app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        try (java.io.InputStream s = new ParcelFileDescriptor.AutoCloseInputStream(p)) { while (s.read() >= 0) { } }
        until("a window over others is allowed", 8000, () -> android.provider.Settings.canDrawOverlays(app));
        in.runOnMainSync(() -> {
            view = new VisTextureView(app) {
                @Override public void onSurfaceTextureUpdated(@NonNull SurfaceTexture st) { shown.incrementAndGet(); }
            };
            view.restMs = SLOW_MS;
            view.setFeatureSource(dt -> {
                asked.incrementAndGet();
                if (slow) SystemClock.sleep(SLOW_MS);
                answered.incrementAndGet();
                return new Features();
            });
            wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
            lp = new WindowManager.LayoutParams(200, 200, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.y = 400;
            wm.addView(view, lp);
        });
        until("it draws", 60_000, () -> asked.get() > 5);
        slow = true;
        int n = asked.get();
        until("a slow frame is done", 60_000, () -> answered.get() > n + 1 || asked.get() > n && answered.get() == asked.get());
        SystemClock.sleep(500);         // drawn and shown: now the turn of the others
        assertEquals("it rests", asked.get(), answered.get());
    }

    @After public void lift() {
        slow = false;
        in.runOnMainSync(() -> { if (view != null && view.isAttachedToWindow()) wm.removeViewImmediate(view); });
    }

    private static void until(String what, long ms, BooleanSupplier ok) {
        long end = SystemClock.uptimeMillis() + ms;
        while (!ok.getAsBoolean()) {
            assertTrue("LOST: " + what, SystemClock.uptimeMillis() < end);
            SystemClock.sleep(20);
        }
    }

    /** Does it and waits for the next frame to begin. */
    private void drawsAtOnce(String what, Runnable does) {
        int n = asked.get();
        long t = SystemClock.uptimeMillis();
        in.runOnMainSync(does);
        until(what + " ends the turn at once", AT_ONCE_MS, () -> asked.get() > n);
        Log.i("VisRestTest", what + ": the next frame after " + (SystemClock.uptimeMillis() - t) + " ms of " + SLOW_MS);
    }

    @Test public void leftAloneItRests() {
        int n = asked.get();
        SystemClock.sleep(AT_ONCE_MS);
        assertEquals("LOST: the others get their turn", n, asked.get());
        until("and then it goes on", SLOW_MS * 2, () -> asked.get() > n);
    }

    @Test public void tap() {
        AtomicInteger felt = new AtomicInteger();
        int[] at = new int[2];
        in.runOnMainSync(() -> {
            view.setOnTouchListener((v, e) -> { felt.incrementAndGet(); return true; });
            view.getLocationOnScreen(at);
        });
        int n = asked.get();
        long t = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), action, at[0] + 100, at[1] + 100, 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            assertTrue("the touch is sent", in.getUiAutomation().injectInputEvent(e, false));
        }
        until("a tap gets through at once", AT_ONCE_MS, () -> felt.get() == 2);
        Log.i("VisRestTest", "a tap got through after " + (SystemClock.uptimeMillis() - t) + " ms");
        assertEquals("LOST: and no frame is drawn in its way", n, asked.get());
    }

    @Test public void size() {
        drawsAtOnce("a new size", () -> { lp.width = lp.height = 300; wm.updateViewLayout(view, lp); });
    }

    @Test public void hide() {
        drawsAtOnce("hiding", () -> view.setVisibility(View.INVISIBLE));
    }

    @Test public void pause() {
        int n = asked.get(), s = shown.get();
        in.runOnMainSync(() -> view.setPaused(true));
        until("a pause draws its one frame at once", AT_ONCE_MS, () -> shown.get() > s);
        SystemClock.sleep(SLOW_MS + 2000);
        assertEquals("LOST: nothing of the turn is left over: it stands still", n, asked.get());
        drawsAtOnce("going on", () -> view.setPaused(false));
    }

    @Test public void theEnd() {
        int n = asked.get();
        assertTrue("its thread is there", drawing());
        in.runOnMainSync(() -> wm.removeViewImmediate(view));
        until("its thread ends at once", AT_ONCE_MS, () -> !drawing());
        SystemClock.sleep(SLOW_MS + 1000);
        assertEquals("LOST: nothing is drawn after the end", n, asked.get());
        assertFalse(drawing());
    }

    private static boolean drawing() {
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals("vislab-gl") && t.isAlive()) return true;
        return false;
    }
}
