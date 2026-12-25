package com.fadcam.media;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;

/**
 * The parts of the recorder that were there before ours, kept one tick away (Settings, Playing videos, "The old recorder") until
 * ours have filmed on real phones. A take asks when it begins, so a change never lands in the middle of one.
 */
public final class OldRecorder {

    public static final String KEY = "recorder_use_old";

    private static volatile boolean old;

    private OldRecorder() { }

    /** The film file is written by the old code: {@link FilmFile}. */
    static boolean files() { return old; }

    /** A take is drawn by the old code: {@link com.fadcam.opengl.FilmPainter}. */
    public static boolean painter() { return old; }

    /** A take of the cameras is made by the old code: {@link com.fadcam.opengl.CameraFilm}. */
    public static boolean camera() { return old; }

    /** A take of the screen is made by the old code: {@link com.fadcam.fadrec.encoding.ScreenFilm}. */
    public static boolean screen() { return old; }

    /** A recorder wakes up. */
    public static void read(@NonNull Context c) {
        old = on(c);
    }

    public static boolean on(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.getBoolean(KEY, false);
    }

    public static void set(@NonNull Context c, boolean on) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putBoolean(KEY, on).apply();
        old = on;
    }
}
