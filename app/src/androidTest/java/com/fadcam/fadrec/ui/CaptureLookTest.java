package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.capture.voice.VoiceEngine;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/**
 * Capture's three pages on its graffiti wall (owner, 2027-01-02: "spectacular ... let's do 1"), a picture of every state:
 * ready, recording and paused, upright and on its side, hidden, and on a small phone with big text. By the app's own views,
 * not by uiautomator, which waits for the screen to stand still and the reels never do.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class CaptureLookTest extends CameraRoomCase {
    @Test public void a_audio() {
        calm(true);
        mode("audio");
        VoiceEngine v = main(() -> VoiceEngine.get(rig.app));
        rig.shot("look_audio_1_ready");
        assertTrue("no camera picture behind the reels", main(() -> byId(R.id.capture_texture).getAlpha() == 0f));
        main(v::record);
        sleep(7000);
        himself();
        rig.shot("look_audio_2_recording");
        turn("lock 1");
        sleep(4000);
        rig.shot("look_audio_3_sideways");
        turn("lock 0");
        sleep(3000);
        main(() -> { v.pause(); return null; });
        sleep(1500);
        rig.shot("look_audio_4_paused");
        main(() -> { v.stop(); return null; });
        sleep(4000);
        rig.shot("look_audio_5_saved");
    }

    @Test public void b_screen() {
        calm(true);
        HoverRig.shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        mode("screen");
        rig.shot("look_screen_1_ready");
        turn("lock 1");
        sleep(4000);
        rig.shot("look_screen_2_sideways");
        turn("lock 0");
        sleep(3000);
        tap(byId(R.id.capture_record));
        until("the screen is filmed", 25_000, () -> prefs.isScreenRecordingInProgress());
        sleep(5000);
        rig.shot("look_screen_3_recording");
        if (shown(byId(R.id.capture_pause))) {
            tap(byId(R.id.capture_pause));
            sleep(2500);
            rig.shot("look_screen_4_paused");
        }
        tap(byId(R.id.capture_record));
        until("the film is saved", 25_000, () -> !prefs.isScreenRecordingInProgress());
    }

    @Test public void c_camera() {
        calm(true);
        mode("camera");
        until("live", 25_000, CameraRoomCase::live);
        rig.shot("look_camera_1_ready");
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        sleep(4000);
        himself();
        rig.shot("look_camera_2_recording");
        tap(byId(R.id.capture_pause));
        sleep(3000);
        rig.shot("look_camera_3_paused");
        tap(byId(R.id.capture_record));
        until("the take is over", 30_000, () -> !prefs.isRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
        sleep(6000);
        rig.shot("look_camera_4_after");
        turn("lock 1");
        sleep(4000);
        rig.shot("look_camera_5_sideways");
        tap(byId(R.id.capture_eye));
        sleep(2500);
        rig.shot("look_camera_6_sideways_hidden");
        turn("lock 0");
        sleep(3500);
        rig.shot("look_camera_7_hidden");
        tap(byId(R.id.capture_eye));
        sleep(2500);
        tap(byId(R.id.capture_settings));
        sleep(3000);
        rig.shot("look_camera_8_settings");
    }

    @Test public void d_smallPhoneBigText() {
        calm(true);
        HoverRig.shell("wm size 720x1280");
        HoverRig.shell("wm density 320");
        HoverRig.shell("settings put system font_scale 1.6");
        sleep(4000);
        for (String m : new String[]{"camera", "screen", "audio"}) {
            mode(m);
            rig.shot("look_small_" + m);
            for (int id : new int[]{R.id.capture_back, R.id.capture_modes}) assertTrue(m + ": everything on the page", HoverRig.whole(byId(id)));
        }
    }

    /** How many pictures a film of ten seconds gets on this slow machine: on a plain ground, on the wall, and on the wall painted anew each time. */
    @Test public void f_whatTheWallCosts() throws Exception {
        calm(true);
        mode("camera");
        until("the camera's picture", 30_000, CameraRoomCase::live);
        View back = main(() -> ((android.view.ViewGroup) byId(R.id.capture_frame)).getChildAt(0));
        int[] got = new int[3];
        StringBuilder said = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            int way = i % 3;
            main(() -> {
                back.setVisibility(way == 0 ? View.INVISIBLE : View.VISIBLE);
                back.setLayerType(way == 2 ? View.LAYER_TYPE_NONE : View.LAYER_TYPE_HARDWARE, null);
                return null;
            });
            sleep(2500);
            before = takes();
            tap(byId(R.id.capture_record));
            until("filming", 25_000, () -> prefs.isRecordingInProgress());
            sleep(10_000);
            tap(byId(R.id.capture_record));
            until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
            sleep(5000);
            int n = picturesOfTheFilm();
            got[way] += n;
            said.append(way == 0 ? "plain " : way == 1 ? "wall " : "painted anew ").append(n).append("; ");
        }
        android.util.Log.i("CaptureLook", "pictures in a film: " + said);
        assertTrue("the wall costs a film its pictures: " + said, got[1] * 2 >= got[0]);
    }

    /** In the one film made since {@code before}, which goes again. */
    private int picturesOfTheFilm() throws Exception {
        java.util.Set<java.io.File> made = fresh();
        if (made.isEmpty()) return 0;
        java.io.File film = PageTouch.aside(made.iterator().next());      // the recorder's own files do not say how many
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        r.setDataSource(film.getAbsolutePath());
        String n = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT);
        r.release();
        film.delete();
        for (java.io.File f : made) f.delete();
        return n == null ? 0 : Integer.parseInt(n);
    }

    /** The wall goes on under the phone's own bars: at first, turned on its side, and upright again. */
    @Test public void e_theWallGoesOnUnderTheBars() {
        calm(true);
        mode("screen");
        underTheBars("look_bars_1_upright");
        turn("lock 1");
        sleep(6000);
        underTheBars("look_bars_2_sideways");
        turn("lock 0");
        sleep(6000);
        underTheBars("look_bars_3_upright_again");
        assertTrue(black.toString(), black.length() == 0);
    }

    private final StringBuilder black = new StringBuilder();

    private void underTheBars(String name) {
        rig.shot(name);
        android.graphics.Bitmap b = HoverRig.screen();
        View page = byId(R.id.capture_frame);
        android.graphics.Rect p = main(() -> HoverRig.place(page));
        int dark = 0, all = 0;
        for (int y = 0; y < b.getHeight(); y += 3) for (int x = 0; x < b.getWidth(); x += 3) {
            if (p.contains(x, y)) continue;
            all++;
            if ((b.getPixel(x, y) & 0xFFFFFF) == 0) dark++;
        }
        String stands = main(() -> standing(page));
        android.util.Log.i("CaptureLook", name + ": page " + p + " of " + b.getWidth() + "x" + b.getHeight() + ", black " + dark + " of " + all + "\n" + stands);
        if (all == 0 || dark > all / 20) black.append(name).append(": black ").append(dark).append(" of ").append(all).append(", page ").append(p).append('\n').append(stands);
    }

    /** What the page stands in, up to the window, with everything beside it: for the log. */
    private static String standing(View v) {
        StringBuilder s = new StringBuilder();
        for (Object at = v; at instanceof View; at = ((View) at).getParent()) {
            View w = (View) at;
            s.append(one(w)).append('\n');
            if (!(w.getParent() instanceof android.view.ViewGroup)) break;
            android.view.ViewGroup g = (android.view.ViewGroup) w.getParent();
            for (int i = 0; i < g.getChildCount(); i++) if (g.getChildAt(i) != w) s.append("    beside ").append(one(g.getChildAt(i))).append('\n');
        }
        return s.toString();
    }

    private static String one(View w) {
        String id = "-";
        try { if (w.getId() != View.NO_ID) id = w.getResources().getResourceEntryName(w.getId()); } catch (Exception ignored) { }
        return w.getClass().getSimpleName() + " " + id + " " + HoverRig.place(w) + " seen " + (w.getVisibility() == View.VISIBLE) + " alpha " + w.getAlpha()
                + " up " + w.getElevation() + " pad " + w.getPaddingLeft() + "," + w.getPaddingTop() + "," + w.getPaddingRight() + "," + w.getPaddingBottom()
                + " ground " + (w.getBackground() == null ? "none" : w.getBackground().getClass().getName() + " " + w.getBackground().getBounds());
    }

    @After public void asItWas() {
        main(() -> { VoiceEngine v = VoiceEngine.get(rig.app); if (v.isActive()) v.stop(); return null; });
        HoverRig.shell("settings put system font_scale 1.0");
        HoverRig.shell("wm size reset");
        HoverRig.shell("wm density reset");
        turn("lock 0");
    }

    /** The room, and on to that page by its word. */
    private void mode(String key) {
        room();
        int k = key.equals("camera") ? 0 : key.equals("screen") ? 1 : 2;
        tap(main(() -> ((android.view.ViewGroup) byId(R.id.capture_modes)).getChildAt(k)));
        sleep(3000);
    }

    /** The big button is the red one here: Joybot stays white. */
    private void himself() {
        View joy = JoybotRecordsTest.orb();
        assertTrue("Joybot is there", shown(joy));
        assertFalse("and white", JoybotRecordsTest.red(joy));
    }
}
