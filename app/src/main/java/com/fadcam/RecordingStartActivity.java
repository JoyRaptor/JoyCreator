package com.fadcam;

import android.Manifest;
import android.content.Intent;

import androidx.annotation.NonNull;

import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.utils.ServiceStartPolicy;

import cc.joycreator.quick.QuickDoor;

/** Films at once: the home-screen buttons, the phone's own app menu and Joybot. Their names for it must stay as they are. */
public final class RecordingStartActivity extends QuickDoor {

    public static final String EXTRA_SHORTCUT_CAMERA_MODE = "shortcut_camera_mode";
    /** "current" is the camera used last. */
    public static final String CAMERA_MODE_BACK = "back", CAMERA_MODE_FRONT = "front", CAMERA_MODE_CURRENT = "current", CAMERA_MODE_DUAL = "dual";

    @Override
    protected void open() {
        if (filming(this) != null) {
            say(R.string.quick_already_filming, true);
            return;
        }
        boolean sound = SharedPreferencesManager.getInstance(this).isRecordAudioEnabled();
        allowed(new String[]{Manifest.permission.CAMERA}, sound ? new String[]{Manifest.permission.RECORD_AUDIO} : new String[0], this::film);
    }

    private void film() {
        String with = getIntent().getStringExtra(EXTRA_SHORTCUT_CAMERA_MODE);
        boolean both = CAMERA_MODE_DUAL.equals(with);
        if (!CAMERA_MODE_CURRENT.equals(with)) use(both ? CameraType.DUAL_PIP : CAMERA_MODE_FRONT.equals(with) ? CameraType.FRONT : CameraType.BACK);
        Intent go = both ? tell(DualCameraRecordingService.class, Constants.INTENT_ACTION_START_DUAL_RECORDING)
                : tell(RecordingService.class, Constants.INTENT_ACTION_START_RECORDING);
        try {
            ServiceStartPolicy.startRecordingAction(this, go);
            finish();
        } catch (RuntimeException e) {
            FLog.e("QuickFilm", "it did not start", e);
            say(R.string.recording_start_failed, false);
        }
    }

    private void use(@NonNull CameraType camera) {
        SharedPreferencesManager.getInstance(this).sharedPreferences.edit().putString(Constants.PREF_CAMERA_SELECTION, camera.name()).apply();
    }
}
