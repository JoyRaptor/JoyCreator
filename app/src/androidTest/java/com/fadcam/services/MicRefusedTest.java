package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.pm.ServiceInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * CAP-micrefused: Android refuses the microphone as a take of the screen begins. The screen is filmed all the same, with silence,
 * and the person is told; when the microphone can be had again, so can the sound. And it is not refused for want of a word: the
 * service says that it uses the microphone before it opens it.
 */
@RunWith(AndroidJUnit4.class)
public class MicRefusedTest {
    private static final int MIC = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE, SCREEN = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
    private NoMicrophone m;

    @After public void back() { if (m != null) m.back(); }

    @Test public void onceOld() throws Exception { once(true); }

    @Test public void onceOurs() throws Exception { once(false); }

    @Test public void toTheEndOld() throws Exception { toTheEnd(true); }

    @Test public void toTheEndOurs() throws Exception { toTheEnd(false); }

    @Test public void noPermissionOld() throws Exception { noPermission(true); }

    @Test public void noPermissionOurs() throws Exception { noPermission(false); }

    @Test public void notWantedOld() throws Exception { notWanted(true); }

    @Test public void notWantedOurs() throws Exception { notWanted(false); }

    @Test public void slowStartOld() throws Exception { slowStart(true); }

    @Test public void slowStartOurs() throws Exception { slowStart(false); }

    /** Refused at the start, by Android's own switch, as the log of the lost take had it; then given back. */
    private void once(boolean old) throws Exception {
        m = new NoMicrophone(old);
        m.t.allow("RECORD_AUDIO", false);
        m.t.go(false, true);
        boolean began = m.filming();
        m.move();
        boolean told = m.told();
        m.t.allow("RECORD_AUDIO", true);
        boolean back = began && m.soundIsBack();
        m.move();
        films(m.end(), true);
        assertTrue("nobody was told", told);
        assertTrue("the sound did not come back", back);
    }

    private void toTheEnd(boolean old) throws Exception {
        m = new NoMicrophone(old);
        m.t.allow("RECORD_AUDIO", false);
        m.t.go(false, true);
        m.filming();
        for (int i = 0; i < 3; i++) m.move();
        boolean told = m.told();
        films(m.end(), true);
        assertTrue("nobody was told", told);
    }

    /** Never asked for the microphone's kind: Android 14 and newer end a service that does so without the permission. */
    private void noPermission(boolean old) throws Exception {
        m = new NoMicrophone(old);
        m.watch(500, false);
        m.t.go(false, true);
        assertTrue("the test came too late", m.wasHeld());
        m.filming();
        for (int i = 0; i < 4; i++) m.move();
        int later = TakeTrouble.service(com.fadcam.fadrec.services.ScreenRecordingService.class).getForegroundServiceType();
        films(m.end(), false);
        assertTrue("nobody was told: " + m.heard(), m.t.heard("mic_not_allowed"));
        assertEquals("the microphone's kind was asked for without the permission", 0, (m.uses | later) & MIC);
    }

    /** A take without sound never touches the microphone. */
    private void notWanted(boolean old) throws Exception {
        m = new NoMicrophone(old);
        m.t.rig.prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_NONE);
        m.watch(0, true);
        m.t.go(false, true);
        m.filming();
        for (int i = 0; i < 4; i++) m.move();
        int later = TakeTrouble.service(com.fadcam.fadrec.services.ScreenRecordingService.class).getForegroundServiceType();
        films(m.end(), false);
        // a slow machine gives no picture at first, and the recorder begins again: that is no word about the sound
        assertFalse("nothing is missing: " + m.heard(), m.heard().contains("mic_"));
        assertEquals("the microphone's kind was asked for", SCREEN, m.uses | later);
    }

    /** The phone is busy: when the microphone is opened our page is long gone. */
    private void slowStart(boolean old) throws Exception {
        m = new NoMicrophone(old);
        m.watch(8000, true);
        m.t.go(false, true);
        assertTrue("the test came too late", m.wasHeld());
        m.filming();
        for (int i = 0; i < 4; i++) m.move();
        films(m.end(), true);
        assertTrue("the microphone was opened before the service said that it uses it: " + m.uses, m.uses != -1 && (m.uses & MIC) != 0);
        assertFalse("there was no sound: " + m.heard(), m.t.heard("mic_gives_nothing") || m.t.heard("mic_switched_off"));
    }

    /**
     * Newer Android does not let a service say so that is not in front, and throws. Then the microphone is refused too. When both can
     * be had again, the service has to say it once more, or there is still no sound.
     */
    @Test public void kindRefusedOld() throws Exception {
        m = new NoMicrophone(true);
        assumeTrue("SKIPPED: today's app does not ask before it opens the microphone", NoMicrophone.typeRefused(true));
        m.watch(8000, true);
        m.t.go(false, true);
        assertTrue("the test came too late", m.wasHeld());
        m.filming();
        m.move();
        boolean told = m.told();
        NoMicrophone.typeRefused(false);
        boolean back = m.soundIsBack();
        for (int i = 0; i < 2; i++) m.move();
        films(m.end(), true);
        if (!told && com.fadcam.media.MicReader.reopenedForTest == 0) gaveItAllTheSame();
        assertTrue("nobody was told", told);
        assertTrue("the sound did not come back", back);
    }

    /** Android 14 may refuse the kind and give the microphone all the same. Then there is nothing to tell, unless it gives zeros. */
    private void gaveItAllTheSame() throws Exception {
        int heard = m.loudest();
        m.t.go(false, true);
        assertTrue("the second take does not begin", m.t.until(25, () -> m.t.rig.fresh().size() == 2 && m.t.rig.take().length() > 5000));
        for (int i = 0; i < 2; i++) m.move();
        m.end();
        int allowed = m.loudest();
        assertTrue("SILENCE, and nobody was told: the loudest sample is " + heard + ", with the kind allowed it is " + allowed, heard > 2 || allowed <= 2);
        assumeTrue("SKIPPED: this Android gave the microphone without its kind, loudest sample " + heard + "; with it " + allowed, false);
    }

    private void films(List<TakeTrouble.Piece> all, boolean sound) {
        assertEquals(m.heard(), null, NoMicrophone.wrong(all, sound));
    }
}
