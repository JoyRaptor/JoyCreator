package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.name;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.quickTap;
import static com.fadcam.fadrec.ui.HoverRig.screen;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.HoverRig.whole;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.dualcam.service.DualCameraRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.capture.CaptureChoice;

import org.junit.After;
import org.junit.Before;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Capture's camera on the cloud emulator: a clean start, the fingers, and a tidy end. */
abstract class CameraRoomCase {
    static final int[] TOOLS = {R.id.capture_full_tap_focus, R.id.capture_full_hold_focus, R.id.capture_full_hold_light};
    static final int[] ROW = {R.id.capture_shot, R.id.capture_torch, R.id.capture_record, R.id.capture_flip};
    static final int[] CORNERS = {R.id.capture_full_leave, R.id.capture_eye, R.id.capture_prompter_toggle};

    HoverRig rig;
    SharedPreferencesManager prefs;
    Set<File> before;

    @Before public void ready() {
        assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        rig = new HoverRig();
        prefs = SharedPreferencesManager.getInstance(rig.app);
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO"}) {
            HoverRig.ui().grantRuntimePermission(rig.app.getPackageName(), "android.permission." + p);
        }
        CaptureChoice.setClassic(rig.app, false);
        plain();
        picker(false);
        before = takes();
    }

    /** Everything these buttons save, as on a new phone. */
    void plain() {
        prefs.sharedPreferences.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true)
                .putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).putString("capture_ui_mode", "camera")
                .putString(Constants.PREF_CAMERA_SELECTION, CameraType.BACK.toString())
                .putInt("capture_ui_full_hints_shown", 0).commit();
        prefs.saveDualCameraConfig(DualCameraConfig.defaultConfig());
        prefs.setDualTwoFiles(false);
        prefs.setPreviewEnabled(true);
        prefs.setFullscreenTapToFocusEnabled(true);
        prefs.setSavedAeLock(false);
        prefs.setSavedAfMode(android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        prefs.setSavedExposureCompensation(0);
        prefs.setFrontVideoMirrorEnabled(false);
        prefs.setSpecificZoomRatio(CameraType.BACK, 1f);
        prefs.setSpecificZoomRatio(CameraType.FRONT, 1f);
    }

    static void picker(boolean on) {
        for (String p : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            shell("pm " + (on ? "enable" : "disable-user") + " --user 0 " + p);
        }
        sleep(1000);
    }

    @After public void back() {
        if (rig == null) return;
        turn("free");
        calm(false);
        rig.app.stopService(new Intent(rig.app, RecordingService.class));
        rig.app.stopService(new Intent(rig.app, DualCameraRecordingService.class));
        prefs.setRecordingInProgress(false);
        plain();
        picker(true);
        sleep(2000);
        for (File f : fresh()) f.delete();      // only what this test filmed
    }

    static MainActivity activity() {
        Context c = byId(R.id.nav_container).getContext();
        while (!(c instanceof MainActivity)) c = ((ContextWrapper) c).getBaseContext();
        return (MainActivity) c;
    }


    void room() {
        rig.app.startActivity(new Intent(rig.app, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        until("the app opens", 30_000, () -> byId(R.id.nav_container) != null && byId(R.id.nav_container).hasWindowFocus());
        sleep(3000);
        main(() -> {
            activity().switchFragment(0, false);
            return null;
        });
        until("the Capture room", 15_000, () -> shown(byId(R.id.capture_record)));
        sleep(5000);        // the picture starts
    }

    void fill() {
        Rect p = place(byId(R.id.capture_picture));
        for (int i = 0; i < 3 && !shown(byId(R.id.capture_full_bar)); i++) {      // a stalled emulator reads two slow taps
            doubleTap(p.exactCenterX(), p.top + p.height() * 0.4f);
            sleep(1000);
        }
        until("a double tap fills the screen", 5000, () -> shown(byId(R.id.capture_full_bar)) && !shown(byId(R.id.capture_top)));
        sleep(1200);
        awake();
    }

    static void doubleTap(float x, float y) {
        long t = SystemClock.uptimeMillis();
        for (int i = 0; i < 4; i++) {
            long down = t + (i / 2) * 120;
            MotionEvent e = MotionEvent.obtain(down, down + (i % 2) * 40,
                    i % 2 == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            HoverRig.ui().injectInputEvent(e, false);
            e.recycle();
        }
        main(() -> null);
        sleep(700);
    }

    static void pinchOut(float x, float y) {
        long t = SystemClock.uptimeMillis();
        two(t, MotionEvent.ACTION_DOWN, 1, x, y, 100);
        two(t, MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, 2, x, y, 100);
        for (int i = 1; i <= 20; i++) {
            two(t, MotionEvent.ACTION_MOVE, 2, x, y, 100 + i * 10);
            sleep(16);
        }
        two(t, MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, 2, x, y, 300);
        two(t, MotionEvent.ACTION_UP, 1, x, y, 300);
        sleep(500);
    }

    static void two(long down, int action, int n, float x, float y, float apart) {
        MotionEvent.PointerProperties[] p = new MotionEvent.PointerProperties[n];
        MotionEvent.PointerCoords[] c = new MotionEvent.PointerCoords[n];
        for (int i = 0; i < n; i++) {
            p[i] = new MotionEvent.PointerProperties();
            p[i].id = i;
            p[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            c[i] = new MotionEvent.PointerCoords();
            c[i].x = x + (i == 0 ? -apart : apart);
            c[i].y = y;
            c[i].pressure = 1;
            c[i].size = 1;
        }
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, n, p, c, 0, 0, 1, 1, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0);
        HoverRig.ui().injectInputEvent(e, true);
        e.recycle();
    }

    /** The buttons, fresh: a tap where they stand when they are away; nothing when they are there. */
    void awake() {
        if (!shown(byId(R.id.capture_full_bar))) {
            Rect p = place(byId(R.id.capture_picture));
            quickTap(p.width() / 2f, p.height() * 0.05f);
        }
        until("the buttons are there", 3000, () -> shown(byId(R.id.capture_full_bar)));
    }

    /** One touch on a button that may be fading away just as the finger comes. */
    void press(int id) {
        for (int i = 0; ; i++) {
            awake();
            try {
                tap(byId(id));
                return;
            } catch (AssertionError gone) {
                if (i == 2) throw gone;
            }
        }
    }

    /** The phone's own "time to take action": the buttons then wait 30 seconds, so a slow emulator does not race them. */
    static void calm(boolean on) {
        shell(on ? "settings put secure accessibility_interactive_ui_timeout_ms 30000"
                : "settings delete secure accessibility_interactive_ui_timeout_ms");
        sleep(700);
    }

    /** Android 11 has the older name for it. */
    static void turn(String how) {
        shell("wm user-rotation " + how);
        shell("wm set-user-rotation " + how);
    }

    /** More than one colour in the camera picture. */
    static boolean live() {
        Bitmap b = main(() -> {
            View v = byId(R.id.capture_texture);
            return v == null ? null : ((android.view.TextureView) v).getBitmap(32, 32);
        });
        if (b == null) return false;
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 1024; i++) seen.add(b.getPixel(i % 32, i / 32));
        return seen.size() > 4;
    }

    /** "Picture hidden" is read on the black, not behind a button. */
    void clearWords() {
        Rect words = main(() -> {
            android.widget.TextView t = (android.widget.TextView) byId(R.id.capture_sleep_words);
            int[] at = new int[2];
            t.getLocationOnScreen(at);
            int half = (int) (t.getLayout().getLineWidth(0) / 2), mid = at[0] + t.getWidth() / 2;
            return new Rect(mid - half, at[1], mid + half, at[1] + t.getHeight());
        });
        for (int[] g : new int[][]{ROW, TOOLS, CORNERS}) {
            for (int id : g) assertFalse(name(byId(id)) + " lies on the words", Rect.intersects(words, place(byId(id))));
        }
    }

    void flips(int tool, HoverRig.Is on) {
        for (int i = 0; i < 2; i++) {
            boolean was;
            try { was = on.ok(); } catch (Exception e) { throw new AssertionError(e); }
            press(tool);
            until(name(byId(tool)) + " changes with one touch and shows it", 4000,
                    () -> on.ok() != was && byId(tool).isSelected() != was);
        }
    }

    boolean said(int id, int words) {
        View v = byId(id);
        return shown(v) && rig.app.getString(words).contentEquals(String.valueOf(v.getContentDescription()));
    }

    /** All there, none cut off, none on another. */
    void apart(int[]... groups) {
        awake();
        List<Rect> seen = new ArrayList<>();
        for (int[] g : groups) {
            for (int id : g) {
                View v = byId(id);
                assertNotNull(v);
                assertTrue(name(v) + " is cut off or missing", whole(v));
                Rect r = place(v);
                r.inset(1, 1);
                for (Rect o : seen) assertFalse(name(v) + " lies on another button", Rect.intersects(o, r));
                seen.add(r);
            }
        }
    }

    int pictures() throws Exception {
        for (File f : fresh()) {
            MediaExtractor x = new MediaExtractor();
            try {
                x.setDataSource(f.getAbsolutePath());
                for (int i = 0; i < x.getTrackCount(); i++) {
                    if (!String.valueOf(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME)).startsWith("video")) continue;
                    x.selectTrack(i);
                    int n = 0;
                    while (x.getSampleTime() >= 0) {
                        n++;
                        if (!x.advance()) break;
                    }
                    return n;
                }
            } finally {
                x.release();
            }
        }
        return 0;
    }

    Set<File> fresh() {
        Set<File> now = takes();
        now.removeAll(before);
        return now;
    }

    Set<File> takes() {
        Set<File> out = new HashSet<>();
        walk(rig.app.getExternalFilesDir(null), out);
        walk(rig.app.getFilesDir(), out);
        return out;
    }

    static void walk(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".mp4")) out.add(f);
        }
    }
}
