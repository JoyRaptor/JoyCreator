package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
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
import static org.junit.Assert.assertEquals;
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

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.capture.CaptureChoice;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Capture's picture filling the screen, by touch: in and out, a whole take, every tool, and lying on its side. */
@RunWith(AndroidJUnit4.class)
public class FullCameraTest {
    private static final int[] TOOLS = {R.id.capture_full_tap_focus, R.id.capture_full_hold_focus, R.id.capture_full_hold_light};
    private static final int[] ROW = {R.id.capture_shot, R.id.capture_torch, R.id.capture_record, R.id.capture_flip};
    private static final int[] CORNERS = {R.id.capture_full_leave, R.id.capture_eye, R.id.capture_prompter_toggle};

    private HoverRig rig;
    private SharedPreferencesManager prefs;
    private Set<File> before;

    @Before public void ready() {
        assumeTrue(Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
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
    private void plain() {
        prefs.sharedPreferences.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true)
                .putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).putString("capture_ui_mode", "camera")
                .putString(Constants.PREF_CAMERA_SELECTION, CameraType.BACK.toString())
                .putInt("capture_ui_full_hints_shown", 0).commit();
        prefs.setPreviewEnabled(true);
        prefs.setFullscreenTapToFocusEnabled(true);
        prefs.setSavedAeLock(false);
        prefs.setSavedAfMode(android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        prefs.setSavedExposureCompensation(0);
        prefs.setFrontVideoMirrorEnabled(false);
        prefs.setSpecificZoomRatio(CameraType.BACK, 1f);
        prefs.setSpecificZoomRatio(CameraType.FRONT, 1f);
    }

    private static void picker(boolean on) {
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
        prefs.setRecordingInProgress(false);
        plain();
        picker(true);
        sleep(2000);
        for (File f : fresh()) f.delete();      // only what this test filmed
    }

    @Test public void inAndOut() {
        room();
        Rect roomPicture = place(byId(R.id.capture_picture)), roomRow = place(byId(R.id.capture_record));
        Rect dock = place(byId(R.id.nav_container));
        rig.shot("full_0_the_room");
        fill();
        rig.shot("full_1_just_in");
        Bitmap all = screen();
        assertEquals("the picture reaches every edge", new Rect(0, 0, all.getWidth(), all.getHeight()),
                place(byId(R.id.capture_picture)));
        assertFalse("the dock is out of the way", Rect.intersects(place(byId(R.id.nav_container)),
                place(byId(R.id.capture_picture))));
        apart(ROW, TOOLS, CORNERS);

        until("the buttons go by themselves", 12_000, () -> !shown(byId(R.id.capture_full_bar)));
        sleep(500);
        rig.shot("full_2_quiet");
        quickTap(all.getWidth() / 2f, all.getHeight() * 0.9f);
        until("a tap brings them back", 3000, () -> shown(byId(R.id.capture_full_bar)));
        calm(true);

        shell("input keyevent 4");
        until("Back goes to the room, not the lobby", 5000, () -> shown(byId(R.id.capture_top)));
        sleep(1500);
        assertEquals("the picture is where it was", roomPicture, place(byId(R.id.capture_picture)));
        assertEquals("the record button is where it was", roomRow, place(byId(R.id.capture_record)));
        assertEquals("the dock is where it was", dock, place(byId(R.id.nav_container)));
        rig.shot("full_3_the_room_again");

        fill();
        Rect p = place(byId(R.id.capture_picture));
        for (int i = 0; i < 3 && !shown(byId(R.id.capture_top)); i++) {      // a stalled emulator reads two slow taps
            doubleTap(p.exactCenterX(), p.height() * 0.4f);
            sleep(1000);
        }
        until("a double tap leaves too", 5000, () -> shown(byId(R.id.capture_top)));
        fill();
        press(R.id.capture_full_leave);
        until("and so does its button", 5000, () -> shown(byId(R.id.capture_top)));
    }

    /** What the old view could not do: a whole take without leaving. */
    @Test public void aWholeTake() throws Exception {
        calm(true);
        room();
        fill();
        press(R.id.capture_record);
        until("one touch starts it", 20_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        sleep(3000);
        awake();
        rig.shot("full_4_filming");
        apart(new int[]{R.id.capture_shot, R.id.capture_torch, R.id.capture_record, R.id.capture_pause, R.id.capture_flip},
                TOOLS, CORNERS);
        Rect all = place(byId(R.id.capture_picture));
        quickTap(all.width() / 2f, all.height() * 0.05f);
        until("a tap at the edge sends the buttons away", 5000, () -> !shown(byId(R.id.capture_full_bar)));
        calm(false);
        assertTrue("the time stays", shown(byId(R.id.capture_time_pill)));
        assertTrue("the red line stays", shown(byId(R.id.capture_rec_line)));
        rig.shot("full_5_filming_quiet");
        press(R.id.capture_pause);
        until("paused", 8000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        sleep(6000);
        assertTrue("paused, the buttons stay", shown(byId(R.id.capture_full_bar)));
        rig.shot("full_6_paused");
        calm(true);
        press(R.id.capture_pause);
        until("going again", 8000, () -> said(R.id.capture_pause, R.string.capture_ui_pause));
        sleep(3000);
        turn("lock 1");
        sleep(3000);
        until("turned mid-take it is still full", 8000, () -> shown(byId(R.id.capture_full_leave)));
        until("and still filming, with the time on it", 8000,
                () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        until("and the picture goes on", 20_000, FullCameraTest::live);
        awake();
        rig.shot("full_13_filming_sideways");
        turn("lock 0");
        sleep(3000);
        until("and back", 8000, () -> shown(byId(R.id.capture_full_leave)) && prefs.isRecordingInProgress());
        press(R.id.capture_record);
        until("one touch stops it", 20_000, () -> !shown(byId(R.id.capture_time_pill)));
        assertTrue("still full screen", shown(byId(R.id.capture_full_leave)));
        until("the take is there, with pictures in it", 20_000, () -> pictures() > 5);      // the emulator films about one a second
    }

    @Test public void everyTool() {
        calm(true);
        room();
        fill();
        flips(R.id.capture_full_tap_focus, () -> prefs.isFullscreenTapToFocusEnabled());
        flips(R.id.capture_full_hold_focus, () -> prefs.getSavedAfMode() == 0);
        flips(R.id.capture_full_hold_light, () -> prefs.isAeLockedSaved());
        assertFalse("no mirror for the back camera", shown(byId(R.id.capture_full_mirror)));

        Rect p = place(byId(R.id.capture_picture));
        drag(p.width() * 0.5f, p.height() * 0.55f, p.width() * 0.5f, p.height() * 0.30f);
        until("a slide up brightens and says so", 4000, () -> prefs.getSavedExposureCompensation() > 0
                && shown(byId(R.id.capture_full_light)));
        pinchOut(p.width() * 0.5f, p.height() * 0.4f);
        until("a pinch zooms and says so", 4000, () -> prefs.getSpecificZoomRatio(CameraType.BACK) > 1.1f
                && shown(byId(R.id.capture_full_zoom)));
        rig.shot("full_7_zoomed_and_brighter");
        apart(new int[]{R.id.capture_full_zoom, R.id.capture_full_light}, ROW, TOOLS);
        press(R.id.capture_full_zoom);
        until("one touch puts the zoom back", 3000, () -> prefs.getSpecificZoomRatio(CameraType.BACK) == 1f
                && !shown(byId(R.id.capture_full_zoom)));
        press(R.id.capture_full_light);
        until("one touch puts the light back", 3000, () -> prefs.getSavedExposureCompensation() == 0
                && !shown(byId(R.id.capture_full_light)));

        calm(false);
        drag(p.width() * 0.5f, p.height() * 0.4f, p.width() * 0.5f, p.height() * 0.4f, 900);
        until("holding hides the picture", 4000, () -> !prefs.isPreviewEnabled() && shown(byId(R.id.capture_sleep)));
        sleep(6000);
        assertTrue("the buttons stay with it hidden", shown(byId(R.id.capture_full_bar)));
        rig.shot("full_8_asleep");
        calm(true);
        clearWords();
        press(R.id.capture_eye);
        until("the eye brings it back", 6000, () -> prefs.isPreviewEnabled() && !shown(byId(R.id.capture_sleep)));

        press(R.id.capture_flip);
        until("the front camera", 10_000, () -> prefs.getCameraSelection() == CameraType.FRONT);
        sleep(2500);
        awake();
        until("has a mirror", 4000, () -> shown(byId(R.id.capture_full_mirror)));
        rig.shot("full_9_front");
        flips(R.id.capture_full_mirror, () -> prefs.isFrontVideoMirrorEnabled());
    }

    @Test public void onItsSide() {
        calm(true);
        turn("lock 1");
        sleep(2500);
        room();
        fill();
        sleep(1000);
        awake();
        rig.shot("full_10_sideways");
        Bitmap all = screen();
        assertTrue("on its side", all.getWidth() > all.getHeight());
        assertEquals("the picture reaches every edge", new Rect(0, 0, all.getWidth(), all.getHeight()),
                place(byId(R.id.capture_picture)));
        apart(ROW, TOOLS, CORNERS);
        press(R.id.capture_eye);
        sleep(2500);
        rig.shot("full_12_sideways_asleep");
        clearWords();
        press(R.id.capture_eye);
        turn("lock 0");
        sleep(3000);
        until("turned upright it is still full", 5000, () -> shown(byId(R.id.capture_full_leave)));
        until("and the picture is live again", 20_000, FullCameraTest::live);
        apart(ROW, TOOLS, CORNERS);
        rig.shot("full_11_turned_upright");
        shell("input keyevent 4");
        until("and Back finds the room whole", 5000, () -> shown(byId(R.id.capture_top)) && whole(byId(R.id.capture_record)));
    }

    /** Pictures of FadCam's view, for the side by side. It opens from the Classic Capture screen only. */
    @Test public void theOldOne() {
        rig.app.startActivity(new Intent(rig.app, com.fadcam.ui.FullscreenPreviewActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        until("it opens", 20_000, () -> byId(R.id.bottomDock) != null);
        sleep(2500);
        rig.shot("full_old");
        shell("input keyevent 4");
        sleep(500);
        shell("input keyevent 4");
        sleep(1000);
    }

    /** Pictures of the recorder settings pages as they are, for the side by side. */
    @Test public void theSettingsPages() {
        room();
        MainActivity a = main(FullCameraTest::activity);
        androidx.fragment.app.Fragment[] pages = {new com.fadcam.ui.VideoSettingsFragment(),
                new com.fadcam.ui.AudioSettingsFragment()};
        String[] names = {"video", "audio"};
        for (int i = 0; i < pages.length; i++) {
            int n = i;
            main(() -> {
                com.fadcam.ui.OverlayNavUtil.show(a, pages[n], names[n]);
                return null;
            });
            sleep(2500);
            rig.shot("settings_now_" + names[i]);
            shell("input keyevent 4");
            sleep(1500);
        }
    }

    private static MainActivity activity() {
        Context c = byId(R.id.nav_container).getContext();
        while (!(c instanceof MainActivity)) c = ((ContextWrapper) c).getBaseContext();
        return (MainActivity) c;
    }

    // ---- helpers

    private void room() {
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

    private void fill() {
        Rect p = place(byId(R.id.capture_picture));
        for (int i = 0; i < 3 && !shown(byId(R.id.capture_full_bar)); i++) {      // a stalled emulator reads two slow taps
            doubleTap(p.exactCenterX(), p.top + p.height() * 0.4f);
            sleep(1000);
        }
        until("a double tap fills the screen", 5000, () -> shown(byId(R.id.capture_full_bar)) && !shown(byId(R.id.capture_top)));
        sleep(1200);
        awake();
    }

    private static void doubleTap(float x, float y) {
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

    private static void pinchOut(float x, float y) {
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

    private static void two(long down, int action, int n, float x, float y, float apart) {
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
    private void awake() {
        if (!shown(byId(R.id.capture_full_bar))) {
            Rect p = place(byId(R.id.capture_picture));
            quickTap(p.width() / 2f, p.height() * 0.05f);
        }
        until("the buttons are there", 3000, () -> shown(byId(R.id.capture_full_bar)));
    }

    /** One touch on a button that may be fading away just as the finger comes. */
    private void press(int id) {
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
    private static void calm(boolean on) {
        shell(on ? "settings put secure accessibility_interactive_ui_timeout_ms 30000"
                : "settings delete secure accessibility_interactive_ui_timeout_ms");
        sleep(700);
    }

    /** Android 11 has the older name for it. */
    private static void turn(String how) {
        shell("wm user-rotation " + how);
        shell("wm set-user-rotation " + how);
    }

    /** More than one colour in the camera picture. */
    private static boolean live() {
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
    private void clearWords() {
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

    private void flips(int tool, HoverRig.Is on) {
        for (int i = 0; i < 2; i++) {
            boolean was;
            try { was = on.ok(); } catch (Exception e) { throw new AssertionError(e); }
            press(tool);
            until(name(byId(tool)) + " changes with one touch and shows it", 4000,
                    () -> on.ok() != was && byId(tool).isSelected() != was);
        }
    }

    private boolean said(int id, int words) {
        View v = byId(id);
        return shown(v) && rig.app.getString(words).contentEquals(String.valueOf(v.getContentDescription()));
    }

    /** All there, none cut off, none on another. */
    private void apart(int[]... groups) {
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

    private int pictures() throws Exception {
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

    private Set<File> fresh() {
        Set<File> now = takes();
        now.removeAll(before);
        return now;
    }

    private Set<File> takes() {
        Set<File> out = new HashSet<>();
        walk(rig.app.getExternalFilesDir(null), out);
        walk(rig.app.getFilesDir(), out);
        return out;
    }

    private static void walk(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".mp4")) out.add(f);
        }
    }
}
