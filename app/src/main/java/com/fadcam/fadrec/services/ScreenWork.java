package com.fadcam.fadrec.services;

import android.content.Intent;

import androidx.annotation.NonNull;

/** What films the screen, as {@link ScreenRecordingService} sees it. All on the main thread. */
interface ScreenWork {
    /** Whatever the app, the hover controls, the notification or a shortcut asks for. */
    void command(@NonNull Intent asked);

    /** It finishes its file: a new take waits for it. */
    default boolean leaving() { return false; }

    /** The service goes: what was filmed must be in its file. */
    void over();
}
