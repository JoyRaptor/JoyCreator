package com.fadcam;

import android.content.Intent;
import android.provider.Settings;

import com.fadcam.service.FadRecScreenshotAccessibilityService;

import cc.joycreator.quick.QuickDoor;

/** A picture of the screen, by the helper Android has a switch for; where that is off, the switch is opened. */
public final class ScreenShotCaptureActivity extends QuickDoor {

    @Override
    protected void open() {
        if (!FadRecScreenshotAccessibilityService.isServiceEnabled(this)) {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            say(R.string.screenshot_accessibility_enable_needed, false);
            return;
        }
        // A helper that is still waking up finds the note; one that is awake hears the call. Called once: a second call took
        // a second picture, or was refused by Android as too soon and said that the first had failed.
        FadRecScreenshotAccessibilityService.markPendingCapture(this);
        sendBroadcast(new Intent(Constants.ACTION_TRIGGER_FADREC_SCREENSHOT).setPackage(getPackageName()));
        finish();
    }
}
