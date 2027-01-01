package com.fadcam.services;

import android.content.Context;
import android.util.Log;

import com.fadcam.media.OldRecorder;

/**
 * Which recorder a take test films with, chosen by name and checked afterwards. Somebody who never touched the tick gets
 * the old recorder; a test that means ours must say so, and one that filmed with the other than it meant fails.
 */
final class RecorderChoice {
    private static final String TAG = "TakeTests";
    private final Context app;
    private final boolean had, was;
    private final String who;
    private boolean wantOld;
    private boolean done;

    /** Ours, until the test says otherwise. */
    RecorderChoice(Context app) {
        this.app = app;
        had = OldRecorder.saved(app);
        was = OldRecorder.on(app);
        String name = "a test";
        for (StackTraceElement e : new Throwable().getStackTrace()) {
            String c = e.getClassName();
            if (c.endsWith("Test")) { name = c.substring(c.lastIndexOf('.') + 1); break; }
        }
        who = name;
        want(false);
    }

    /** For a person's own phone: a camera film made now is the old recorder's. Only looks, saves nothing. */
    static boolean oldFilmsAsItIs() { return OldRecorder.camera(); }

    void want(boolean old) {
        wantOld = old;
        OldRecorder.set(app, old);
        OldRecorder.wokeForTest = null;
    }

    /** As on a phone where nobody ever touched the tick. */
    void nothingSaved() {
        OldRecorder.forget(app);
        wantOld = true;
        OldRecorder.wokeForTest = null;
    }

    /** Puts the phone's own choice back, says in the log which recorder filmed, and fails when it was not the one meant. */
    void back() {
        if (done) return;
        done = true;
        String woke = OldRecorder.wokeForTest;
        if (had) OldRecorder.set(app, was);
        else OldRecorder.forget(app);
        String meant = wantOld ? "old" : "ours";
        Log.i(TAG, who + " filmed with " + (woke == null ? "no recorder (none woke)" : woke) + ", meant " + meant);
        if (woke != null && !woke.equals(meant)) {
            throw new AssertionError(who + " filmed with the recorder called " + woke + " and meant " + meant);
        }
    }
}
