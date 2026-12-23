package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.tapAt;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.ui.HoverRig.C;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** Everything about drawing on the screen, from the fan. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class FanDrawTest extends HoverDrawTest {

    @Override boolean fan() { return true; }

    /** The fan shows no drawing tools while drawing is off, instead of grey ones. */
    @Override @Test @Covers({"D1", "D2"}) public void drawingSwitch() {
        int was = rig.fellThrough;
        rig.stroke(0.2f, 0.25f, 0.7f, 0.25f);
        assertEquals("LOST: before drawing is on, the app below gets the touch", was + 1, rig.fellThrough);
        assertEquals("nothing is drawn while it is off", 0, rig.things().size());
        rig.openMenu();
        assertFalse("no tools while it is off", rig.shown(C.PEN) || rig.shown(C.ERASER));
        rig.drawingOn();
        until("the fan gets out of the way", 3000, () -> !rig.menuOpen());
        rig.openMenu();
        assertTrue("LOST: the tools are there", rig.shown(C.PEN) && rig.shown(C.ERASER));
        was = rig.fellThrough;
        rig.stroke(0.2f, 0.25f, 0.7f, 0.25f);
        assertEquals("LOST: the finger draws", 1, rig.things().size());
        assertEquals("the app below gets nothing while drawing", was, rig.fellThrough);
        assertTrue("LOST: the stroke is red, where the finger was", rig.colourAt(RED, 0.45f, 0.25f));
        rig.press(C.ANNOTATE);
        until("drawing goes off, and the fan with it", 3000, () -> !canvas().isEnabled() && !rig.menuOpen());
        assertTrue("LOST: the drawing stays when drawing goes off", rig.colourAt(RED, 0.45f, 0.25f));
        tapAt(rig.w * 0.4f, rig.h * 0.4f);
        assertEquals("LOST: the app below gets touches again", was + 1, rig.fellThrough);
    }
}
