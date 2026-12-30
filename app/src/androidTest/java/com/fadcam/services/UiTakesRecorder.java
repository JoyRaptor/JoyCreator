package com.fadcam.services;

import android.content.Context;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.media.OldRecorder;

import org.junit.runner.Description;
import org.junit.runner.Result;
import org.junit.runner.notification.RunListener;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Lets the tests that start takes through the screen (the camera page, the hover widget, the scan) run once more with our
 * recorder, without a line of theirs changed. It does nothing at all unless the emulator was told so by
 * {@link OursForUiTakesTest}: then it saves the choice before each test, writes afterwards which recorder filmed, and
 * fails the class when the other one woke. What a person gets is not changed: nothing saved is still the old recorder.
 */
public final class UiTakesRecorder extends RunListener {
    static final String PROPERTY = "debug.joycreator.uitakes";
    private static final String TAG = "TakeTests";

    /** "" (nothing is done), "ours", "old", or "wrong" (the old one is saved and ours is meant: the guard's own proof). */
    private String mode = "";

    @Override public void testRunStarted(Description all) {
        mode = told();
        if (!mode.isEmpty()) Log.i(TAG, "UI takes: this run is told \"" + mode + "\"");
    }

    @Override public void testStarted(Description d) {
        if (mode.isEmpty() || own(d)) return;
        Context app = app();
        if (mode.equals("ours")) OldRecorder.set(app, false);
        else if (mode.equals("wrong")) OldRecorder.set(app, true);
        else OldRecorder.forget(app);
        OldRecorder.wokeForTest = null;
    }

    @Override public void testFinished(Description d) {
        if (mode.isEmpty() || own(d)) return;
        String woke = OldRecorder.wokeForTest;
        String meant = mode.equals("old") ? "old" : "ours";
        boolean kept = mode.equals("old") ? !OldRecorder.saved(app()) : OldRecorder.saved(app()) && !OldRecorder.on(app());
        String name = d.getClassName().substring(d.getClassName().lastIndexOf('.') + 1) + "#" + d.getMethodName();
        Log.i(TAG, "UI takes: " + name + " filmed with " + (woke == null ? "no recorder (none woke)" : woke) + ", meant " + meant
                + (kept || mode.equals("wrong") ? "" : "; the choice was gone at the end of the test"));
        OldRecorder.forget(app());
        if (woke != null && !woke.equals(meant)) {
            throw new AssertionError(name + " filmed with the recorder called " + woke + " and meant " + meant);
        }
    }

    @Override public void testRunFinished(Result r) {
        if (!mode.isEmpty()) OldRecorder.forget(app());
    }

    private static boolean own(Description d) {
        return OursForUiTakesTest.class.getName().equals(d.getClassName());
    }

    private static Context app() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
    }

    /** What the emulator was told; "" on a phone and on an emulator that was told nothing. */
    static String told() {
        String hw = android.os.Build.HARDWARE;
        if (!hw.contains("ranchu") && !hw.contains("goldfish")) return "";
        try {
            Process p = new ProcessBuilder("getprop", PROPERTY).redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line = r.readLine();
                String s = line == null ? "" : line.trim();
                return s.equals("ours") || s.equals("old") || s.equals("wrong") ? s : "";
            }
        } catch (Exception e) {
            return "";
        }
    }
}
