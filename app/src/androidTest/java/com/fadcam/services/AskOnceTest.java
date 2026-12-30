package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.NotificationManager;
import android.os.Build;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * Android's "start recording?" question. After the first take the test takes back the answer it had given beforehand, so a
 * second take can only film when Android is not asked again.
 */
@RunWith(AndroidJUnit4.class)
public class AskOnceTest {
    private TakeRig rig;

    @Before public void ready() {
        rig = new TakeRig();
        MediaProjectionHelper.setStayReady(rig.app, false);
        MediaProjectionHelper.clearGrant();
    }

    @After public void back() {
        if (rig == null) return;
        MediaProjectionHelper.setStayReady(rig.app, false);
        SystemClock.sleep(1500);
        MediaProjectionHelper.clearGrant();
        rig.back();
    }

    /** Android 13 and older let one yes serve for as long as the app runs, also after the recorder's service has ended. */
    @Test public void olderAndroidAsksOnce() throws Exception {
        Assume.assumeTrue("SKIPPED: Android 13 and older only", Build.VERSION.SDK_INT < 34);
        take();
        assertEquals("the first take", 1, rig.fresh().size());
        assertNotNull("the yes was thrown away with the first take", MediaProjectionHelper.reusableGrant());
        secondWithoutAsking();
    }

    /** With "Stay ready" on, on every Android: the capture rests between takes, saves nothing, says so, and can be turned off. */
    @Test public void staysReadyBetweenTakes() throws Exception {
        MediaProjectionHelper.setStayReady(rig.app, true);
        take();
        File first = rig.take();
        assertNotNull("the first take", first);
        assertTrue("it is ready", MediaProjectionHelper.isReady());
        assertTrue("and says so", notice(R.string.screen_ready_title));
        long size = first.length();
        move();
        SystemClock.sleep(8000);
        assertEquals("nothing is made while it rests", 1, rig.fresh().size());
        assertEquals("nothing is added while it rests", size, first.length());
        secondWithoutAsking();
        assertTrue("ready again", MediaProjectionHelper.isReady());
        MediaProjectionHelper.setStayReady(rig.app, false);
        SystemClock.sleep(3000);
        assertFalse("turned off", MediaProjectionHelper.isReady());
        assertFalse("its notice is gone", notice(R.string.screen_ready_title));
        if (Build.VERSION.SDK_INT >= 34) assertNull("the next take asks", MediaProjectionHelper.reusableGrant());
    }

    /** Off, as it comes: nothing stays open after a take. */
    @Test public void offMeansOff() {
        take();
        assertFalse("it stayed ready without being asked to", MediaProjectionHelper.isReady());
        assertFalse(notice(R.string.screen_ready_title));
    }

    private void secondWithoutAsking() throws Exception {
        rig.shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA default");
        rig.screenUnasked();
        SystemClock.sleep(9000);
        move();
        rig.screen(false);
        SystemClock.sleep(9000);
        assertEquals("the second take did not start: Android was asked again", 2, rig.fresh().size());
        for (File f : rig.fresh()) {
            assertTrue(f.getName() + " has film", TakeRig.track(f, "video/")[0] > 5);
            assertTrue(f.getName() + " has sound", TakeRig.track(f, "audio/")[1] > 4);
        }
    }

    private void take() {
        rig.screen(true);
        SystemClock.sleep(12_000);
        move();
        rig.screen(false);
        SystemClock.sleep(9000);
    }

    /** A still screen sends no pictures. */
    private void move() {
        rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }

    private boolean notice(int title) {
        for (StatusBarNotification n : rig.app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (rig.app.getString(title).contentEquals(String.valueOf(n.getNotification().extras.getCharSequence("android.title")))) return true;
        }
        return false;
    }
}
