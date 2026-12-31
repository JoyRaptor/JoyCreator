package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.util.Log;
import android.widget.SeekBar;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;

/**
 * STATE walk, when to record: the pill Always on Capture, set to "On motion" and to "On sound". The take waits, films while
 * something moves and waits again; paused by hand it stays paused. In the emulator's room something always moves, so how easily a
 * take starts (Settings, Motion Lab) is what makes the room still or lively here.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class StateWalkWhenToRecordTest extends StateWalkMoreHands {

    @Test public void a_onMotionWaitsFilmsAndWaitsAgain() throws Exception {
        Log.i(TAG, "SKIPPED: a person walking into a still room: the emulator's square never stops, so the choice \"How easily\" stands in for it");
        cameraRoom();
        lab(0, true);
        when(R.string.capture_trigger_motion_hint, R.string.capture_trigger_motion);
        hit(R.id.capture_record);
        waits();
        stands("nothing moves enough", 10_000);
        rig.shot(shot("waiting"));

        lab(100, false);
        until("something moves: it films", 40_000, () -> clock() >= 8);
        rig.shot(shot("filming"));
        lab(0, false);
        waits();
        sleep(2000);
        stands("it waits again", 10_000);
        rig.shot(shot("waiting_again"));
        int then = clock();
        lab(100, false);
        until("and films again", 40_000, () -> clock() >= then + 5);
        int clock = stopByFinger();
        File film = only();
        int length = finished(film, clock);
        library(R.string.library_kind_recordings);
        open(bare(film));
        plays(length, true);
    }

    @Test public void b_onMotionPausedByHandStaysPaused() throws Exception {
        cameraRoom();
        lab(100, true);
        when(R.string.capture_trigger_motion_hint, R.string.capture_trigger_motion);
        hit(R.id.capture_record);
        until("something moves: it films", 40_000, () -> clock() >= 5);
        hit(R.id.capture_pause);
        until("paused: the button says carry on", 10_000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        sleep(1000);
        rig.shot(shot("paused"));
        stands("paused by hand while the square moves on", 15_000);
    }

    @Test public void c_onSoundWaitsAndIsCarriedOnByHand() throws Exception {
        Log.i(TAG, "SKIPPED: a sound starting a take: the emulator's microphone is silent");
        cameraRoom();
        when(R.string.capture_trigger_sound_hint, R.string.capture_trigger_sound);
        hit(R.id.capture_record);
        waits();
        stands("nothing is heard", 10_000);
        rig.shot(shot("waiting"));
        hit(R.id.capture_pause);
        until("carried on by hand it films", 20_000, () -> clock() >= 8);
        rig.shot(shot("filming"));
        int clock = stopByFinger();
        File film = only();
        int length = finished(film, clock);
        library(R.string.library_kind_recordings);
        open(bare(film));
        plays(length, true);
    }

    @Test public void d_onSoundStoppedBeforeAnythingIsHeard() throws Exception {
        cameraRoom();
        when(R.string.capture_trigger_sound_hint, R.string.capture_trigger_sound);
        hit(R.id.capture_record);
        waits();
        sleep(5000);
        stopByFinger();
        rig.shot(shot("stopped"));
        sleep(8000);
        for (File f : fresh()) Log.i(TAG, "left behind: " + f.getName() + ", " + f.length() + " bytes, " + inIt(f));
        library(R.string.library_kind_recordings);
        rig.shot(shot("library"));
        assertTrue("nothing was filmed, and the Library has " + fresh(), fresh().isEmpty());
    }

    private static String inIt(File f) throws java.io.IOException {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            return r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION) + " ms";
        } catch (RuntimeException e) {
            return "cannot be opened: " + e;
        } finally {
            r.release();
        }
    }

    /** The take runs and waits: its clock is there and the pause button says carry on. */
    private void waits() {
        until("the take waits", 40_000, () -> clock() >= 0 && said(R.id.capture_pause, R.string.capture_ui_resume));
    }

    /** The pill, and one of the three choices it opens. */
    private void when(int hint, int name) {
        tap(says(word(R.string.capture_trigger_title) + ": " + word(R.string.capture_trigger_always)));
        until("the three choices", 5000, () -> says(word(hint)) != null);
        rig.shot(shot("choices"));
        tap(says(word(hint)));
        until("the pill says so", 5000, () -> says(word(R.string.capture_trigger_title) + ": " + word(name)) != null);
        sleep(1000);
    }

    /** Settings, Motion Lab: how easily it starts, 0 or 100, and at first how long it films on: 2 seconds. */
    private void lab(int easily, boolean first) {
        motionLab();
        if (first) {
            PageTouch.open(R.id.motion_page_after);
            PageTouch.chip(rig.app.getString(R.string.motion_page_seconds, "2"));
            until("2 s are chosen", 5000, () -> prefs.getMotionPostRollMs() == 2000);
        }
        PageTouch.open(R.id.motion_page_easy);
        SeekBar bar = main(() -> {
            for (android.view.View w : HoverRig.windows()) {
                SeekBar s = bar(w);
                if (s != null) return s;
            }
            return null;
        });
        Rect r = place(bar);
        float left = r.left + bar.getPaddingLeft(), wide = r.width() - bar.getPaddingLeft() - bar.getPaddingRight();
        float from = left + wide * bar.getProgress() / bar.getMax();
        drag(from, r.exactCenterY(), easily == 0 ? left - 4 : left + wide + 4, r.exactCenterY());
        until("it is set to " + easily, 5000, () -> prefs.getMotionSensitivity() == easily);
        sleep(1500);
        rig.shot(shot("lab_" + easily));
        outOfMotionLab();
    }

    private static SeekBar bar(android.view.View v) {
        if (v instanceof SeekBar && shown(v)) return (SeekBar) v;
        if (v instanceof android.view.ViewGroup) {
            for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
                SeekBar s = bar(((android.view.ViewGroup) v).getChildAt(i));
                if (s != null) return s;
            }
        }
        return null;
    }
}
