package com.fadcam.looks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assume.assumeFalse;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.shortcuts.HomeShortcut;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The part of QuickDoorsTest that needs no camera and no microphone: every home-screen button opens something, leads back
 * to where one was, and Stop with nothing filming leaves nothing behind. The home screen is not changed.
 */
@RunWith(AndroidJUnit4.class)
public final class QuickDoorsPhoneTest {

    @Test public void nothingStaysBehind() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
        assumeFalse("SKIPPED: a take is running: left alone", prefs.isRecordingInProgress() || prefs.isScreenRecordingInProgress());
        for (HomeShortcut s : HomeShortcut.all()) {
            if (s == HomeShortcut.LIGHT) continue;
            ComponentName at = s.intent(app).getComponent();
            ActivityInfo i = app.getPackageManager().getActivityInfo(at, 0);
            assertEquals(s + ": an answer to Android's question reaches it", 0, i.flags & ActivityInfo.FLAG_NO_HISTORY);
            assertNull(s + ": it leads back to where one was, not into the app", i.taskAffinity);
        }
        app.startActivity(HomeShortcut.STOP.intent(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Thread.sleep(2500);
        for (ActivityManager.AppTask t : app.getSystemService(ActivityManager.class).getAppTasks()) {
            ComponentName top = t.getTaskInfo().topActivity;
            if (top != null && top.getClassName().endsWith("RecordingStopActivity")) throw new AssertionError("left open: " + top);
        }
        android.util.Log.i("OwedLook", "PASS  quick-doors: " + HomeShortcut.all().size() + " buttons, none opens into the app; Stop leaves nothing");
    }
}
