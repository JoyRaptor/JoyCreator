package com.fadcam.opengl;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.OrientationEventListener;

import androidx.annotation.VisibleForTesting;

import com.fadcam.media.FilmTurn;

/**
 * How the phone is held, for a film that is to be level ({@link FilmTurn}): 0, 90, 180 or 270. The picture follows the
 * hand until a take starts, and then stays: a film does not turn over halfway. Works with the screen's turning locked.
 */
public final class PhoneHold extends OrientationEventListener {
    private static final long SCREEN_MS = 250L;
    /** Kept between cameras, so the next one starts right even when the phone lies flat; -1 = never read. */
    private static volatile int last = -1;
    /** What the picture on screen was last laid out for. */
    private static volatile int inUse = 0;
    /** A test says how the phone is held; -1 = ask the phone. */
    private static volatile int forTest = -1;

    private final Display display;
    private volatile int hold;
    private volatile boolean read, kept;
    private int screen;
    private long screenAt = -SCREEN_MS;

    public PhoneHold(Context context) {
        super(context.getApplicationContext());
        DisplayManager dm = (DisplayManager) context.getApplicationContext().getSystemService(Context.DISPLAY_SERVICE);
        display = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
        hold = last >= 0 ? last : screen();
        if (canDetectOrientation()) enable();
    }

    @Override public void onOrientationChanged(int clockwise) {
        if (clockwise < 0) return;
        last = FilmTurn.hold(clockwise, last < 0 ? 0 : last);
        if (kept && read) return;
        hold = last;
        read = true;
    }

    /** A take starts: as it is held now (or at the very first reading, when none has come yet). */
    void keep() {
        kept = true;
    }

    int now() {
        return inUse = forTest >= 0 ? forTest : hold;
    }

    /** How the screen itself is turned, in the same degrees. */
    int screen() {
        long t = SystemClock.elapsedRealtime();
        if (display != null && t - screenAt >= SCREEN_MS) {
            screen = display.getRotation() * 90;
            screenAt = t;
        }
        return screen;
    }

    /** The hold the camera's picture is laid out for just now. */
    public static int inUse() {
        return inUse;
    }

    /** How the phone was held when last asked, whatever the picture is laid out for. */
    public static int lastRead() {
        return forTest >= 0 ? forTest : Math.max(0, last);
    }

    /** Whether the phone ever said how it is held: one that lay flat all along has not. */
    public static boolean known() {
        return forTest >= 0 || last >= 0;
    }

    @VisibleForTesting public static void holdForTest(int hold) {
        forTest = hold;
    }
}
