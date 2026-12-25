package com.fadcam;

import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceUtils;

import cc.joycreator.quick.QuickDoor;

/** Ends whatever is being filmed: the camera, both cameras, the screen. */
public final class RecordingStopActivity extends QuickDoor {

    @Override
    protected void open() {
        boolean any = false;
        try {
            // A camera is told to stop whatever is written down about it: a film nobody can stop is worse than one word too many.
            if (ServiceUtils.isServiceRunning(this, DualCameraRecordingService.class)) {
                startService(tell(DualCameraRecordingService.class, Constants.INTENT_ACTION_STOP_DUAL_RECORDING));
                any = true;
            }
            if (ServiceUtils.isServiceRunning(this, RecordingService.class)) {
                startService(tell(RecordingService.class, Constants.INTENT_ACTION_STOP_RECORDING));
                any = true;
            }
            if (ServiceUtils.isServiceRunning(this, ScreenRecordingService.class) && SharedPreferencesManager.getInstance(this).isScreenRecordingInProgress()) {
                startService(tell(ScreenRecordingService.class, Constants.INTENT_ACTION_STOP_SCREEN_RECORDING));
                any = true;
            }
        } catch (RuntimeException e) {
            FLog.e("QuickStop", "it did not stop", e);
            say(R.string.recording_stop_failed, false);
            return;
        }
        if (any) finish(); else say(R.string.quick_nothing_to_stop, true);
    }
}
