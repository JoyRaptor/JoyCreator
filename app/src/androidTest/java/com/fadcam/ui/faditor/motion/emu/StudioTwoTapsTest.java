package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import cc.joycreator.fingers.FingerTime;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;

/**
 * Two quick taps on a sound nobody had picked open its drawer, also when the app is busy between them (the first tap picks the
 * sound and rebuilds the tool row, which on a slow phone ate the pair's 320 ms). Two slow taps do not.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioTwoTapsTest {
    private FaditorEditorActivity a;
    private EditorTimelineView t;

    @Test public void quickTapsOpenTheDrawerWhileTheAppIsBusy() throws Exception { assertTrue("the sound's drawer opens", opens("busy", 150, 600)); }
    @Test public void quickTapsOpenTheDrawer() throws Exception { assertTrue("the sound's drawer opens", opens("quick", 150, 0)); }
    @Test public void slowTapsAreTwoTaps() throws Exception { assertFalse("the drawer stays closed", opens("slow", 700, 0)); }

    /** @param apart from the first lift to the second, by the finger @param busyMs the app hears nothing for this long after the first tap */
    private boolean opens(String name, long apart, long busyMs) throws Exception {
        FaditorProject p = new FaditorProject("TEST-twotaps-" + name);
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_twotaps.png");
        Bitmap b = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF28963C);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        c.setInPointMs(0);
        c.setOutPointMs(6000);
        p.getTimeline().addClip(c);
        AudioClip s = sound("song", "s", 0, 5000, true);
        p.getTimeline().addAudioClip(s, false);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            Thread.sleep(5000);
            t = (EditorTimelineView) field(a, "editorTimeline");
            onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 2500L));
            Thread.sleep(1000);
            assertFalse("nothing is open to begin with", showing());
            assertFalse("the sound is not picked to begin with", s.getId().equals(t.getSelectedLayerItemId()));
            float[] at = middle(s.getId());
            told = new FingerTime("two taps " + name);
            long down = SystemClock.uptimeMillis();
            put(down, down, MotionEvent.ACTION_DOWN, at, true);
            put(down, down + 40, MotionEvent.ACTION_UP, at, true);
            if (busyMs > 0) new Handler(Looper.getMainLooper()).postAtFrontOfQueue(() -> SystemClock.sleep(busyMs));
            long again = down + apart;
            put(again, again, MotionEvent.ACTION_DOWN, at, false);
            put(again, again + 40, MotionEvent.ACTION_UP, at, false);
            told.done();
            Thread.sleep(3000);
            boolean open = showing(), picked = s.getId().equals(t.getSelectedLayerItemId());
            MotionEmu.log("two-taps " + name + ": lifts " + apart + " ms apart, busy " + busyMs + " ms: drawer " + (open ? "open" : "closed") + ", the sound " + (picked ? "picked" : "not picked"));
            StudioSoundOnlyTest.shot(p, name);
            assertTrue("the taps reached the sound", picked);
            return open;
        }
    }

    /**
     * Pairs on a sound that is picked already, over and over, the app busy for a while after the first press, the first
     * lift or the second press (12-24: one pair in a few opened nothing). Every pair opens the drawer.
     */
    @Test public void everyPairOpensTheDrawer() throws Exception {
        FaditorProject p = new FaditorProject("TEST-twotaps-many");
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_twotaps.png");
        Bitmap b = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF28963C);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        c.setInPointMs(0);
        c.setOutPointMs(6000);
        p.getTimeline().addClip(c);
        AudioClip s = sound("song", "s", 0, 5000, true);
        p.getTimeline().addAudioClip(s, false);
        StringBuilder missed = new StringBuilder();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            Thread.sleep(5000);
            t = (EditorTimelineView) field(a, "editorTimeline");
            onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 2500L));
            onMain(() -> t.selectLayerItemById(s.getId()));
            Thread.sleep(1500);
            int[][] busy = {{-1, 0}, {0, 300}, {0, 600}, {1, 300}, {1, 600}, {2, 300}, {2, 600}};
            for (int round = 0; round < 3; round++) for (int[] when : busy) {
                assertFalse("closed before the pair", showing());
                float[] at = middle(s.getId());
                String what = "round " + round + ", " + (when[0] < 0 ? "not busy" : "busy " + when[1] + " ms after "
                        + new String[]{"the first press", "the first lift", "the second press"}[when[0]]);
                android.util.Log.d("TWOTAPS", "pair: " + what);
                told = new FingerTime("two taps many, " + what);
                long first = SystemClock.uptimeMillis();
                for (int i = 0; i < 4; i++) {
                    long downAt = first + i / 2 * 130;
                    put(downAt, downAt + i % 2 * 50, i % 2 == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP, at, i == when[0]);
                    if (i == when[0]) {
                        long ms = when[1];
                        new Handler(Looper.getMainLooper()).postAtFrontOfQueue(() -> SystemClock.sleep(ms));
                    }
                }
                told.done();
                Thread.sleep(2000);
                boolean open = showing();
                MotionEmu.log("two-taps many, " + what + ": drawer " + (open ? "open" : "closed"));
                if (!open) missed.append("; ").append(what);
                onMain(() -> { if (open) ((ObjectDrawer) field(a, "objectDrawer")).hide(); t.picked().setPicking(false); });
                Thread.sleep(800);
            }
            StudioSoundOnlyTest.shot(p, "many");
        }
        assertTrue("every pair opens the drawer; missed" + missed, missed.length() == 0);
    }

    private FingerTime told;

    private boolean showing() {
        boolean[] is = new boolean[1];
        onMain(() -> {
            try {
                java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField("objectDrawer");   // null until the first one opens
                f.setAccessible(true);
                ObjectDrawer d = (ObjectDrawer) f.get(a);
                is[0] = d != null && d.isShowing();
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
        return is[0];
    }

    private float[] middle(String id) {
        RectF[] r = new RectF[1];
        onMain(() -> {
            try {
                Method m = EditorTimelineView.class.getDeclaredMethod("barOf", String.class);
                m.setAccessible(true);
                r[0] = (RectF) m.invoke(t, id);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
        int[] at = new int[2];
        t.getLocationOnScreen(at);
        return new float[]{at[0] + r[0].centerX() - (Float) field(t, "scrollOffsetPx"), at[1] + r[0].centerY()};
    }

    /** The event carries the finger's own time, however late the app hears of it. */
    private void put(long down, long when, int action, float[] at, boolean wait) throws Exception {
        long early = when - SystemClock.uptimeMillis();
        if (early > 0) Thread.sleep(early);
        MotionEvent e = MotionEvent.obtain(down, when, action, at[0], at[1], 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        told.sending(e);
        assertTrue("the touch is taken", MotionEmu.ins().getUiAutomation().injectInputEvent(e, wait));
        e.recycle();
    }
}
