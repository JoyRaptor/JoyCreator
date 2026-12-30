package com.fadcam.fadrec.encoding;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.fadrec.Mp4Rotation;
import com.fadcam.fadrec.TurnedScreen;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;

/**
 * The screen turning or unfolding while it is filmed (owner, 12-16): it is captured at full size and laid sideways into the
 * film, never shrunk with black bars; a file that was sideways for most of its length is marked to play turned.
 */
final class ScreenShape implements DisplayManager.DisplayListener {

    interface Turned { void to(boolean sideways, int captureW, int captureH); }

    private static final String TAG = "ScreenShape";
    /** The notice of a turn can come while the screen still reads upright, with none after it; a look costs next to nothing. */
    private static final long LOOK_MS = 500;

    @Nullable private final DisplayManager screens;
    private final int w, h;
    private final boolean fill;
    private final Turned turned;
    private final TurnedScreen.Tally tally = new TurnedScreen.Tally();
    @Nullable private Handler on;
    @Nullable private volatile int[] captured;
    private volatile boolean sideways;

    /** @param w the film's own size */
    ScreenShape(@NonNull Context c, int w, int h, boolean fill, @NonNull Turned turned) {
        screens = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
        this.w = w;
        this.h = h;
        this.fill = fill;
        this.turned = turned;
    }

    /** What the screen is to be captured at. */
    @NonNull int[] captured() {
        int[] c = captured;
        return c != null ? c : new int[]{w, h};
    }

    boolean sideways() { return sideways; }

    /** On the drawing thread, always. */
    void look() {
        Display d = screens == null ? null : screens.getDisplay(Display.DEFAULT_DISPLAY);
        if (d == null) return;
        DisplayMetrics m = new DisplayMetrics();
        d.getRealMetrics(m);
        boolean now = TurnedScreen.sideways(w, h, m.widthPixels, m.heightPixels);
        int[] cap = TurnedScreen.captureSize(w, h, m.widthPixels, m.heightPixels, fill);
        if (now == sideways && Arrays.equals(cap, captured)) return;     // unfolding changes the size alone
        sideways = now;
        captured = cap;
        tally.at(System.currentTimeMillis(), now);
        turned.to(now, cap[0], cap[1]);
        FLog.i(TAG, "Screen of " + m.widthPixels + " x " + m.heightPixels + " in a film of " + w + " x " + h + ": captured at "
                + cap[0] + " x " + cap[1] + (now ? ", laid sideways" : ", upright") + (fill ? ", filled" : ""));
    }

    private final Runnable again = new Runnable() {
        @Override public void run() {
            Handler at = on;
            if (at == null) return;
            look();
            at.postDelayed(this, LOOK_MS);
        }
    };

    /** From now on it is watched. @param on the drawing thread's */
    void follow(@NonNull Handler on) {
        this.on = on;
        if (screens != null) screens.registerDisplayListener(this, on);
        on.post(again);
    }

    void stop() {
        Handler was = on;
        on = null;
        if (was == null) return;
        was.removeCallbacks(again);
        if (screens != null) screens.unregisterDisplayListener(this);
    }

    @Override public void onDisplayAdded(int id) { }

    @Override public void onDisplayRemoved(int id) { }

    @Override public void onDisplayChanged(int id) {
        if (id == Display.DEFAULT_DISPLAY && on != null) look();
    }

    // ---- how a file is to play

    /** For the file that ends now; the next one is counted from here. */
    int endFile() {
        long now = System.currentTimeMillis();
        int turn = tally.savedTurn(now);
        tally.restart(now);
        return turn;
    }

    /** After the file is closed. @param fd stays open: it is somebody else's */
    static void mark(int turn, @Nullable String path, @Nullable FileDescriptor fd) {
        if (turn == 0) return;
        try {
            int tracks = 0;
            if (path != null) {
                try (RandomAccessFile f = new RandomAccessFile(path, "rw")) {
                    tracks = Mp4Rotation.setRotation(f.getChannel(), turn);
                }
            } else if (fd != null) {
                tracks = Mp4Rotation.setRotation(new FileInputStream(fd).getChannel(), new FileOutputStream(fd).getChannel(), turn);
            }
            FLog.i(TAG, "Mostly sideways: plays turned by " + turn + " (" + tracks + ")");
        } catch (IOException | RuntimeException e) {        // it plays, on its side
            FLog.w(TAG, "The file could not be marked to play turned", e);
        }
    }
}
