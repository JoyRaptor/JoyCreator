package cc.joycreator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import org.junit.AssumptionViolatedException;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    private static Map<String, String> of(String... pairs) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put(pairs[i], pairs[i + 1]);
        return m;
    }

    /** Whatever is found, and even with notes that could not be there: no command for a real phone. */
    @Test public void aRealPhoneIsOnlyReadAtTheStart() {
        ScreenSize.Start s = ScreenSize.atStart(false, of("size", "reset", "density", "420", "rotation", "free"),
                of("size", "1080,2220", "density", "360", "rotation", "1"));
        assertEquals("no command", 0, s.run.size());
        assertEquals("each is said", 3, s.say.size());
        s = ScreenSize.atStart(false, of("size", "reset"), of());
        assertEquals(0, s.run.size());
        assertEquals("nothing looks changed: nothing is said", 0, s.say.size());
    }

    @Test public void anEmulatorIsPutBackAtTheStart() {
        ScreenSize.Start s = ScreenSize.atStart(true, of("size", "1080x2220", "density", "reset", "rotation", "free"), of("size", "960,540"));
        assertEquals("[wm size 1080x2220, settings delete global joy_tests_was_size, wm density reset, settings delete global joy_tests_was_density, "
                + "wm user-rotation free, wm set-user-rotation free, settings delete global joy_tests_was_rotation]", s.run.toString());
        assertEquals("and says so", 3, s.say.size());
        s = ScreenSize.atStart(true, of("size", "null"), of("size", "1080,2220"));
        assertEquals("the run's own size, no test's: left", 0, s.run.size());
        assertEquals(1, s.say.size());
        assertEquals("an untouched one: not a word", 0, ScreenSize.atStart(true, of(), of()).say.size());
    }

    /** The note is there before the change and gone with the clean-up, and a real phone never gets one. */
    @Test public void whatIsChangedIsNoted() {
        List<String> ran = new ArrayList<>();
        ScreenSize.Shell sh = c -> { ran.add(c); return LOWERED.run(c); };
        ScreenSize.filter("wm size 960x540", true, sh);
        ScreenSize.filter("wm size 540x960", true, sh);
        assertEquals("[wm size, settings put global joy_tests_was_size 1080x2220]", ran.toString());
        ran.clear();
        ScreenSize.filter("wm size reset", true, sh);
        assertEquals("[settings delete global joy_tests_was_size]", ran.toString());
        ran.clear();
        assertEquals("wm user-rotation lock 1", ScreenSize.filter("wm user-rotation lock 1", true, sh));
        ScreenSize.filter("wm set-user-rotation free", true, sh);
        assertEquals("[settings put global joy_tests_was_rotation free, settings delete global joy_tests_was_rotation]", ran.toString());
        ran.clear();
        assertEquals("as before on a phone", "wm user-rotation lock 1", ScreenSize.filter("wm user-rotation lock 1", false, sh));
        ScreenSize.filter("wm size reset", false, sh);
        assertEquals("no note on a phone", "[]", ran.toString());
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
