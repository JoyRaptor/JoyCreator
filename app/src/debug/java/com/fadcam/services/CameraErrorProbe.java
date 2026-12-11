package com.fadcam.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * DEBUG BUILDS ONLY. REC-uw phone check: makes the recorder report a camera device error on its open camera, as the
 * Tab S8's ultra-wide did, so the early failover to the main lens can be proven without a broken lens.
 * adb shell am broadcast -n com.fadcam.beta/com.fadcam.services.CameraErrorProbe [--ei error 4]
 */
public class CameraErrorProbe extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Intent toService = new Intent(context, RecordingService.class).setAction("com.fadcam.debug.CAMERA_ERROR")
                .putExtra("error", intent.getIntExtra("error", 4));
        try {
            context.startService(toService);
            setResultData("sent");
        } catch (Exception e) {
            setResultData("failed: " + e.getMessage());
        }
    }
}
