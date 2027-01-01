package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.ui.HoverRig.C;
import com.fadcam.services.NoMicrophone;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

/** CAP-micrefused: a take begun from the widget over another app, by a busy phone: our page is gone when the microphone is opened. */
@RunWith(AndroidJUnit4.class)
public class HoverNoMicTest extends HoverCase {
    private NoMicrophone m;

    @After public void settingsBack() { if (m != null) m.back(); }

    @Test @Covers("R10") public void old() throws Exception { film(true); }

    @Test @Covers("R10") public void ours() throws Exception { film(false); }

    private void film(boolean old) throws Exception {
        m = new NoMicrophone(old);
        m.watch(8000, true);
        rig.openMenu();
        tap(rig.find(C.RECORD));
        assertTrue("the test came too late", m.wasHeld());
        m.filming();
        for (int i = 0; i < 4; i++) m.move();
        assertEquals(m.heard(), null, NoMicrophone.wrong(m.end(), true));
        // a slow machine may say that the end of the film is still being saved
        assertFalse("there was no sound: " + m.heard(), m.heard().contains("mic_"));
    }
}
