package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;

public class PortalInkTest {
    private static final int GRAY_A_BIT_LIGHT = 0xFF7D7D7D, GRAY_A_BIT_DARK = 0xFF717171;
    private final PortalInk ink = new PortalInk();

    private void page(int left, int right) {
        int[] all = new int[100];
        for (int i = 0; i < 100; i++) all[i] = i % 10 < 5 ? left : right;
        ink.behind(all, 10, 10, 0, 0, 100, 100);
    }

    private void is(PortalInk.Tone t, float x, float dark, float rim) {
        ink.judge(t, x, 50, 20, 20);
        t.ease(1);
        assertEquals(dark, t.dark, 0);
        assertEquals(rim, t.rim, 0);
    }

    @Test public void blackOnWhiteWhiteOnBlackAndARimOnTheEdge() {
        page(0xFFFFFFFF, 0xFF101010);
        is(new PortalInk.Tone(), 20, 1, 0);
        is(new PortalInk.Tone(), 80, 0, 0);
        is(new PortalInk.Tone(), 50, 0, 1);
    }

    @Test public void theWallBesideThePictureIsDark() {
        page(0xFFFFFFFF, 0xFFFFFFFF);
        is(new PortalInk.Tone(), 300, 0, 0);
        ink.behind(null, 0, 0, 0, 0, 0, 0);
        is(new PortalInk.Tone(), 20, 0, 0);
    }

    @Test public void aPictureThatSlidAwayLeavesTheWall() {
        PortalInk.Tone t = new PortalInk.Tone();
        page(0xFFFFFFFF, 0xFFFFFFFF);
        is(t, 20, 1, 0);
        ink.slid(0, -500, 100, 100);
        is(t, 20, 0, 0);
        ink.slid(0, 0, 100, 100);
        is(t, 20, 1, 0);
    }

    @Test public void middleGrayDoesNotFlicker() {
        PortalInk.Tone t = new PortalInk.Tone();
        page(0xFFFFFFFF, 0xFFFFFFFF);
        is(t, 20, 1, 0);
        page(GRAY_A_BIT_DARK, GRAY_A_BIT_DARK);
        is(t, 20, 1, 0);
        page(0xFF303030, 0xFF303030);
        is(t, 20, 0, 0);
        page(GRAY_A_BIT_LIGHT, GRAY_A_BIT_LIGHT);
        is(t, 20, 0, 0);
    }

    @Test public void mixGoesFromOneToTheOther() {
        assertEquals(0xFFFFFFFF, PortalInk.mix(0xFFFFFFFF, 0xFF121214, 0));
        assertEquals(0xFF121214, PortalInk.mix(0xFFFFFFFF, 0xFF121214, 1));
        assertEquals("[128, 128]", Arrays.toString(new int[]{PortalInk.mix(0xFF000000, 0xFFFFFFFF, .5f) & 255,
                PortalInk.mix(0xFF000000, 0xFFFFFFFF, .5f) >> 8 & 255}));
    }
}
