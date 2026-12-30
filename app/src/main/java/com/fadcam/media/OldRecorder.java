package com.fadcam.media;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.SharedPreferencesManager;

/**
 * The parts of the recorder that were there before ours. They film unless the tick is taken away (Settings, Playing videos,
 * "The old recorder"): somebody who never touched it gets the old recorder, and a choice that was saved is kept, until
 * ours have filmed on real phones. A take asks when it begins, so a change never lands in the middle of one.
 */
public final class OldRecorder {

    public static final String KEY = "recorder_use_old";

    /** Before a recorder has asked, and when nothing was saved: the old recorder. */
    private static volatile boolean old = true;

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
        wokeForTest = old ? "old" : "ours";
    }

    /** Tests only: which recorder the last one to wake chose, "old" or "ours"; null when none woke since it was cleared. */
    public static volatile String wokeForTest;

    /** True when a choice was ever saved on this phone. */
    public static boolean saved(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.contains(KEY);
    }

    /** As if nobody had ever touched the tick. */
    public static void forget(@NonNull Context c) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().remove(KEY).apply();
        old = on(c);
    }

    public static boolean on(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.getBoolean(KEY, true);       // nothing saved: the old recorder
    }

    public static void set(@NonNull Context c, boolean on) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putBoolean(KEY, on).apply();
        old = on;
    }
}
