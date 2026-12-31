package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.tapAt;
import static com.fadcam.fadrec.ui.HoverRig.ui;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import com.fadcam.R;

import org.junit.After;
import org.junit.Rule;
import org.junit.rules.TestName;
import org.junit.rules.TestRule;
import org.junit.runners.model.Statement;

import java.io.File;
import java.util.HashSet;
import java.util.Set;

/** What the second group of Capture's STATE walks needs beside {@link StateWalkTakeCase}: Settings, photos, the notification. */
abstract class StateWalkMoreHands extends StateWalkTakeCase {
    private static final String SYSTEM = "com.android.systemui";
    @Rule public final TestName walk = new TestName();
    /** Every walk here is one with films: a film short of sound is told at its end, beside whatever else stopped it. */
    @Rule public final TestRule sound = (walked, what) -> new Statement() {
        @Override public void evaluate() throws Throwable {
            withFilms(() -> {
                try {
                    walked.evaluate();
                } catch (Exception | Error e) {
                    throw e;
                } catch (Throwable t) {
                    throw new Exception(t);
                }
            });
        }
    };
    private Set<File> photosBefore;
    private int atFinger;

    /** Each walk of a class numbers its pictures from 1, so its first letters keep them apart. */
    @Override String shot(String what) { return super.shot(walk.getMethodName().split("_")[0] + "_" + what); }

    @After public void nothingLeftOver() {
        if (rig == null) return;
        shell("cmd statusbar collapse");
        if (photosBefore != null) for (File f : photos()) if (!photosBefore.contains(f)) f.delete();     // only what this walk took
    }

    // ---- the take

    /** Into Capture on Camera, with its picture. */
    void cameraRoom() {
        walkIn();
        mode(R.string.capture_ui_mode_camera_hint);
        until("the camera's picture", 30_000, CameraRoomCase::live);
    }

    /** The finger on Record ends the take; the last time its clock showed. */
    int stopByFinger() {
        int seen = clock();
        atFinger = seen;
        hit(R.id.capture_record);
        return stopped(seen, () -> !prefs.isRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
    }

    /**
     * {@link #finished} for a take whose clock runs on for seconds after the finger: two cameras take that long to stop on the
     * emulator. The film may end anywhere between the finger and the clock's last word.
     */
    int filmed(File film, int last) throws Exception {
        long[] ms = {0};
        until("the film can be read", 30_000, () -> {
            ms[0] = inIt(film)[1];
            return ms[0] > 0;
        });
        Log.i(TAG, film.getName() + " lasts " + ms[0] + " ms; the clock: " + atFinger + " s at the finger, " + last + " s at the last");
        return finished(film, Math.max(atFinger, Math.min(last, Math.round(ms[0] / 1000f))));
    }

    /** How many pictures and sounds a film holds, and its last moment in ms. As recorded it says itself that it lasts 0. */
    static long[] inIt(File film) throws Exception {
        android.media.MediaExtractor x = new android.media.MediaExtractor();
        try {
            x.setDataSource(film.getAbsolutePath());
            long n = 0, end = 0;
            for (int i = 0; i < x.getTrackCount(); i++) x.selectTrack(i);
            for (long t; (t = x.getSampleTime()) >= 0; n++) {
                end = Math.max(end, t / 1000);
                if (!x.advance()) { n++; break; }
            }
            return new long[]{n, end};
        } finally {
            x.release();
        }
    }

    /** The camera's picture moves: a picture left standing has its colours too. */
    void moves(String what) {
        until(what, 25_000, () -> {
            android.graphics.Bitmap a = seen();
            sleep(1500);
            android.graphics.Bitmap b = seen();
            return a != null && b != null && !a.sameAs(b);
        });
    }

    private static android.graphics.Bitmap seen() {
        return main(() -> {
            View v = byId(R.id.capture_texture);
            return v == null ? null : ((android.view.TextureView) v).getBitmap(108, 108);
        });
    }

    /** The clock does not move for so long. */
    void stands(String what, long ms) {
        int at = clock();
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) {
            sleep(500);
            int now = clock();
            if (now == at) continue;
            rig.shot(shot("lost"));
            throw new AssertionError(what + ": the clock stood at " + at + " s and is now " + now + " s");
        }
    }

    // ---- Settings

    /** From Capture by the lobby's Setup to all settings, there to the Labs and into Motion Lab. */
    void motionLab() {
        captureToLobby();
        until("Setup in the lobby", 8000, () -> says(word(R.string.lobby_floor_setup)) != null);
        tap(says(word(R.string.lobby_floor_setup)));
        String labs = rig.app.getString(R.string.settingshub_jump, word(R.string.settingshub_section_labs));
        until("all settings", 10_000, () -> shown(byId(R.id.settingshub_list)) && says(labs) != null);
        sleep(1500);
        tap(says(labs));
        until("Motion Lab's row", 8000, () -> startsWith(word(R.string.settingshub_motion_lab)) != null);
        sleep(1500);
        tap(startsWith(word(R.string.settingshub_motion_lab)));
        until("the page", 10_000, () -> shown(byId(R.id.motion_page)));
        sleep(3000);
    }

    /** Each page's own back arrow to the lobby, and into Capture again. */
    void outOfMotionLab() {
        tap(byId(R.id.livepage_back));
        until("all settings again", 8000, () -> !shown(byId(R.id.motion_page)) && shown(byId(R.id.settingshub_back)));
        sleep(1500);
        tap(byId(R.id.settingshub_back));
        until("the lobby", 8000, () -> !shown(byId(R.id.settingshub_list)) && shown(byId(R.id.lobby_new_row)));
        sleep(2500);
        lobbyToCapture();
    }
    // ---- photos

    void countPhotos() { photosBefore = photos(); }

    Set<File> newPhotos() {
        Set<File> out = photos();
        out.removeAll(photosBefore);
        out.removeIf(f -> f.length() == 0);
        return out;
    }

    private Set<File> photos() {
        Set<File> out = new HashSet<>();
        pictures(rig.app.getExternalFilesDir(null), out);
        return out;
    }

    private static void pictures(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) pictures(f, out);
            else if (f.getName().endsWith(".jpg")) out.add(f);
        }
    }

    // ---- the notification

    /** Out of the app by the phone's Home button. */
    void home() {
        shell("input keyevent 3");
        until("the app is away", 8000, () -> !main(() -> activity().hasWindowFocus()));
        sleep(2000);
    }

    void comeBack() {
        icon();
        until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
        sleep(3000);
    }

    /** A finger from the top edge down opens the shade; the take's notification is there. */
    void shade() {
        String title = word(R.string.button_stop);          // every notification of a take has it
        AccessibilityServiceInfo how = ui().getServiceInfo();
        how.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ui().setServiceInfo(how);
        for (int i = 0; i < 3 && button(title) == null; i++) {
            shell("cmd statusbar collapse");           // a second drag on an open shade would open Android's quick settings
            sleep(1000);
            drag(rig.w * 0.4f, 3, rig.w * 0.4f, rig.h * 0.7f);
            sleep(2500);
        }
        if (inShade(title) == null) {
            rig.shot(shot("lost"));
            throw new AssertionError("LOST: no notification of the take");
        }
    }

    /** The button on it, or null; the notification is opened wide first when Android shows it folded. */
    AccessibilityNodeInfo button(String word) {
        AccessibilityNodeInfo b = inShade(word);
        if (b != null) return b;
        AccessibilityNodeInfo wide = inShade("Expand");
        if (wide != null) {
            touch(wide);
            sleep(1500);
        }
        return inShade(word);
    }

    /** One touch on the notification's button. */
    void press(String word) {
        AccessibilityNodeInfo b = button(word);
        rig.shot(shot("shade_" + word.toLowerCase(java.util.Locale.ROOT)));
        if (b == null) throw new AssertionError("the notification has no \"" + word + "\"");
        touch(b);
        Log.i(TAG, "pressed on the notification: " + word);
    }

    void closeShade() {
        shell("input keyevent 4");
        sleep(1500);
    }

    private static void touch(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.refresh();
        n.getBoundsInScreen(r);
        tapAt(r.centerX(), r.centerY());
    }

    /** What Android's own windows show that says exactly this, large or small letters alike. */
    static AccessibilityNodeInfo inShade(String words) {
        for (AccessibilityWindowInfo w : ui().getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || !SYSTEM.contentEquals(String.valueOf(root.getPackageName()))) continue;
            AccessibilityNodeInfo n = search(root, words);
            if (n != null) return n;
        }
        return null;
    }

    private static AccessibilityNodeInfo search(AccessibilityNodeInfo n, String words) {
        if (n == null) return null;
        if (n.isVisibleToUser() && (words.equalsIgnoreCase(String.valueOf(n.getText()))
                || words.equalsIgnoreCase(String.valueOf(n.getContentDescription())))) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo hit = search(n.getChild(i), words);
            if (hit != null) return hit;
        }
        return null;
    }

    static Rect picture() { return place(byId(R.id.capture_picture)); }

    static View lens(int i) { return ((android.view.ViewGroup) byId(R.id.capture_lens_row)).getChildAt(i); }
}
