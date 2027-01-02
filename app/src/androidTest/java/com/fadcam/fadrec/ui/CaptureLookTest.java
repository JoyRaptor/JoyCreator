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
        onTheWall("look_audio_1_ready");
        assertTrue("no camera picture behind the reels", main(() -> byId(R.id.capture_texture).getAlpha() == 0f));
        main(v::record);
        sleep(7000);
        himself();
        onTheWall("look_audio_2_recording");
        turn("lock 1");
        sleep(4000);
        onTheWall("look_audio_3_sideways");
        turn("lock 0");
        sleep(3000);
        main(() -> { v.pause(); return null; });
        sleep(1500);
        onTheWall("look_audio_4_paused");
        main(() -> { v.stop(); return null; });
        sleep(4000);
        onTheWall("look_audio_5_saved");
    }

    @Test public void b_screen() {
        calm(true);
        HoverRig.shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        mode("screen");
        onTheWall("look_screen_1_ready");
        turn("lock 1");
        sleep(4000);
        onTheWall("look_screen_2_sideways");
        turn("lock 0");
        sleep(3000);
        tap(byId(R.id.capture_record));
        until("the screen is filmed", 25_000, () -> prefs.isScreenRecordingInProgress());
        sleep(5000);
        onTheWall("look_screen_3_recording");
        if (shown(byId(R.id.capture_pause))) {
            tap(byId(R.id.capture_pause));
            sleep(2500);
            onTheWall("look_screen_4_paused");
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
        onTheWall("look_camera_2_recording");
        tap(byId(R.id.capture_pause));
        sleep(3000);
        onTheWall("look_camera_3_paused");
        tap(byId(R.id.capture_record));
        until("the take is over", 30_000, () -> !prefs.isRecordingInProgress() && !shown(byId(R.id.capture_time_pill)));
        sleep(6000);
        rig.shot("look_camera_4_after");
        turn("lock 1");
        sleep(4000);
        onTheWall("look_camera_5_sideways");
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

    /**
     * What each part of the page costs a film on this slow machine, where all drawing is done by the processor: films of
     * ten seconds with one part away each time, how many pictures each got and how long the page took to draw itself.
     */
    @Test public void f_whatThePageCosts() throws Exception {
        calm(true);
        mode("camera");
        until("the camera's picture", 30_000, CameraRoomCase::live);
        android.view.ViewGroup frame = (android.view.ViewGroup) byId(R.id.capture_frame);
        View back = frame.getChildAt(0), holds = (View) frame.getParent(), button = byId(R.id.capture_record);
        View[] signs = {byId(R.id.capture_top), byId(R.id.capture_side)};
        android.graphics.drawable.Drawable round = holds.getBackground();
        String[] ways = {"as it is", "no wall", "no wall under the bars", "button still", "no signs"};
        int[] got = new int[ways.length], films = new int[ways.length];
        for (int i = 0; i < ways.length * 4; i++) {
            int way = i % ways.length;
            main(() -> {
                back.setVisibility(way == 1 ? View.INVISIBLE : View.VISIBLE);
                holds.setBackground(way == 1 || way == 2 ? null : round);
                return null;
            });
            sleep(2000);
            before = takes();
            tap(button);
            long end = System.currentTimeMillis() + 15_000;
            while (!prefs.isRecordingInProgress() && System.currentTimeMillis() < end) sleep(100);
            if (!prefs.isRecordingInProgress()) {
                android.util.Log.i("CaptureLook", "cost: " + ways[way] + ": the film did not begin");
                sleep(8000);
                continue;
            }
            main(() -> {
                if (way == 3) button.setVisibility(View.INVISIBLE);
                if (way == 4) for (View v : signs) v.setVisibility(View.INVISIBLE);
                return null;
            });
            java.util.List<Long> took = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
            android.os.HandlerThread ear = new android.os.HandlerThread("frames");
            ear.start();
            android.view.Window.OnFrameMetricsAvailableListener hears = (w, m, lost) ->
                    took.add(m.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1_000_000);
            main(() -> { activity().getWindow().addOnFrameMetricsAvailableListener(hears, new android.os.Handler(ear.getLooper())); return null; });
            sleep(10_000);
            main(() -> {
                activity().getWindow().removeOnFrameMetricsAvailableListener(hears);
                button.setVisibility(View.VISIBLE);
                for (View v : signs) v.setVisibility(View.VISIBLE);
                return null;
            });
            ear.quitSafely();
            sleep(300);
            if (!prefs.isRecordingInProgress()) {           // the recorder gave up: the machine was too busy to begin
                android.util.Log.i("CaptureLook", "cost: " + ways[way] + ": the film broke off");
                sleep(6000);
                for (java.io.File f : fresh()) f.delete();
                continue;
            }
            tap(button);
            until("stopped", 40_000, () -> !prefs.isRecordingInProgress());
            sleep(5000);
            int n = picturesOfTheFilm();
            got[way] += n;
            films[way]++;
            java.util.List<Long> t = new java.util.ArrayList<>(took);
            java.util.Collections.sort(t);
            android.util.Log.i("CaptureLook", "cost: " + ways[way] + ": pictures " + n + ", the page drew itself " + t.size()
                    + " times, middle " + (t.isEmpty() ? 0 : t.get(t.size() / 2)) + " ms, picture on the page "
                    + byId(R.id.capture_picture).getWidth() + "x" + byId(R.id.capture_picture).getHeight());
        }
        StringBuilder said = new StringBuilder();
        for (int i = 0; i < ways.length; i++) said.append(ways[i]).append(' ').append(got[i]).append(" in ").append(films[i]).append("; ");
        android.util.Log.i("CaptureLook", "cost, all: " + said);
        main(() -> { back.setVisibility(View.VISIBLE); holds.setBackground(round); return null; });
        assertTrue("the wall costs a film its pictures: " + said, films[0] == 0 || films[1] == 0 || got[0] * 2 * films[1] >= got[1] * films[0]);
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

    private final StringBuilder bare = new StringBuilder();

    /** A picture of the page, and whether the wall is on it: its lines are a little lighter than the ground, nothing else there is. */
    private void onTheWall(String name) {
        rig.shot(name);
        android.graphics.Bitmap b = HoverRig.screen();
        int lines = 0, all = 0;
        for (int y = 0; y < b.getHeight(); y += 5) for (int x = 0; x < b.getWidth(); x += 5) {
            int c = b.getPixel(x, y), light = Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255));
            all++;
            if (light > 18 && light < 90) lines++;
        }
        android.util.Log.i("CaptureLook", name + ": wall on " + 100 * lines / all + " of 100");
        if (lines < all * 18 / 100) bare.append(name).append(": ").append(100 * lines / all).append(" of 100; ");       // without it 6 to 9, with it 24 and more
    }

    @org.junit.After public void theWallWasThere() { assertTrue("no wall on " + bare, bare.length() == 0); }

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
