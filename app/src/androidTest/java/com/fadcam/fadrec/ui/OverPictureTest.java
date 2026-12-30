package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.gadgets.GadgetPrefs;
import com.fadcam.gadgets.GadgetSample;
import com.fadcam.ui.OverlayNavUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import cc.joycreator.over.OverPicturePage;

/** "Over the picture": its page, and the way to it from the camera picture, before a take and during one. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class OverPictureTest extends CameraRoomCase {

    private static final int[] ROWS = {R.id.over_page_sound, R.id.over_page_compass, R.id.over_page_level, R.id.over_page_metal};

    /**
     * This emulator translates the app's ARM code and dies on FFmpeg's first command (run 51788837623, 4 of 4). Coming back to the
     * app in a take, the lobby's Library measures the films with it; that slow pass gives way while another load waits, so one
     * waits here for good.
     */
    @Before public void noFfmpeg() throws Exception {
        String libs = rig.app.getApplicationInfo().nativeLibraryDir;
        if (held || !libs.contains("arm") || !android.os.Build.SUPPORTED_ABIS[0].startsWith("x86")) return;
        Field waiting = Class.forName("com.fadcam.ui.library.LibrarySource").getDeclaredField("WAITING");
        waiting.setAccessible(true);
        ((java.util.concurrent.atomic.AtomicInteger) waiting.get(null)).incrementAndGet();
        held = true;
    }

    private static boolean held;

    @Before public void none() {
        for (String g : GadgetPrefs.ALL) GadgetPrefs.setOn(rig.app, g, false);
    }

    @After public void leave() throws Exception {
        if (rig == null) return;
        none();
        lacks(null);
        turn("free");
        shell("settings put system font_scale 1.0");
        sleep(1500);
    }

    /** Each tick puts its own on the picture and changes no other; the whole film and the closer look both show it. */
    @Test public void a_eachTick() throws Exception {
        calm(true);
        room();
        page();
        live_();
        rig.shot("over_1_none");
        int bare = marks();
        for (int i = 0; i < ROWS.length; i++) {
            row(ROWS[i]);
            for (int k = 0; k < ROWS.length; k++) {
                assertEquals(GadgetPrefs.ALL[k] + " after " + GadgetPrefs.ALL[i], k == i, GadgetPrefs.isOn(rig.app, GadgetPrefs.ALL[k]));
                assertEquals("the box of " + GadgetPrefs.ALL[k], k == i, box(ROWS[k]).isChecked());
            }
            sleep(2500);
            rig.shot("over_2_" + GadgetPrefs.ALL[i]);
            int some = marks();
            Log.i("OverPicture", GadgetPrefs.ALL[i] + ": " + some + " dots, " + bare + " without");
            assertTrue(GadgetPrefs.ALL[i] + " stands on the picture", some > bare + 50);
            row(ROWS[i]);
        }
        for (int id : ROWS) row(id);
        sleep(2500);
        rig.shot("over_3_all");
        tap(byId(R.id.stamp_page_closer));
        sleep(2500);
        rig.shot("over_4_whole_film");
    }

    /** A hold on them opens the page; everywhere else, and with none on, the picture's touch is as it was. */
    @Test public void b_theWayBack() {
        calm(true);
        room();
        until("live", 25_000, CameraRoomCase::live);
        Rect at = marksPlace();
        hold(at.exactCenterX(), at.exactCenterY());
        assertFalse("nothing stands there", shown(byId(R.id.over_page)));
        GadgetPrefs.setOn(rig.app, GadgetPrefs.LEVEL, true);
        sleep(2500);
        rig.shot("over_5_capture");
        Rect p = place(byId(R.id.capture_touch));
        hold(p.exactCenterX(), p.top + p.height() * 0.6f);
        assertFalse("the middle is the picture's", shown(byId(R.id.over_page)));
        HoverRig.tapAt(at.exactCenterX(), at.exactCenterY());
        sleep(1200);
        assertFalse("a tap on them is still for the focus", shown(byId(R.id.over_page)));
        float zoom = prefs.getSpecificZoomRatio(com.fadcam.CameraType.BACK);
        pinchOut(at.exactCenterX(), at.exactCenterY());
        assertFalse("a pinch on them is still a pinch", shown(byId(R.id.over_page)));
        Log.i("OverPicture", "zoom " + zoom + " to " + prefs.getSpecificZoomRatio(com.fadcam.CameraType.BACK));
        int light = prefs.getSavedExposureCompensation();
        hold(at.exactCenterX(), at.exactCenterY(), p.height() * 0.4f);
        until("the page", 6000, () -> shown(byId(R.id.over_page)));
        assertEquals("the rest of that touch changed no light", light, prefs.getSavedExposureCompensation());
        live_();
        row(R.id.over_page_level);
        assertFalse("taken off", GadgetPrefs.isOn(rig.app, GadgetPrefs.LEVEL));
        tap(byId(R.id.livepage_back));
        until("the picture runs again", 25_000, () -> !shown(byId(R.id.over_page)) && live());
    }

    /** During a take: opened, taken off, closed; one film, whole, the marks in its beginning and not at its end. */
    @Test public void i_duringATake() throws Exception {
        calm(true);
        GadgetPrefs.setOn(rig.app, GadgetPrefs.LEVEL, true);
        room();
        until("live", 25_000, CameraRoomCase::live);
        before = takes();
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress());
        sleep(6000);
        Rect at = marksPlace();
        hold(at.exactCenterX(), at.exactCenterY());
        until("the page", 6000, () -> shown(byId(R.id.over_page)));
        sleep(1500);
        rig.shot("over_6_in_a_take");
        assertTrue("it says that a tick changes this film", main(() -> said((ViewGroup) byId(R.id.camera_page_words),
                rig.app.getString(R.string.over_page_take))));
        assertTrue("still filming", prefs.isRecordingInProgress());
        row(R.id.over_page_level);
        turn("lock 1");         // the phone turned and turned back, the page still open
        sleep(3000);
        rig.shot("over_6a_turned_in_a_take");
        assertTrue("still filming", prefs.isRecordingInProgress());
        turn("lock 0");
        sleep(3000);
        // Away to the home screen and back with the page open: the room under it gets a new place to draw in.
        shell("input keyevent KEYCODE_HOME");
        sleep(3000);
        rig.app.startActivity(new Intent(rig.app, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        until("the app is back", 15_000, () -> byId(R.id.nav_container) != null && byId(R.id.nav_container).hasWindowFocus());
        sleep(2500);
        rig.shot("over_6b_back_in_a_take");
        assertTrue("still filming", prefs.isRecordingInProgress());
        if (shown(byId(R.id.over_page))) tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(R.id.over_page)));
        sleep(3000);
        long drawn = lastDrawn();
        sleep(4000);
        rig.shot("over_6c_the_room_again");
        assertTrue("the take's picture moves in the room", lastDrawn() > drawn);
        assertTrue("still filming", prefs.isRecordingInProgress());
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(4000);
        assertEquals("one film", 1, fresh().size());
        File f = PageTouch.aside(fresh().iterator().next());
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(f.getAbsolutePath());
        long ms = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
        Bitmap first = r.getFrameAtTime(3_000_000L, MediaMetadataRetriever.OPTION_CLOSEST);
        Bitmap last = r.getFrameAtTime((ms - 2000) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
        r.release();
        f.delete();
        PageTouch.save(rig.app.getFilesDir(), "over_film_first", first);
        PageTouch.save(rig.app.getFilesDir(), "over_film_last", last);
        Log.i("OverPicture", "the film: " + ms + " ms, " + ink(top(first)) + " dots at first, " + ink(top(last)) + " at last");
        assertTrue("whole: " + ms, ms > 13_000);
        assertTrue("filmed, then gone", ink(top(first)) > ink(top(last)) + 50);
    }

    /** Refused: the tick is not there and the row says why. Allowed: it is. */
    @Test public void d_theMicrophone() throws Exception {
        calm(true);
        room();
        OverPicturePage page = page();
        // The permission itself can't be taken away here: Android would end the test with the app.
        Method answer = OverPicturePage.class.getDeclaredMethod("micAnswered", boolean.class);
        answer.setAccessible(true);
        main(() -> answer.invoke(page, false));
        assertFalse(GadgetPrefs.isOn(rig.app, GadgetPrefs.SOUND_METER));
        assertFalse(box(R.id.over_page_sound).isChecked());
        rig.shot("over_7_refused");
        main(() -> answer.invoke(page, true));
        assertTrue(GadgetPrefs.isOn(rig.app, GadgetPrefs.SOUND_METER));
        assertTrue(box(R.id.over_page_sound).isChecked());
        assertTrue("it names the microphone", words(R.id.over_page_sound).contains("microphone"));
    }

    /** A phone without the sensor: no box, a plain reason; one that came on with a backup can be taken off. */
    @Test public void e_aPhoneThatCannot() throws Exception {
        calm(true);
        lacks(GadgetPrefs.COMPASS);
        room();
        page();
        assertFalse("no dead box", shown(box(R.id.over_page_compass)));
        assertTrue("it says why", words(R.id.over_page_compass).contains(rig.app.getString(R.string.over_page_no_compass)));
        rig.shot("over_8_no_compass");
        row(R.id.over_page_compass);
        assertFalse("and nothing can be ticked", GadgetPrefs.isOn(rig.app, GadgetPrefs.COMPASS));
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(R.id.over_page)));
        GadgetPrefs.setOn(rig.app, GadgetPrefs.COMPASS, true);
        page();
        assertTrue("there to be taken off", shown(box(R.id.over_page_compass)));
        row(R.id.over_page_compass);
        assertFalse(GadgetPrefs.isOn(rig.app, GadgetPrefs.COMPASS));
        assertFalse("and gone", shown(box(R.id.over_page_compass)));
    }

    @Test public void f_sideways() {
        calm(true);
        turn("lock 1");
        look("sideways");
    }

    @Test public void g_largestLetters() {
        calm(true);
        shell("settings put system font_scale 2.0");
        sleep(2500);
        look("letters");
    }

    @Test public void h_largestLettersSideways() {
        calm(true);
        shell("settings put system font_scale 2.0");
        turn("lock 1");
        sleep(2500);
        look("letters_sideways");
    }

    // ── hands and eyes ──────────────────────────────────────────────────────

    private void look(String how) {
        for (String g : GadgetPrefs.ALL) GadgetPrefs.setOn(rig.app, g, true);
        room();
        if (how.endsWith("sideways")) onItsSide();
        page();
        live_();
        sleep(2000);
        if (how.endsWith("sideways")) assertTrue("the screen is on its side", lies());
        rig.shot("over_" + how);
        for (int id : ROWS) {
            reach(id);
            StringBuilder cut = new StringBuilder();
            main(() -> {
                cut((ViewGroup) byId(id), cut);
                return null;
            });
            assertEquals("words cut off", "", cut.toString());
            assertTrue("the box is whole", HoverRig.whole(box(id)));
        }
        rig.shot("over_" + how + "_end");
        assertEquals("the screen stayed as it was held", how.endsWith("sideways"), lies());
    }

    /** Right after the letters change Android drops a turn asked for (run 52572912946: upright pictures, and it passed). */
    private static void onItsSide() {
        for (int i = 0; i < 3 && !lies(); i++) {
            turn("lock 0");
            sleep(1000);
            turn("lock 1");
            for (int k = 0; k < 20 && !lies(); k++) sleep(250);
        }
        assertTrue("the screen turned on its side", lies());
        sleep(2000);
    }

    /** The app's own window, wider than it is tall. */
    private static boolean lies() {
        return main(() -> {
            View w = activity().getWindow().getDecorView();
            return w.getWidth() > w.getHeight();
        });
    }

    private OverPicturePage page() {
        OverPicturePage p = new OverPicturePage();
        main(() -> {
            OverlayNavUtil.show(activity(), p, "OverPicturePage");
            return null;
        });
        until("the page", 8000, () -> shown(byId(R.id.over_page_sound)));
        sleep(1500);
        return p;
    }

    private void live_() {
        until("the picture", 25_000, () -> !shown(byId(R.id.camera_page_words)) && shown(byId(R.id.stamp_page_closer)));
        sleep(2500);
    }

    private static void reach(int id) {
        View v = byId(id);
        main(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        sleep(500);
    }

    private static void row(int id) {
        reach(id);
        Rect r = HoverRig.settled(byId(id));
        HoverRig.tapAt(r.exactCenterX(), r.exactCenterY());
        sleep(700);
    }

    private static CompoundButton box(int id) {
        return main(() -> {
            ViewGroup g = (ViewGroup) byId(id);
            return (CompoundButton) g.getChildAt(g.getChildCount() - 1);
        });
    }

    private static String words(int id) {
        return main(() -> String.valueOf(byId(id).getContentDescription()));
    }

    private static boolean said(ViewGroup g, String words) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof TextView && v.isShown() && words.contentEquals(((TextView) v).getText())) return true;
        }
        return false;
    }

    private static void cut(ViewGroup g, StringBuilder b) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof ViewGroup) cut((ViewGroup) v, b);
            if (!(v instanceof TextView) || v instanceof CompoundButton || !v.isShown() || ((TextView) v).getLayout() == null) continue;
            TextView t = (TextView) v;
            android.text.Layout l = t.getLayout();
            boolean bad = l.getHeight() > t.getHeight() + 1 || v.getBottom() > g.getHeight() || v.getRight() > g.getWidth();
            for (int n = 0; n < l.getLineCount(); n++) {
                bad |= l.getEllipsisCount(n) > 0 || l.getLineMax(n) > t.getWidth() + 1;
                int end = l.getLineEnd(n);      // a word broken in two for want of room
                CharSequence s = t.getText();
                bad |= end < s.length() && Character.isLetter(s.charAt(end - 1)) && Character.isLetter(s.charAt(end));
            }
            if (bad) b.append('[').append(t.getText()).append(']');
        }
    }

    /** Where they stand on Capture's picture, by the page's own rule. */
    private Rect marksPlace() {
        Rect p = place(byId(R.id.capture_touch));
        int[] film = main(() -> {
            Class<?> k = Class.forName("com.fadcam.ui.capture.FilmChoices");
            java.lang.reflect.Constructor<?> make = k.getDeclaredConstructor(android.content.Context.class);
            make.setAccessible(true);
            Method seen = k.getDeclaredMethod("seen", int.class);
            seen.setAccessible(true);
            return (int[]) seen.invoke(make.newInstance(activity()), 0);
        });
        float fit = Math.min(p.width() / (float) film[0], p.height() / (float) film[1]), h = film[1] * fit;
        int top = Math.round(p.exactCenterY() - h / 2f);
        return new Rect(p.left, top + Math.round(h * 0.05f), p.right, top + Math.round(h * 0.17f));
    }

    private static void hold(float x, float y) {
        hold(x, y, 0f);
    }

    /** A finger rests, then slides down by {@code after} before it lifts. */
    private static void hold(float x, float y, float after) {
        long t = SystemClock.uptimeMillis();
        HoverRig.event(t, MotionEvent.ACTION_DOWN, x, y);
        sleep(1100);
        for (int i = 1; i <= 10 && after > 0f; i++) {
            HoverRig.event(t, MotionEvent.ACTION_MOVE, x, y + after * i / 10f);
            sleep(30);
        }
        HoverRig.event(t, MotionEvent.ACTION_UP, x, y + after);
        sleep(1200);
    }

    private static void lacks(String gadget) throws Exception {
        Field f = GadgetSample.class.getDeclaredField("lackingForTest");
        f.setAccessible(true);
        f.set(null, gadget);
    }

    /** When the camera last drew into Capture's picture. */
    private static long lastDrawn() {
        return main(() -> {
            android.graphics.SurfaceTexture t = ((TextureView) byId(R.id.capture_texture)).getSurfaceTexture();
            return t == null ? 0L : t.getTimestamp();
        });
    }

    private static int marks() {
        return ink(top(main(() -> ((TextureView) byId(R.id.camera_page_picture)).getBitmap())));
    }

    private static Bitmap top(Bitmap b) {
        return Bitmap.createBitmap(b, 0, b.getHeight() * 35 / 1000, b.getWidth(), b.getHeight() * 15 / 100);
    }

    /** Whatever is not the emulator's white sky. */
    private static int ink(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 2) {
            for (int x = 0; x < b.getWidth(); x += 2) {
                int c = b.getPixel(x, y);
                if ((c >> 16 & 255) + (c >> 8 & 255) + (c & 255) < 690) n++;
            }
        }
        return n;
    }
}
