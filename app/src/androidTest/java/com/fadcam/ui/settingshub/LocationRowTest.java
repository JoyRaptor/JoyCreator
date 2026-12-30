package com.fadcam.ui.settingshub;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/** Settings' "Location in video files" lands on our Camera page with that very row in sight. */
@RunWith(AndroidJUnit4.class)
public final class LocationRowTest {
    private final Instrumentation in = InstrumentationRegistry.getInstrumentation();

    @Test public void theRowIsInSight() throws Exception {
        Assume.assumeTrue("SKIPPED: emulators only: it skips the intro", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        SharedPreferences prefs = SharedPreferencesManager.getInstance(in.getTargetContext()).sharedPreferences;
        prefs.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        picker(false);
        MainActivity main = (MainActivity) in.startActivitySync(
                new Intent(in.getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            SystemClock.sleep(4000);
            in.runOnMainSync(() -> SettingsHubFragment.openAt(main, SettingsKey.LOCATION_EMBED));
            SystemClock.sleep(2500);
            in.runOnMainSync(() -> {
                Fragment hub = main.getSupportFragmentManager().findFragmentByTag(SettingsHubFragment.TAG);
                assertNotNull("Settings is open", hub);
                SettingsDestinations.open(hub, SettingsKey.LOCATION_EMBED);
            });
            SystemClock.sleep(2500);
            picture();
            in.runOnMainSync(() -> {
                View row = main.findViewById(R.id.camera_page_place);
                assertNotNull("the Camera page, with its place row", row);
                Rect seen = new Rect();
                assertTrue("the row is on the screen", row.getGlobalVisibleRect(seen));
                assertTrue("all of it: " + seen.height() + " of " + row.getHeight(), seen.height() >= row.getHeight() - 1);
            });
        } finally {
            in.runOnMainSync(main::finish);
            picker(true);
        }
    }

    /** With no folder picker on the phone the first-run folder step is not due, and the app itself is what is seen. */
    private void picker(boolean on) {
        for (String p : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            try (android.os.ParcelFileDescriptor.AutoCloseInputStream s = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                    in.getUiAutomation().executeShellCommand("pm " + (on ? "enable" : "disable-user") + " --user 0 " + p))) {
                while (s.read() >= 0) { }
            } catch (java.io.IOException ignored) { }
        }
        SystemClock.sleep(1000);
    }

    private void picture() throws Exception {
        File dir = new File(in.getTargetContext().getFilesDir(), "motion-emu/location-row");
        dir.mkdirs();
        Bitmap b = in.getUiAutomation().takeScreenshot();
        if (b == null) return;
        try (FileOutputStream o = new FileOutputStream(new File(dir, "location.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
