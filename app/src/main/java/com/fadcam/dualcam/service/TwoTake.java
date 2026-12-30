package com.fadcam.dualcam.service;

import android.content.Intent;

import androidx.annotation.NonNull;

/** One film of two cameras, as {@link DualCameraRecordingService} sees it. All on the main thread. */
interface TwoTake {
    /** Whatever the app, the notification or a shortcut asks for. */
    void command(@NonNull Intent asked);

    /** What Android's own "this camera is gone" comes to. */
    void cameraLost(boolean first);

    /** It finishes its file and takes no more orders: a new film waits for it. */
    default boolean leaving() { return false; }

    /** The service goes: what was filmed must be in its file. */
    void over();
}
