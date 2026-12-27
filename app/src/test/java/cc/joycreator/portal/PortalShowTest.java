package cc.joycreator.portal;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PortalShowTest {

    @Test public void thePictureKeepsItsLongSideWhenThePhoneIsTurned() {
        int side = PortalShowRules.longSide(1440, 2960, 700);
        assertEquals(1438, side);
        assertArrayEquals(new int[] {700, 1438}, PortalShowRules.fit(1440, 2960, side, 2, 2));
        assertArrayEquals(new int[] {1438, 700}, PortalShowRules.fit(2960, 1440, side, 2, 2));
        assertEquals("never larger than the screen", 800, PortalShowRules.longSide(480, 800, 4000));
        assertArrayEquals(new int[] {704, 1440}, PortalShowRules.fit(1440, 2960, side, 16, 16));
    }

    @Test public void typingGoesWhereTheCursorIs() {
        int[] c = new int[1];
        assertEquals("heyllo", PortalShowRules.typed("hello", 2, 2, "y", c));
        assertEquals(3, c[0]);
        assertEquals("a word is typed over", "one two", PortalShowRules.typed("one xxx", 4, 7, "two", c));
        assertEquals("a lost cursor is the end", "ab", PortalShowRules.typed("a", -1, -1, "b", c));
    }

    @Test public void backspaceTakesAWholeEmoji() {
        int[] c = new int[1];
        assertEquals("hi", PortalShowRules.erased("hi\uD83D\uDE00", 4, 4, false, c));
        assertEquals(2, c[0]);
        assertEquals("", PortalShowRules.erased("", -1, -1, false, c));
        assertEquals("ac", PortalShowRules.erased("abc", 1, 1, true, c));
        assertEquals("c", PortalShowRules.erased("abc", 2, 0, false, c));
    }

    @Test public void theWheelsFingerStaysOnTheScreen() {
        assertArrayEquals(new float[] {500, 300}, PortalShowRules.swipe(500, -200, 1000), .01f);
        assertArrayEquals(new float[] {280, 80}, PortalShowRules.swipe(100, -200, 1000), .01f);
        assertArrayEquals(new float[] {80, 920}, PortalShowRules.swipe(10, 5000, 1000), .01f);
    }
}
