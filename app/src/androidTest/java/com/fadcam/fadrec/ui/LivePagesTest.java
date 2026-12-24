package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.PageTouch.chip;
import static com.fadcam.fadrec.ui.PageTouch.chips;
import static com.fadcam.fadrec.ui.PageTouch.open;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.util.Log;
import android.view.TextureView;
import android.widget.EditText;

import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.capture.StampPageFragment;
import com.fadcam.ui.livepage.SoundPageFragment;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;

/** The sound page and the stamp page: what they show is what a take keeps. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class LivePagesTest extends CameraRoomCase {

    @Before public void clean() {
        prefs.setRecordAudioEnabled(true);
        prefs.setAudioBitrate(192_000);
        prefs.setNoiseSuppressionEnabled(false);
        stamp("no_watermark", "");
        prefs.setCompassEnabled(false);
    }

    @After public void leave() {
        if (prefs != null) clean();
    }

    private void stamp(String style, String own) {
        prefs.sharedPreferences.edit().putString(Constants.PREF_WATERMARK_OPTION, style).commit();
        prefs.setWatermarkCustomText(own);
    }

    private void show(Fragment f, int until) {
        main(() -> {
            OverlayNavUtil.show(activity(), f, f.getClass().getSimpleName());
            return null;
        });
        until("the page", 8000, () -> shown(byId(until)));
        sleep(1500);
    }

    private void leavePage(int page) {
        tap(byId(R.id.livepage_back));
        until("the room", 6000, () -> !shown(byId(page)));
    }

    private String said() {
        return main(() -> ((android.widget.TextView) byId(R.id.sound_page_said)).getText().toString());
    }

    @Test public void a_sound() {
        calm(true);
        room();
        show(new SoundPageFragment(), R.id.sound_page_level);
        sleep(3000);
        rig.shot("sound_1_open");
        Log.i("LivePages", "the emulator's microphone: " + said());
        for (int id : new int[]{R.id.sound_page_detail, R.id.sound_page_rate}) {
            open(id);
            assertTrue(chips().size() > 1);
            rig.shot("sound_2_" + PageTouch.name(id));
        }
        open(R.id.sound_page_detail);
        chip("320");
        until("detail is kept", 3000, () -> prefs.getAudioBitrate() == 320_000);
        if (shown(byId(R.id.sound_page_hear))) {
            tap(byId(R.id.sound_page_hear));
            until("it plays back", 3000, () -> said().equals(rig.app.getString(R.string.sound_page_playing)));
            rig.shot("sound_3_playing");
        }
        tap(byId(R.id.sound_page_record));
        until("it says films are silent", 4000, () -> !prefs.isRecordAudioEnabled() && said().equals(rig.app.getString(R.string.sound_page_off)));
        rig.shot("sound_4_silent");
        tap(byId(R.id.sound_page_record));
        until("and has sound again", 3000, prefs::isRecordAudioEnabled);
        leavePage(R.id.sound_page);
    }

    /** A take keeps its microphone while the page is open. */
    @Test public void b_soundWhileFilming() throws Exception {
        calm(true);
        room();
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress());
        sleep(3000);
        show(new SoundPageFragment(), R.id.sound_page_level);
        until("it says a take is running", 6000, () -> said().equals(rig.app.getString(R.string.sound_page_take)));
        rig.shot("sound_5_filming");
        leavePage(R.id.sound_page);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(3000);
        assertEquals("one film", 1, fresh().size());
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(fresh().iterator().next().getAbsolutePath());
        assertEquals("with sound", "yes", r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
        r.release();
    }

    @Test public void c_stamp() throws Exception {
        calm(true);
        room();
        show(new StampPageFragment(), R.id.stamp_page_style);
        until("the picture", 25_000, () -> !shown(byId(R.id.camera_page_words)) && shown(byId(R.id.stamp_page_closer)));
        sleep(2500);
        rig.shot("stamp_1_none");
        int none = ink(corner(picture()));
        for (String w : new String[]{"Both", "Date and time", "Joy Creator"}) {
            chip(w);
            sleep(2500);
            rig.shot("stamp_2_" + w.replace(' ', '_'));
            int some = ink(corner(picture()));
            Log.i("LivePages", w + ": " + some + " dark dots, " + none + " without words");
            assertTrue(w + " is written on the picture", some > none + 50);
        }
        open(R.id.stamp_page_own_words);
        main(() -> {
            ((EditText) byId(R.id.stamp_page_type)).setText("TEST by the harbour");
            return null;
        });
        sleep(2500);
        rig.shot("stamp_3_own_words");
        main(() -> {
            ((android.view.inputmethod.InputMethodManager) rig.app.getSystemService(android.content.Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(byId(R.id.stamp_page).getWindowToken(), 0);
            return null;
        });
        tap(byId(R.id.stamp_page_closer));
        sleep(3000);
        rig.shot("stamp_4_whole");
        Bitmap seen = picture();
        PageTouch.save(rig.app.getFilesDir(), "stamp_shown", seen);
        tap(byId(R.id.stamp_page_closer));
        sleep(2000);
        leavePage(R.id.stamp_page);
        until("live", 25_000, CameraRoomCase::live);
        before = takes();
        sleep(1500);
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress());
        sleep(10_000);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(4000);
        assertEquals("one film", 1, fresh().size());
        File f = fresh().iterator().next();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(f.getAbsolutePath());
        Bitmap saved = r.getFrameAtTime(6_000_000L, MediaMetadataRetriever.OPTION_CLOSEST);
        r.release();
        f.delete();
        PageTouch.save(rig.app.getFilesDir(), "stamp_saved", saved);
        assertTrue("the film has the words", ink(corner(saved)) > 50);
        float d = FilmTruthTest.apart(corner(saved), corner(seen));
        Log.i("LivePages", "the stamp in the film differs by " + d);
        assertTrue("the stamp in the film differs by " + d, d < FilmTruthTest.LIKE);
    }

    /** The compass, which only runs for a take, runs for this picture too. */
    @Test public void d_senses() {
        calm(true);
        room();
        show(new StampPageFragment(), R.id.stamp_page_style);
        until("the picture", 25_000, () -> !shown(byId(R.id.camera_page_words)) && shown(byId(R.id.stamp_page_closer)));
        sleep(2500);
        int none = ink(corner(picture()));
        prefs.setCompassEnabled(true);
        leavePage(R.id.stamp_page);
        sleep(3000);
        show(new StampPageFragment(), R.id.stamp_page_style);
        until("the picture again", 25_000, () -> !shown(byId(R.id.camera_page_words)) && shown(byId(R.id.stamp_page_closer)));
        sleep(3500);
        rig.shot("stamp_5_compass");
        assertTrue("the compass is written", ink(corner(picture())) > none + 50);
        leavePage(R.id.stamp_page);
    }

    /** Joybot's button opens his chat on the page it stands on. */
    @Test public void f_joybot() {
        calm(true);
        room();
        show(new SoundPageFragment(), R.id.sound_page_level);
        tap(byId(R.id.livepage_joybot));
        String asks = rig.app.getString(R.string.livepage_joybot_starter, rig.app.getString(R.string.sound_page_title)).trim();
        android.app.UiAutomation ui = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getUiAutomation();
        until("his chat, ready to ask about the sound", 15_000, () -> {
            android.view.accessibility.AccessibilityNodeInfo top = ui.getRootInActiveWindow();
            return top != null && !top.findAccessibilityNodeInfosByText(asks).isEmpty();
        });
        sleep(2500);
        rig.shot("joybot_chat");
    }

    private static Bitmap picture() {
        return main(() -> ((TextureView) byId(R.id.camera_page_picture)).getBitmap());
    }

    /** Where the words stand: the upper left of the film. */
    private static Bitmap corner(Bitmap b) {
        return Bitmap.createBitmap(b, 0, 0, b.getWidth() / 2, b.getWidth() / 5);
    }

    /** The words' dark edge on the emulator's white sky. */
    private static int ink(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) {
                int c = b.getPixel(x, y);
                if ((c >> 16 & 255) + (c >> 8 & 255) + (c & 255) < 690) n++;
            }
        }
        return n;
    }

    /** FadCam's four pages, still behind "the page before": pictures to hold ours against. */
    @Test public void e_thePagesBefore() {
        calm(true);
        room();
        Fragment[] old = {new com.fadcam.ui.VideoSettingsFragment(), new com.fadcam.ui.AudioSettingsFragment(),
                new com.fadcam.ui.WatermarkSettingsFragment(), new com.fadcam.fadrec.ui.ScreenRecordingSettingsFragment()};
        for (Fragment f : old) {
            main(() -> {
                OverlayNavUtil.show(activity(), f, f.getClass().getSimpleName());
                return null;
            });
            until("the old page", 8000, () -> f.getView() != null && f.getView().isShown());
            sleep(2500);
            rig.shot("before_" + f.getClass().getSimpleName());
            main(() -> {
                OverlayNavUtil.dismiss(activity());
                return null;
            });
            sleep(1500);
        }
    }
}
