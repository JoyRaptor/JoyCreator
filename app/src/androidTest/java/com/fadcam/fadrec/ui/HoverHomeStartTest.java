package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.C;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.media.OldRecorder;
import com.fadcam.media.RecorderSays;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Home, and Start on the widget right after it (CAP-homestart). Up to Android 11 a page that an app opens within 5 s of Home is put
 * aside, and the widget's Start goes through such a page. Either it films, or the person is told that it does not; and nobody is
 * filmed after Stop, a lock, or the widget's closing.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class HoverHomeStartTest extends HoverCase {
    private static final String TAG = "HomeStart";

    private final StringBuilder wrong = new StringBuilder();
    private SharedPreferencesManager prefs;
    private Set<File> before;
    private boolean old, had, was;
    private String sound, since;
    private long pressed;
    /** When the page that asks Android came up after the press, or 0. */
    private volatile long page;

    private final Application.ActivityLifecycleCallbacks pages = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) {
            if (a instanceof TransparentPermissionActivity && page == 0) page = SystemClock.uptimeMillis();
        }
        @Override public void onActivityStarted(@NonNull Activity a) { }
        @Override public void onActivityResumed(@NonNull Activity a) { }
        @Override public void onActivityPaused(@NonNull Activity a) { }
        @Override public void onActivityStopped(@NonNull Activity a) { }
        @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
        @Override public void onActivityDestroyed(@NonNull Activity a) { }
    };

    @Test @Covers("R1") public void a_nothingElseOld() throws Exception { nothingElse(true); }

    @Test @Covers("R1") public void a_nothingElseOurs() throws Exception { nothingElse(false); }

    @Test @Covers("R1") public void b_anIconOld() throws Exception { anIcon(true); }

    @Test @Covers("R1") public void b_anIconOurs() throws Exception { anIcon(false); }

    @Test @Covers("R1") public void c_stopOld() throws Exception { stopInTheGap(true); }

    @Test @Covers("R1") public void c_stopOurs() throws Exception { stopInTheGap(false); }

    @Test @Covers("R1") public void d_lockOld() throws Exception { lockInTheGap(true); }

    @Test @Covers("R1") public void d_lockOurs() throws Exception { lockInTheGap(false); }

    @Test @Covers("R1") public void e_widgetClosedOld() throws Exception { closedInTheGap(true); }

    @Test @Covers("R1") public void e_widgetClosedOurs() throws Exception { closedInTheGap(false); }

    private void nothingElse(boolean old) throws Exception {
        homeAndStart(old);
        long late = films(15_000);
        said("15 s after Start");
        if (late < 0) wrong("Start right after Home does not film within 15 s" + (told() ? ", and that is said" : ", and nobody says so"));
        endIt();
        nothingWrong();
    }

    /** An icon tapped on the home screen right after Start: the app that is to be filmed. */
    private void anIcon(boolean old) throws Exception {
        homeAndStart(old);
        anIconIsTapped();
        long late = films(15_000);
        said("15 s after Start and an icon");
        rig.shot("homestart_icon_" + name());
        if (late >= 0) {
            endIt();
            nothingWrong();
            return;
        }
        if (!told()) wrong("Start, then an icon: it does not film, and nobody says so");
        shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p " + rig.app.getPackageName());
        if (films(12_000) >= 0) wrong("filmed by surprise: back in the app, long after that Start");
        nothingWrong();
    }

    /** A Stop from anywhere: a take that was asked for and has not begun is not wanted any more. */
    private void stopInTheGap(boolean old) throws Exception {
        homeAndStart(old);
        sleep(700);
        if (!filmsNow()) Log.i(TAG, "Stop comes before it films");
        main(() -> {
            new MediaProjectionHelper(rig.app).stopScreenRecording();
            return null;
        });
        sleep(3000);        // a take that had begun is closed
        nobodyFilms(14_000, "Stop was pressed after the Start");
        nothingWrong();
    }

    private void lockInTheGap(boolean old) throws Exception {
        homeAndStart(old);
        sleep(700);
        boolean began = filmsNow();
        Log.i(TAG, "it films before the lock: " + began);
        shell("input keyevent 223");
        if (!began) nobodyFilms(13_000, "the phone was locked after the Start");
        shell("input keyevent 224");
        shell("wm dismiss-keyguard");
        if (!began) {
            nobodyFilms(8_000, "the phone was locked after the Start, and opened again 13 s later");
            if (!told()) wrong("locked, nothing films, and nobody says so");
        }
        nothingWrong();
    }

    private void closedInTheGap(boolean old) throws Exception {
        homeAndStart(old);
        sleep(700);
        boolean began = filmsNow();
        Log.i(TAG, "it films before the widget is closed: " + began);
        rig.stop();
        if (!began) nobodyFilms(14_000, "the widget was closed after the Start");
        nothingWrong();
    }

    // ---- what a person does

    /** The menu is open, Home is pressed, and Start within the same second. */
    private void homeAndStart(boolean old) throws Exception {
        this.old = old;
        prefs = SharedPreferencesManager.getInstance(rig.app);
        had = OldRecorder.saved(rig.app);
        was = OldRecorder.on(rig.app);
        sound = prefs.getScreenRecordingAudioSource();
        before = films();
        OldRecorder.set(rig.app, old);
        OldRecorder.wokeForTest = null;
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        MediaProjectionHelper.setStayReady(rig.app, false);
        MediaProjectionHelper.clearGrant();
        RecorderSays.saidForTest.clear();
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        ((Application) rig.app.getApplicationContext()).registerActivityLifecycleCallbacks(pages);
        rig.liftFloor();        // the home screen itself, not a window over it
        sleep(6000);            // the Home of the test's own beginning is over
        rig.openMenu();
        long now = System.currentTimeMillis();
        since = String.format(Locale.ROOT, "%d.%03d", now / 1000, now % 1000);
        page = 0;
        long home = SystemClock.uptimeMillis();
        assertTrue("LOST: Home", HoverRig.ui().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME));
        sleep(150);
        if (!rig.shown(C.RECORD)) rig.openMenu();
        tap(rig.find(C.RECORD));
        pressed = SystemClock.uptimeMillis();
        Log.i(TAG, name() + ": Start " + (pressed - home) + " ms after Home, Android " + Build.VERSION.SDK_INT);
    }

    /** A real icon of the home screen, opened by the launcher itself. */
    private void anIconIsTapped() {
        sleep(600);             // the widget waits 450 ms before it opens its page
        AccessibilityServiceInfo i = HoverRig.ui().getServiceInfo();
        i.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        HoverRig.ui().setServiceInfo(i);
        for (int n = 0; n < 5; n++, sleep(200)) {
            for (AccessibilityWindowInfo w : HoverRig.ui().getWindows()) {
                AccessibilityNodeInfo icon = icon(w.getRoot());
                if (icon == null) continue;
                Log.i(TAG, "the icon " + icon.getText() + ", " + (SystemClock.uptimeMillis() - pressed) + " ms after Start: "
                        + icon.performAction(AccessibilityNodeInfo.ACTION_CLICK));
                return;
            }
        }
        throw new AssertionError("LOST: the home screen has no icon to tap");
    }

    private static AccessibilityNodeInfo icon(AccessibilityNodeInfo n) {
        if (n == null || !String.valueOf(n.getPackageName()).contains("launcher")) return null;
        String says = String.valueOf(n.getText());
        if (n.isClickable() && (says.equals("Phone") || says.equals("Messages") || says.equals("Chrome"))) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo in = icon(n.getChild(i));
            if (in != null) return in;
        }
        return null;
    }

    // ---- what comes of it

    private boolean filmsNow() { return prefs.isScreenRecordingInProgress(); }

    /** How long after the press it films, in ms, or -1. */
    private long films(long ms) {
        for (long end = SystemClock.uptimeMillis() + ms; SystemClock.uptimeMillis() < end; sleep(50)) {
            if (!filmsNow()) continue;
            long late = SystemClock.uptimeMillis() - pressed;
            Log.i(TAG, name() + ": it films " + late + " ms after Start; its page came after " + (page == 0 ? "never" : (page - pressed) + " ms"));
            return late;
        }
        Log.i(TAG, name() + ": it does not film; its page came after " + (page == 0 ? "never" : (page - pressed) + " ms"));
        return -1;
    }

    private void nobodyFilms(long ms, String why) {
        if (films(ms) >= 0) wrong("filmed by surprise: " + why);
    }

    /** What the person was told, and whether Android put the page aside. */
    private void said(String when) {
        StringBuilder s = new StringBuilder();
        for (int w : RecorderSays.saidForTest) s.append(rig.app.getString(w)).append(" | ");
        Log.i(TAG, name() + ", " + when + ", said: " + (s.length() == 0 ? "nothing" : s));
    }

    private boolean told() {
        for (int w : RecorderSays.saidForTest) if (rig.app.getString(w).startsWith("Not recording.")) return true;
        return false;
    }

    private void endIt() {
        sleep(3000);
        new MediaProjectionHelper(rig.app).stopScreenRecording();
        HoverRig.until("the take is closed", 30_000, () -> !filmsNow());
        sleep(2500);
        Set<File> now = films();
        now.removeAll(before);
        for (File f : now) Log.i(TAG, f.getName() + ", " + f.length() / 1024 + " kB");
        if (now.size() != 1) wrong("there are " + now.size() + " films, not 1");
    }

    private Set<File> films() {
        Set<File> out = new HashSet<>();
        CameraRoomCase.walk(rig.app.getExternalFilesDir(null), out);
        CameraRoomCase.walk(rig.app.getFilesDir(), out);
        out.removeIf(f -> f.getName().endsWith(".png"));
        return out;
    }

    private void wrong(String what) {
        Log.w(TAG, name() + ": " + what);
        wrong.append("\nFAIL ").append(what);
    }

    private void nothingWrong() {
        boolean held = false;
        for (String l : shell("logcat -d -T " + since + " -s ActivityTaskManager ActivityManager").split("\n")) {
            if (l.contains("Activity start request from " + rig.app.getApplicationInfo().uid + " stopped")) held = true;
        }
        Log.i(TAG, name() + ": Android put the page aside: " + held);
        assertTrue(wrong.toString(), wrong.length() == 0);
    }

    private String name() { return old ? "old" : "ours"; }

    @After public void asItWas() {
        if (prefs == null) return;
        shell("input keyevent 224");
        shell("wm dismiss-keyguard");
        ((Application) rig.app.getApplicationContext()).unregisterActivityLifecycleCallbacks(pages);
        new MediaProjectionHelper(rig.app).stopScreenRecording();
        sleep(3000);
        rig.app.stopService(new Intent(rig.app, ScreenRecordingService.class));
        sleep(1500);
        MediaProjectionHelper.clearGrant();
        prefs.setScreenRecordingInProgress(false);
        prefs.setScreenRecordingState("NONE");
        prefs.setScreenRecordingAudioSource(sound);
        Set<File> now = films();
        now.removeAll(before);
        for (File f : now) f.delete();      // only what this test filmed
        String woke = OldRecorder.wokeForTest;
        if (had) OldRecorder.set(rig.app, was);
        else OldRecorder.forget(rig.app);
        if (woke != null) assertEquals("the recorder that filmed", name(), woke);
    }
}
