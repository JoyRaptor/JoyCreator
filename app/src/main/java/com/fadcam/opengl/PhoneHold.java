package com.fadcam.opengl;

import android.content.Context;
import android.view.OrientationEventListener;

import androidx.annotation.VisibleForTesting;

import com.fadcam.media.FilmTurn;

/**
 * How the phone is held, for a film that is to be level ({@link FilmTurn}): 0, 90, 180 or 270. The picture follows the
 * hand until a take starts, and then stays: a film does not turn over halfway. Works with the screen's turning locked.
 */
public final class PhoneHold extends OrientationEventListener {
    /** Kept between cameras, so the next one starts right even when the phone lies flat. */
    private static volatile int last = 0;
    /** A test says how the phone is held; -1 = ask the phone. */
    private static volatile int forTest = -1;

    private volatile int hold = last;
    private volatile boolean read, kept;

    PhoneHold(Context context) {
        super(context.getApplicationContext());
        if (canDetectOrientation()) enable();
    }

    @Override public void onOrientationChanged(int clockwise) {
        if (clockwise < 0) return;
        last = FilmTurn.hold(clockwise, last);
        if (kept && read) return;
        hold = last;
        read = true;
    }

    /** A take starts: as it is held now (or at the very first reading, when none has come yet). */
    void keep() {
        kept = true;
    }

    int now() {
        return forTest >= 0 ? forTest : hold;
    }

    /** How the phone was held when last asked. */
    public static int latest() {
        return forTest >= 0 ? forTest : last;
    }

    @VisibleForTesting public static void holdForTest(int hold) {
        forTest = hold;
    }
}
