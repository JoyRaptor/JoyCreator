package com.fadcam.ui.lobby;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import androidx.annotation.NonNull;

/**
 * The biggest rooms' code, read while the person looks at the lobby (FIRST10-a). Android reads a room's code the first time it
 * opens and holds the whole app still meanwhile: about half a second of Studio's first opening on the Note 9. Reading it early,
 * on a background thread once the lobby has been quiet for a moment, takes that out of the wait. Nothing is opened or built.
 *
 * <p>Only rooms whose own static parts are plain values belong here: they are set up on this thread, not the main one.</p>
 */
final class RoomsReady {

    private static final long AFTER_MS = 2500L;
    private static final String[] ROOMS = {
            "com.fadcam.ui.faditor.FaditorEditorActivity",
            "cc.joycreator.joybrush.android.JoyBrushActivity",
            "cc.joycreator.avatar.AvatarRoomActivity"};
    private static boolean asked;

    private RoomsReady() {}

    /** Once per run of the app, from the lobby. */
    static void soon(@NonNull Context context) {
        if (asked) return;
        asked = true;
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null || am.isLowRamDevice()) return;
        final ClassLoader loader = context.getClassLoader();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Thread t = new Thread(() -> {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                for (String room : ROOMS) {
                    try {
                        Class.forName(room, true, loader);
                    } catch (ClassNotFoundException | LinkageError e) {
                        android.util.Log.w("RoomsReady", room, e);   // the room says so itself when it is opened
                    }
                }
            }, "rooms-ready");
            t.start();
        }, AFTER_MS);
    }
}
