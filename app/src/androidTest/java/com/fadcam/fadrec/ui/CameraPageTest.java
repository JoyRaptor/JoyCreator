package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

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
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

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

    @Test public void c_filmingOrBusy() throws Exception {
        calm(true);
        room();
        page();
        AtomicReference<CameraDevice> mine = new AtomicReference<>();
        HandlerThread t = new HandlerThread("another app");
        t.start();
        grab(mine, new Handler(t.getLooper()));
        until("it says the camera is taken", 20_000, () -> said(R.string.camera_page_busy));
        rig.shot("page_3_busy");
        open(R.id.camera_page_shape);
        assertTrue("choices still work", chips().size() > 1);
        if (mine.get() != null) mine.get().close();
        until("the picture comes back by itself", 40_000, () -> !shown(byId(R.id.camera_page_words)) && live(R.id.camera_page_picture));
        t.quitSafely();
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
        chip("1:1");
        sleep(1500);
        assertTrue("the take goes on", prefs.isRecordingInProgress());
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(R.id.camera_page)));
        sleep(1500);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(3000);
        assertEquals("one film, still upright", "9:16", shape(only()));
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
        before = takes();
        record();
        List<Bitmap> films = new ArrayList<>();
        for (File f : fresh()) films.add(frame(f));
        assertEquals("two files", 2, films.size());
        // Which file is which: the pairing that fits.
        float one = fit(films.get(0), a) + fit(films.get(1), b), two = fit(films.get(1), a) + fit(films.get(0), b);
        Bitmap main = one <= two ? films.get(0) : films.get(1), other = one <= two ? films.get(1) : films.get(0);
        save("page_two_1_shown", a);
        save("page_two_1_saved", main);
        save("page_two_2_shown", b);
        save("page_two_2_saved", other);
        same("two files, the first", main, a);
        same("two files, the second", other, b);
        assertTrue(wrong.toString(), wrong.isEmpty());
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

    private void open(int id) {
        View v = byId(id);
        if (main(v::isSelected)) return;
        main(() -> v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true));
        sleep(400);
        tap(v);
        until(name(id) + " opens", 4000, v::isSelected);
        sleep(500);
    }

    /** The choices now laid out. */
    private static List<TextView> chips() {
        return main(() -> {
            List<TextView> out = new ArrayList<>();
            gather(byId(R.id.camera_page), out);
            return out;
        });
    }

    private static void gather(View v, List<TextView> out) {
        if (!(v instanceof ViewGroup) || !v.isShown()) return;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            if (g instanceof com.google.android.material.chip.ChipGroup) out.add((TextView) g.getChildAt(i));
            else gather(g.getChildAt(i), out);
        }
    }

    private static List<String> words() {
        List<String> out = new ArrayList<>();
        for (TextView t : chips()) out.add(t.getText().toString());
        return out;
    }

    private void chip(String word) {
        for (TextView t : chips()) {
            if (!word.contentEquals(t.getText())) continue;
            main(() -> t.requestRectangleOnScreen(new android.graphics.Rect(0, 0, t.getWidth(), t.getHeight()), true));
            sleep(300);
            tap(t);
            sleep(500);
            return;
        }
        throw new AssertionError("no choice " + word + " in " + words());
    }

    private boolean said(int words) {
        View v = byId(R.id.camera_page_words);
        return shown(v) && HoverRig.words(v).contains(rig.app.getString(words));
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
        if (setting == R.id.camera_page_way) {
            assertEquals(what + ": told to turn the phone", "Sideways".equals(choice) && hold == 0, shown(byId(R.id.camera_page_hint)));
        }
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(R.id.camera_page)));
        until("its picture", 25_000, CameraRoomCase::live);
        before = takes();
        record();
        File f = only();
        Bitmap saved = frame(f);
        save(what + "_shown", seen);
        save(what + "_saved", saved);
        same(what, saved, seen);
        page();
    }

    private void record() {
        sleep(1500);
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress());
        sleep(12_000);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(4000);
    }

    private File only() {
        assertEquals("one film", 1, fresh().size());
        return fresh().iterator().next();
    }

    private static Bitmap frame(File f) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(f.getAbsolutePath());
        Bitmap b = r.getFrameAtTime();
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
        return main(() -> ((TextureView) byId(id)).getBitmap());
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
        if (x > 12 && !black(seen, x / 2, seen.getHeight() / 2) || y > 12 && !black(seen, seen.getWidth() / 2, y / 2)) {
            wrong.add(what + ": the page shows more than the film keeps");
        }
    }

    private static boolean black(Bitmap b, int x, int y) {
        int c = b.getPixel(x, y);
        return (c >> 16 & 255) + (c >> 8 & 255) + (c & 255) < 40;
    }

    private static float fit(Bitmap saved, Bitmap seen) {
        float k = Math.min(seen.getWidth() / (float) saved.getWidth(), seen.getHeight() / (float) saved.getHeight());
        int w = Math.min(seen.getWidth(), Math.round(saved.getWidth() * k)), h = Math.min(seen.getHeight(), Math.round(saved.getHeight() * k));
        return FilmTruthTest.apart(saved, Bitmap.createBitmap(seen, (seen.getWidth() - w) / 2, (seen.getHeight() - h) / 2, w, h));
    }

    private void save(String name, Bitmap b) throws Exception {
        File dir = new File(rig.app.getFilesDir(), "avatar-emu/hover");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    private static String name(int id) {
        return HoverRig.ins().getTargetContext().getResources().getResourceEntryName(id);
    }

    /** Takes the back camera as another app would. */
    @SuppressLint("MissingPermission")
    private void grab(AtomicReference<CameraDevice> to, Handler h) throws Exception {
        CameraManager m = rig.app.getSystemService(CameraManager.class);
        m.openCamera("0", new CameraDevice.StateCallback() {
            @Override public void onOpened(CameraDevice d) { to.set(d); }
            @Override public void onDisconnected(CameraDevice d) { d.close(); }
            @Override public void onError(CameraDevice d, int e) { d.close(); }
        }, h);
    }
}
