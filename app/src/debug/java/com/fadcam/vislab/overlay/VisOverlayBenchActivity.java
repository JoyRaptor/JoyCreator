package com.fadcam.vislab.overlay;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;

/**
 * DEBUG ONLY. Audit 10-18 R2 (Android 12+ blocks touches under a full-screen overlay that is too opaque):
 * <ul>
 *   <li>{@code -e do start --ez full true [-e look id]}: the floating visualiser, straight in full screen, the
 *       same {@link VisOverlayService#toggle} the recording toolbar calls.</li>
 *   <li>{@code -e do stop}: turns it off.</li>
 *   <li>{@code -e do control --ei seconds N}: the planted fault for the test, a full-screen
 *       {@code FLAG_NOT_TOUCHABLE} overlay at full opacity, as the visualiser was before the fix. Android 12+ must
 *       block a tap through it ("Untrusted touch due to occlusion" in the log), which proves the check can fail.</li>
 * </ul>
 * Logs to tag {@code VisOverlayBench}. Finishes at once.
 */
public class VisOverlayBenchActivity extends Activity {

    private static final String TAG = "VisOverlayBench";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String what = getIntent().getStringExtra("do");
        Context app = getApplicationContext();
        boolean canDraw = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(app);
        Log.i(TAG, "do=" + what + " sdk=" + Build.VERSION.SDK_INT + " canDrawOverlays=" + canDraw
                + " running=" + VisOverlayService.isRunning);
        if (!canDraw) {
            Log.i(TAG, "no overlay permission; nothing shown");
        } else if ("start".equals(what)) {
            boolean full = getIntent().getBooleanExtra("full", true);
            app.getSharedPreferences("vislab_overlay", MODE_PRIVATE).edit().putBoolean("full", full).commit();
            String look = getIntent().getStringExtra("look");
            if (look != null) VisOverlayService.setLook(app, look);
            if (!VisOverlayService.isRunning) VisOverlayService.toggle(app);
            Log.i(TAG, "started full=" + full);
        } else if ("stop".equals(what)) {
            if (VisOverlayService.isRunning) VisOverlayService.toggle(app);
            Log.i(TAG, "stopped");
        } else if ("control".equals(what)) {
            int seconds = getIntent().getIntExtra("seconds", 20);
            showControl(app, seconds);
        } else if ("where".equals(what)) {
            where();
        } else if ("stoprec".equals(what)) {
            // VL-f R1 (tools/phone-queue/entries/vl-f-r1-scripted-finger.ps1): stop the screen recording the entry
            // started, the way the recorder's own Stop does.
            new com.fadcam.fadrec.MediaProjectionHelper(app).stopScreenRecording();
            Log.i(TAG, "screen recording stop sent");
        }
        finish();
    }

    /**
     * VL-f R1: where the floating visualiser's box and its speaker button are on screen (a scripted finger taps them;
     * uiautomator cannot read a window that draws all the time), and what the controls say it hears.
     */
    private static void where() {
        try {
            java.lang.reflect.Field inst = VisOverlayService.class.getDeclaredField("instance");
            inst.setAccessible(true);
            Object s = inst.get(null);
            if (s == null) { Log.i(TAG, "where: not running"); return; }
            View box = (View) field(VisOverlayService.class, s, "box");
            Object controls = field(VisOverlayService.class, s, "controls");
            View phone = controls == null ? null : (View) field(OverlayControls.class, controls, "phone");
            android.widget.TextView hears = controls == null ? null
                    : (android.widget.TextView) field(OverlayControls.class, controls, "hears");
            Object full = field(VisOverlayService.class, s, "full");
            Log.i(TAG, "where box=" + rect(box) + " controls=" + (controls != null && ((View) controls).isShown())
                    + " speaker=" + rect(phone) + " speakerShown=" + (phone != null && phone.isShown())
                    + " hears='" + (hears == null ? "" : hears.getText()) + "' full=" + full);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "where failed: " + e);
        }
    }

    private static Object field(Class<?> type, Object on, String name) throws ReflectiveOperationException {
        java.lang.reflect.Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(on);
    }

    private static String rect(View v) {
        if (v == null) return "none";
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return "[" + at[0] + "," + at[1] + "," + (at[0] + v.getWidth()) + "," + (at[1] + v.getHeight()) + "]";
    }

    private static void showControl(Context app, int seconds) {
        WindowManager wm = (WindowManager) app.getSystemService(WINDOW_SERVICE);
        View v = new View(app);
        v.setBackgroundColor(Color.argb(40, 0, 255, 255));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.alpha = 1f;
        try {
            wm.addView(v, lp);
            Log.i(TAG, "control window up (alpha 1.0) for " + seconds + " s");
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try { wm.removeView(v); } catch (Exception ignored) { }
                Log.i(TAG, "control window removed");
            }, seconds * 1000L);
        } catch (Exception e) {
            Log.w(TAG, "control window failed", e);
        }
    }
}
