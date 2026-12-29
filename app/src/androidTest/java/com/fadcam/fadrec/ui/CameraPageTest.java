package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.PageTouch.chip;
import static com.fadcam.fadrec.ui.PageTouch.chips;
import static com.fadcam.fadrec.ui.PageTouch.name;
import static com.fadcam.fadrec.ui.PageTouch.open;
import static com.fadcam.fadrec.ui.PageTouch.save;
import static com.fadcam.fadrec.ui.PageTouch.words;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.util.Log;
import android.view.TextureView;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.opengl.PhoneHold;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.capture.CameraPageFragment;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The camera page: by touch, every choice changes the picture on it, and the film made next is that picture. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class CameraPageTest extends CameraRoomCase {
    private static final String TAG = "CameraPage";
    private final List<String> wrong = new ArrayList<>();

    @After public void handBack() {
        PhoneHold.holdForTest(-1);
    }

    @Test public void a_everyChoiceIsSeen() {
        calm(true);
        room();
        page();
        rig.shot("page_1_open");
        for (int id : new int[]{R.id.camera_page_rate, R.id.camera_page_detail, R.id.camera_page_shape, R.id.camera_page_way,
                R.id.camera_page_zoom, R.id.camera_page_split, R.id.camera_page_type}) {
            open(id);
            assertTrue(name(id) + " has choices", chips().size() > 0);
            rig.shot("page_2_" + name(id));
        }
        open(R.id.camera_page_split);
        chip("2 GB");
        until("a new file every 2 GB", 3000, () -> prefs.isVideoSplittingEnabled() && prefs.getVideoSplitSizeMb() == 2048);
        chip("Never");
        until("and never", 3000, () -> !prefs.isVideoSplittingEnabled());
        open(R.id.camera_page_detail);
        chip("16 Mbps");
        until("detail is what the recorder writes", 3000, () -> prefs.getCurrentBitrate() == 16_000_000);
        chip("Auto");
        until("and auto", 3000, () -> prefs.getCurrentBitrate() != 16_000_000);
        shell("input keyevent 4");
        until("Back leaves", 6000, () -> !shown(byId(R.id.camera_page)));
        until("the room has its picture again", 20_000, CameraRoomCase::live);
    }

    /** Every shape that cuts shows what it cuts: the same film in the middle, and more of the room around it. */
    @Test public void a_whatIsCutIsSeen() {
        calm(true);
        room();
        page();
        open(R.id.camera_page_shape);
        for (String shape : words()) {
            chip(shape);
            sleep(1500);
            until(shape + " is live", 25_000, () -> live(R.id.camera_page_picture) && !shown(byId(R.id.camera_page_words)));
            sleep(2000);
            rig.shot("page_cut_" + shape.replace(':', '_').replace(' ', '_'));
            boolean cut = saysCut();
            assertEquals(shape + ": the cut parts are seen", cut, shown(byId(R.id.camera_page_veil)));
        }
        chip("9:16");
    }

    @Test public void b_whatIsShownIsSaved() throws Exception {
        calm(true);
        room();
        page();
        open(R.id.camera_page_shape);
        List<String> shapes = words();
        chip("9:16");
        for (String shape : shapes) {
            film("page_" + shape.replace(':', '_').replace(' ', '_'), R.id.camera_page_shape, shape, 0);
        }
        film("page_sideways", R.id.camera_page_way, "Sideways", 0);
        film("page_sideways_turned", R.id.camera_page_way, "Sideways", 90);
        film("page_upright", R.id.camera_page_way, "Upright", 0);
        film("page_zoom", R.id.camera_page_zoom, "2×", 0);
        assertTrue(wrong.toString(), wrong.isEmpty());
    }

    /** The very last: the Library lists the film while it is made, and then reads it with FFmpeg, which the x86 emulator cannot run. */
    @Test public void g_filmingOrBusy() throws Exception {
        calm(true);
        room();
        page();
        // Android itself takes the camera away and keeps it, as when another app has it.
        shell("cmd media.camera set-uid-state " + rig.app.getPackageName() + " idle");
        try {
            until("it says the camera is taken", 30_000, () -> said(R.string.camera_page_busy));
            rig.shot("page_3_busy");
            open(R.id.camera_page_shape);
            assertTrue("choices still work", chips().size() > 1);
        } finally {
            shell("cmd media.camera reset-uid-state " + rig.app.getPackageName());
        }
        until("the picture comes back by itself", 40_000, () -> !shown(byId(R.id.camera_page_words)) && live(R.id.camera_page_picture));
        open(R.id.camera_page_shape);
        chip("9:16");
        sleep(2500);
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(R.id.camera_page)));
        until("live", 20_000, CameraRoomCase::live);

        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        sleep(3000);
        show();
        until("it says a take is running", 10_000, () -> said(R.string.camera_page_take));
        rig.shot("page_4_filming");
        open(R.id.camera_page_shape);
        chip("3:4");
        sleep(1500);
        assertTrue("the take goes on", prefs.isRecordingInProgress());
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(R.id.camera_page)));
        sleep(1500);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(3000);
        File one = only();
        assertEquals("one film, still the shape it began with", "9:16", shape(PageTouch.aside(one)));
    }

    /** Without the camera permission it asks, and everything can still be set. */
    @Test public void d_notAllowed() throws Exception {
        java.lang.reflect.Field f = Class.forName("com.fadcam.ui.capture.FilmLook").getDeclaredField("deniedForTest");
        f.setAccessible(true);
        calm(true);
        room();
        f.set(null, true);
        try {
            show();
            until("it asks", 10_000, () -> said(R.string.camera_page_ask) && shown(byId(R.id.camera_page_allow)));
            rig.shot("page_5_not_allowed");
            open(R.id.camera_page_way);
            chip("Sideways");
            until("and can be set", 3000, () -> "landscape".equals(prefs.getVideoOrientation()));
            chip("Upright");
        } finally {
            f.set(null, false);
        }
    }

    @Test public void e_wideWindow() {
        calm(true);
        room();
        turn("lock 1");
        sleep(4000);
        page();
        View s = byId(R.id.livepage_stage), q = byId(R.id.camera_page_quality);
        assertTrue("side by side", HoverRig.place(s).right <= HoverRig.place(q).left);
        rig.shot("page_6_wide");
    }

    /** Last: the Library then reads the films with FFmpeg, which the x86 emulator cannot run. */
    @Test public void f_bothCameras() throws Exception {
        calm(true);
        room();
        page();
        tap(byId(R.id.capture_lens_both));
        until("both are chosen", 5000, () -> prefs.getCameraSelection().isDual());
        sleep(5000);
        open(R.id.camera_page_both);
        chip("Top left");
        until("the corner", 3000, () -> prefs.getDualCameraConfig().getPipPosition() == DualCameraConfig.PipPosition.TOP_LEFT);
        // The small picture's edges are set here, on our own page: no chip leads to the old two-camera page any more.
        boolean edge = prefs.getDualCameraConfig().isShowPipBorder(), round = prefs.getDualCameraConfig().isRoundPipCorners();
        chip("White edge");
        until("the white edge", 3000, () -> prefs.getDualCameraConfig().isShowPipBorder() != edge);
        chip("Round corners");
        until("the round corners", 3000, () -> prefs.getDualCameraConfig().isRoundPipCorners() != round);
        rig.shot("page_both_edges");
        chip("White edge");
        chip("Round corners");
        until("as they were", 3000, () -> prefs.getDualCameraConfig().isShowPipBorder() == edge
                && prefs.getDualCameraConfig().isRoundPipCorners() == round);
        film("page_both_one", R.id.camera_page_both, "One film", 0);

        open(R.id.camera_page_both);
        chip("Two files");
        until("two pictures", 25_000, () -> shown(byId(R.id.camera_page_second)) && live(R.id.camera_page_picture)
                && live(R.id.camera_page_second));
        sleep(2500);
        rig.shot("page_7_two_files");
        Bitmap a = picture(R.id.camera_page_picture), b = picture(R.id.camera_page_second);
        boolean mirrored = main(() -> byId(R.id.camera_page_second).getScaleX() < 0);
        if (mirrored) {
            Matrix m = new Matrix();
            m.setScale(-1, 1);
            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(R.id.camera_page)));
        sleep(3000);
        before = takes();
        record(BOTH_MS);
        assertEquals("two files", 2, fresh().size());
        Bitmap main = null, other = null;
        File film = null, webcam = null;
        for (File f : fresh()) {
            if (f.getName().contains("_webcam")) webcam = PageTouch.aside(f); else film = PageTouch.aside(f);
        }
        if (film != null) main = frame(film);
        if (webcam != null) other = frame(webcam);
        assertTrue("one file of each camera", main != null && other != null);
        save(rig.app.getFilesDir(), "page_two_1_shown", a);
        save(rig.app.getFilesDir(), "page_two_1_saved", main);
        save(rig.app.getFilesDir(), "page_two_2_shown", b);
        save(rig.app.getFilesDir(), "page_two_2_saved", other);
        same("two files, the first", main, a);
        same("two files, the second", other, b);
        assertTrue(wrong.toString(), wrong.isEmpty());
    }

    private static boolean saysCut() {
        return main(() -> {
            java.util.ArrayList<View> found = new java.util.ArrayList<>();
            byId(R.id.camera_page).findViewsWithText(found, "The faded parts are cut off", View.FIND_VIEWS_WITH_TEXT);
            for (View v : found) if (v.isShown()) return true;
            return false;
        });
    }

    // ── by touch ────────────────────────────────────────────────────────────

    private void show() {
        main(() -> {
            OverlayNavUtil.show(activity(), new CameraPageFragment(), "CameraPageFragment");
            return null;
        });
        until("the page", 8000, () -> shown(byId(R.id.camera_page_quality)));
        sleep(800);
    }

    private void page() {
        show();
        until("its picture is live", 25_000, () -> live(R.id.camera_page_picture) && !shown(byId(R.id.camera_page_words)));
        sleep(2000);
    }

    private boolean said(int words) {
        View v = byId(R.id.camera_page_words);
        if (!shown(v)) return false;
        java.util.ArrayList<View> found = new java.util.ArrayList<>();
        v.findViewsWithText(found, rig.app.getString(words), View.FIND_VIEWS_WITH_TEXT);
        return !found.isEmpty();
    }

    // ── shown and saved ─────────────────────────────────────────────────────

    /** Pick it on the page, look, leave, film, compare, come back. */
    private void film(String what, int setting, String choice, int hold) throws Exception {
        PhoneHold.holdForTest(hold);
        open(setting);
        chip(choice);
        sleep(1500);
        until(what + " is live", 25_000, () -> live(R.id.camera_page_picture) && !shown(byId(R.id.camera_page_words)));
        sleep(2500);
        rig.shot(what);
        Bitmap seen = picture(R.id.camera_page_picture);
        if (hold != 0) seen = turned(seen, -hold);      // level, as the person holding the phone sees it
        if (setting == R.id.camera_page_way) {
            assertEquals(what + ": told to turn the phone", "Sideways".equals(choice) && hold == 0, shown(byId(R.id.camera_page_hint)));
        }
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(R.id.camera_page)));
        until("its picture", 25_000, CameraRoomCase::live);
        before = takes();
        record(setting == R.id.camera_page_both ? BOTH_MS : 12_000L);
        Bitmap saved = frame(PageTouch.aside(only()));
        save(rig.app.getFilesDir(), what + "_shown", seen);
        save(rig.app.getFilesDir(), what + "_saved", saved);
        if (PageTouch.green(rig.app.getFilesDir(), saved, what)) wrong.add(what + ": a broken picture in the film");
        same(what, saved, seen);
        page();
    }

    private void record() {
        record(12_000L);
    }

    private void record(long ms) {
        sleep(1500);
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress());
        sleep(ms);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(4000);
    }

    private File only() {
        assertEquals("one film", 1, fresh().size());
        return fresh().iterator().next();
    }

    /** With two cameras the emulator hands out few pictures a second, and its light settles picture by picture. */
    private static final long BOTH_MS = 40_000L;

    /** How bright the film is as it goes on: tells light that settles from a picture that is filmed too bright. */
    private static String light(MediaMetadataRetriever r) {
        StringBuilder s = new StringBuilder("pictures " + (Build.VERSION.SDK_INT < Build.VERSION_CODES.P ? "?"
                : r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)) + ", light");
        for (int i = 0; i <= 5; i++) {
            Bitmap b = r.getFrameAtTime(at(r) * i / 5, MediaMetadataRetriever.OPTION_CLOSEST);
            if (b == null) continue;
            long sum = 0;
            for (int n = 0; n < 1024; n++) sum += b.getPixel((n % 32) * b.getWidth() / 32, (n / 32) * b.getHeight() / 32) >> 8 & 255;
            s.append(' ').append(sum / 1024);
        }
        return s.toString();
    }

    /** A second before the end. */
    private static long at(MediaMetadataRetriever r) {
        String ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
        return ms == null ? 6_000_000L : Math.max(6000L, Long.parseLong(ms) - 1000L) * 1000L;
    }

    private static Bitmap frame(File f) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(f.getAbsolutePath());
        Log.i(TAG, f.getName() + " lasts " + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) + " ms, " + light(r));
        Bitmap b = r.getFrameAtTime(at(r), MediaMetadataRetriever.OPTION_CLOSEST);     // the light has settled by then
        Log.i(TAG, f.getName() + " " + b.getWidth() + "x" + b.getHeight() + " at "
                + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE));
        r.release();
        return b;
    }

    private static String shape(File f) throws Exception {
        Bitmap b = frame(f);
        return Math.abs(b.getWidth() * 16f / b.getHeight() - 9f) < 0.1f ? "9:16" : b.getWidth() + "x" + b.getHeight();
    }

    private static Bitmap picture(int id) {
        return main(() -> {
            View v = byId(id);
            Bitmap all = ((TextureView) v).getBitmap();
            View film = byId(R.id.camera_page_film);
            if (id != R.id.camera_page_picture || film.getWidth() >= v.getWidth() && film.getHeight() >= v.getHeight()) return all;
            // The picture shows all the camera sees; the film is the middle of it.
            return Bitmap.createBitmap(all, film.getLeft() - v.getLeft(), film.getTop() - v.getTop(), film.getWidth(), film.getHeight());
        });
    }

    private static boolean live(int id) {
        Bitmap b = main(() -> {
            View v = byId(id);
            return v == null ? null : ((TextureView) v).getBitmap(32, 32);
        });
        if (b == null) return false;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < 1024; i++) seen.add(b.getPixel(i % 32, i / 32));
        return seen.size() > 4;
    }

    /** The film's picture stands whole in the middle of the page's; the rest there is black. */
    private void same(String what, Bitmap saved, Bitmap seen) {
        float d = fit(saved, seen);
        Log.i(TAG, what + ": film " + saved.getWidth() + "x" + saved.getHeight() + " in " + seen.getWidth() + "x" + seen.getHeight()
                + " differs by " + d);
        if (d > FilmTruthTest.LIKE) wrong.add(what + " differs by " + d);
        float k = Math.min(seen.getWidth() / (float) saved.getWidth(), seen.getHeight() / (float) saved.getHeight());
        int x = Math.round((seen.getWidth() - saved.getWidth() * k) / 2), y = Math.round((seen.getHeight() - saved.getHeight() * k) / 2);
        if (x > 3 || y > 3) wrong.add(what + ": the page's picture has not the film's shape");
    }

    static Bitmap turned(Bitmap b, int by) {
        Matrix m = new Matrix();
        m.postRotate(by);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    private static float fit(Bitmap saved, Bitmap seen) {
        float k = Math.min(seen.getWidth() / (float) saved.getWidth(), seen.getHeight() / (float) saved.getHeight());
        int w = Math.min(seen.getWidth(), Math.round(saved.getWidth() * k)), h = Math.min(seen.getHeight(), Math.round(saved.getHeight() * k));
        return FilmTruthTest.apart(saved, Bitmap.createBitmap(seen, (seen.getWidth() - w) / 2, (seen.getHeight() - h) / 2, w, h));
    }
}
