package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.ComponentName;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.opengl.PhoneHold;
import com.fadcam.service.FadRecScreenshotAccessibilityService;
import com.fadcam.shortcuts.HomeShortcut;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The buttons on the home screen: one tap films, ends the film or takes a photo, and the person stays where they were. */
@RunWith(AndroidJUnit4.class)
public class QuickDoorsTest extends CameraRoomCase {

    private final List<Uri> kept = new CopyOnWriteArrayList<>();
    private BroadcastReceiver ear;

    private void listen() {
        ear = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String u = i.getStringExtra(Constants.EXTRA_RECORDING_URI_STRING);
                if (u != null) kept.add(Uri.parse(u));
            }
        };
        ContextCompat.registerReceiver(rig.app, ear, new IntentFilter(Constants.ACTION_RECORDING_COMPLETE), ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @After public void quiet() {
        PhoneHold.holdForTest(-1);
        if (ear != null) rig.app.unregisterReceiver(ear);
        for (Uri u : kept) if ("file".equals(u.getScheme())) new File(u.getPath()).delete();
    }

    private void tapOn(HomeShortcut s) { rig.app.startActivity(s.intent(rig.app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }

    private int[] photo(HomeShortcut s, int hold) throws Exception {
        PhoneHold.holdForTest(hold);
        int had = kept.size();
        tapOn(s);
        until(s + " held at " + hold + " is kept", 25_000, () -> kept.size() > had);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = rig.app.getContentResolver().openInputStream(kept.get(had))) { BitmapFactory.decodeStream(in, null, o); }
        sleep(1500);
        return new int[]{o.outWidth, o.outHeight};
    }

    @Test public void aPhotoIsLevelHoweverThePhoneIsHeld() throws Exception {
        listen();
        int[] up = photo(HomeShortcut.PHOTO, 0), side = photo(HomeShortcut.PHOTO, 90), other = photo(HomeShortcut.PHOTO, 270);
        assertTrue("upright: tall, " + up[0] + "x" + up[1], up[1] > up[0]);
        assertTrue("on its side: wide, " + side[0] + "x" + side[1], side[0] > side[1]);
        assertTrue("on its other side: wide, " + other[0] + "x" + other[1], other[0] > other[1]);
        assertEquals("one tap, one photo", 3, kept.size());
        assertTrue("a selfie is called one: " + name(HomeShortcut.SELFIE), name(HomeShortcut.SELFIE).contains("Selfie"));
        assertFalse("nothing is filmed for a photo", prefs.isRecordingInProgress());
    }

    private String name(HomeShortcut s) throws Exception {
        photo(s, 0);
        return Uri.decode(kept.get(kept.size() - 1).toString());
    }

    @Test public void oneTapFilmsAndOneEndsIt() {
        listen();
        tapOn(HomeShortcut.STOP);
        sleep(2500);
        assertFalse("nothing to stop, nothing begun", prefs.isRecordingInProgress());
        prefs.setRecordingInProgress(true);         // left behind by a take that broke off
        tapOn(HomeShortcut.FILM_FRONT);
        until("it films", 20_000, () -> prefs.isRecordingInProgress() && prefs.getCameraSelection() == CameraType.FRONT
                && com.fadcam.utils.ServiceUtils.isServiceRunning(rig.app, com.fadcam.services.RecordingService.class));
        sleep(5000);
        tapOn(HomeShortcut.FILM_BACK);              // again, by mistake
        sleep(2500);
        assertEquals("the film goes on as it was", CameraType.FRONT, prefs.getCameraSelection());
        assertTrue(prefs.isRecordingInProgress());
        tapOn(HomeShortcut.STOP);
        until("the film is there", 30_000, () -> !prefs.isRecordingInProgress() && !fresh().isEmpty());
    }

    @Test public void nothingStaysBehind() {
        for (HomeShortcut s : HomeShortcut.all()) {
            ComponentName at = s.intent(rig.app).getComponent();
            if (s == HomeShortcut.LIGHT) continue;
            try {
                ActivityInfo i = rig.app.getPackageManager().getActivityInfo(at, 0);
                assertEquals(s + ": an answer to Android's question reaches it", 0, i.flags & ActivityInfo.FLAG_NO_HISTORY);
                assertNull(s + ": it leads back to where one was, not into the app", i.taskAffinity);
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                throw new AssertionError(s + " opens nothing", e);
            }
        }
        tapOn(HomeShortcut.STOP);
        sleep(2500);
        for (ActivityManager.AppTask t : rig.app.getSystemService(ActivityManager.class).getAppTasks()) {
            ComponentName top = t.getTaskInfo().topActivity;
            assertFalse("closed: " + top, top != null && top.getClassName().endsWith("RecordingStopActivity"));
        }
        assertFalse("the picture helper is off on a new phone", FadRecScreenshotAccessibilityService.isServiceEnabled(rig.app));
    }
}
