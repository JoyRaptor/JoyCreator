package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.media.MicReader;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/** A microphone that gives nothing: the film is kept from its first second, the microphone is opened again, the person is told. */
@RunWith(AndroidJUnit4.class)
public class SilentMicTest {
    private TakeRig rig;

    @Before public void ready() { rig = new TakeRig(); }

    /**
     * The part that makes the film's sound stops in the middle of a take (the microphone itself is well). The pictures
     * go on to the end, and the person is told that the end is silent. Before, nobody was told.
     */
    @Test public void theSoundMakerStops() throws Exception {
        rig.camera(true);
        SystemClock.sleep(12_000);
        Object sound = TakeTrouble.field(TakeTrouble.film(true), "sound");
        ((android.media.MediaCodec) TakeTrouble.field(sound, "encoder")).stop();
        SystemClock.sleep(8000);
        assertTrue("it stopped filming", rig.prefs.isRecordingInProgress());
        rig.camera(false);
        SystemClock.sleep(12_000);
        File f = rig.take();
        assertNotNull("the take is gone", f);
        assertTrue("the pictures did not go on: " + TakeRig.track(f, "video/")[1], TakeRig.track(f, "video/")[1] > 12);
        assertTrue("nobody was told: " + rig.heard(), rig.said(R.string.sound_stopped));
        assertFalse("the microphone is well: " + rig.heard(), rig.said(R.string.mic_gave_nothing));
    }

    @After public void back() { if (rig != null) rig.back(); }

    @Test public void cameraWithADeadMicrophone() throws Exception { dead(true); }

    @Test public void screenWithADeadMicrophone() throws Exception { dead(false); }

    @Test public void cameraMicrophoneThatComesBack() throws Exception { comesBack(true); }

    @Test public void screenMicrophoneThatComesBack() throws Exception { comesBack(false); }

    /** Recording without sound was the person's own choice: not a word about it. */
    @Test public void noSoundWanted() throws Exception {
        rig.sound(false);
        MicReader.forTest = MicReader.DEAD;
        film(true, 18);
        assertEquals("nothing to say", "nothing", rig.heard());
        assertTrue("there is film", TakeRig.track(rig.take(), "video/")[0] > 20);
        assertEquals("and no sound track", 0, TakeRig.track(rig.take(), "audio/")[0], 0);
    }

    /**
     * The owner's report, 1-1: with a take going on behind it, the app in front heard nothing. Android gives a microphone that
     * counts as private to nobody else, and the camera's does unless told otherwise. Only Android 11 and later can be told.
     */
    @Test public void theMicrophoneIsNotKeptFromOtherApps() {
        android.media.AudioRecord mic = com.fadcam.media.Microphone.open(androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().getTargetContext(), 48_000, 1, null, false);
        try {
            assertTrue("other apps hear silence while it records", android.os.Build.VERSION.SDK_INT < 30 || !mic.isPrivacySensitive());
        } finally {
            mic.release();
        }
    }

    /** An ordinary take, in a quiet room: not a word either. */
    @Test public void aWorkingMicrophone() throws Exception {
        film(true, 15);
        assertFalse("it was called dead: " + rig.heard(), rig.said(R.string.mic_gives_nothing));
        assertTrue("sound to the end", TakeRig.track(rig.take(), "audio/")[1] > 8);
    }

    /** The same for the screen; it also shows that this phone's encoder takes the screen recorder's settings at all. */
    @Test public void screenWithAWorkingMicrophone() throws Exception {
        film(false, 15);
        assertNotNull("the screen was not recorded at all", rig.take());
        assertTrue("there is film", TakeRig.track(rig.take(), "video/")[0] > 5);
        assertFalse("it was called dead: " + rig.heard(), rig.said(R.string.mic_gives_nothing));
        assertTrue("sound to the end", TakeRig.track(rig.take(), "audio/")[1] > 8);
    }

    private void dead(boolean camera) throws Exception {
        MicReader.forTest = MicReader.DEAD;
        film(camera, 20);
        File f = rig.take();
        assertNotNull("the take is gone", f);
        double[] film = TakeRig.track(f, "video/");
        assertTrue("the film was lost with the sound: " + film[0] + " pictures", film[0] > 5);
        assertTrue("the film is there to the end: " + film[1] + " s", film[1] > 10);
        assertTrue("nobody was told: " + rig.heard(), rig.said(R.string.mic_gives_nothing));
        assertTrue("nor at the end: " + rig.heard(), rig.said(R.string.mic_gave_nothing));
        assertTrue("it was not opened again", MicReader.reopenedForTest >= 2);
    }

    private void comesBack(boolean camera) throws Exception {
        MicReader.forTest = MicReader.DEAD_UNTIL_REOPENED;
        film(camera, 20);
        File f = rig.take();
        assertNotNull("the take is gone", f);
        // Twice when the emulator's sound service dies while the microphone opens (it does now and then).
        assertTrue("opened again: " + MicReader.reopenedForTest, MicReader.reopenedForTest == 1 || MicReader.reopenedForTest == 2);
        assertTrue("the film is there: " + TakeRig.track(f, "video/")[0], TakeRig.track(f, "video/")[0] > 5);
        assertTrue("the sound goes on to the end: " + TakeRig.track(f, "audio/")[1], TakeRig.track(f, "audio/")[1] > 10);
        assertFalse("told, though it mended itself: " + rig.heard(), rig.said(R.string.mic_gives_nothing));
    }

    private void film(boolean camera, int seconds) {
        if (camera) rig.camera(true); else rig.screen(true);
        SystemClock.sleep(seconds * 1000L);
        if (!camera) moveTheScreen();
        if (camera) rig.camera(false); else rig.screen(false);
        SystemClock.sleep(12_000);
    }

    /** A still screen sends no pictures; this gives the end of the recording one. */
    private void moveTheScreen() {
        rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
        SystemClock.sleep(1500);
        rig.ins.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(1000);
    }
}
