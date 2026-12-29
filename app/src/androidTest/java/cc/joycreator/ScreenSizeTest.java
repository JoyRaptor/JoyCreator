package cc.joycreator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import org.junit.AssumptionViolatedException;
import org.junit.Test;

/** No command reaches the screen here: the shell is a stand-in. */
public class ScreenSizeTest {
    private static final ScreenSize.Shell LOWERED = c ->
            c.equals("wm size") ? "Physical size: 1440x2960\nOverride size: 1080x2220\n" : "Physical density: 420\n";

    @Test public void aRealPhoneIsNeverResized() {
        assertThrows(AssumptionViolatedException.class, () -> ScreenSize.filter("wm size 720x1280", false, LOWERED));
        assertThrows(AssumptionViolatedException.class, () -> ScreenSize.filter("wm density 360", false, LOWERED));
        assertNull("a clean-up's reset runs nothing", ScreenSize.filter("wm size reset", false, LOWERED));
        assertNull(ScreenSize.filter("wm density reset", false, LOWERED));
        assertEquals("asking is fine", "wm size", ScreenSize.filter("wm size", false, LOWERED));
    }

    @Test public void anEmulatorGetsItsOldOverrideBack() {
        assertNull("nothing changed yet: an override already there stays", ScreenSize.filter("wm size reset", true, LOWERED));
        assertEquals("wm size 720x1480", ScreenSize.filter("wm size 720x1480", true, LOWERED));
        ScreenSize.filter("wm size 540x1110", true, c -> "Override size: 720x1480");   // the second change is not "before"
        assertEquals("wm size 1080x2220", ScreenSize.filter("wm size reset", true, LOWERED));
        assertEquals("wm density 210", ScreenSize.filter("wm density 210", true, LOWERED));
        assertEquals("there was none: back to the factory", "wm density reset", ScreenSize.filter("wm density reset", true, LOWERED));
    }
}
