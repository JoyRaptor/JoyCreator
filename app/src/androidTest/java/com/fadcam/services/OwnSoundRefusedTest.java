package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * CAP-ownsound: Android does not hand over the phone's own sound as a take of the screen begins. The screen is filmed all the same,
 * with silence and never with the microphone instead, and the person is told.
 */
@RunWith(AndroidJUnit4.class)
public class OwnSoundRefusedTest {
    private NoMicrophone m;

    @After public void back() { if (m != null) m.back(); }

    @Test public void refusedOld() throws Exception { refused(true); }

    @Test public void refusedOurs() throws Exception { refused(false); }

    @Test public void slowStartOld() throws Exception { slowStart(true); }

    @Test public void slowStartOurs() throws Exception { slowStart(false); }

    private void refused(boolean old) throws Exception {
        m = new NoMicrophone(old);
        m.t.rig.prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_INTERNAL);
        m.t.allow("RECORD_AUDIO", false);
        m.t.go(false, true);
        m.filming();
        for (int i = 0; i < 4; i++) m.move();
        assertEquals(m.heard(), null, NoMicrophone.wrong(m.end(), true));
        assertTrue("nobody was told: " + m.heard(), m.t.heard("phone_sound_refused"));
    }

    /** A busy phone: it is opened when our page is long gone. Filmed with that sound, or told that it is without. */
    private void slowStart(boolean old) throws Exception {
        m = new NoMicrophone(old);
        m.t.rig.prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_INTERNAL);
        m.watch(8000, true);
        m.t.go(false, true);
        assertTrue("the test came too late", m.wasHeld());
        m.filming();
        for (int i = 0; i < 4; i++) m.move();
        assertEquals(m.heard(), null, NoMicrophone.wrong(m.end(), true));
    }
}
