package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PortalProgramPicTest {
    private static final int N = 128;

    private static int[] box(int from, int to, int color) {
        int[] px = new int[N * N];
        for (int y = from; y < to; y++) for (int x = from; x < to; x++) px[y * N + x] = color;
        return px;
    }

    private static int light(int c) {
        return Math.round(.3f * (c >> 16 & 255) + .59f * (c >> 8 & 255) + .11f * (c & 255));
    }

    @Test public void theEmptyMarginIsFound() {
        PortalProgramPic.Look l = new PortalProgramPic.Look(box(20, 100, 0xFFD97757), N);
        assertEquals(20, l.left);
        assertEquals(99, l.right);
        assertEquals(20, l.top);
        assertEquals(99, l.bottom);
        assertTrue(l.full);
        assertFalse(l.dark);
        assertEquals(0xFFD97757, l.color);
    }

    @Test public void aRoundOneIsNotCutAgain() {
        int[] px = new int[N * N];
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) if (Math.hypot(x - 63.5, y - 63.5) < 63) px[y * N + x] = 0xFF1ED760;
        assertFalse(new PortalProgramPic.Look(px, N).full);
    }

    @Test public void aBlackOneIsDarkAndHasNoColor() {
        PortalProgramPic.Look l = new PortalProgramPic.Look(box(0, N, 0xFF0A0A0A), N);
        assertTrue(l.dark);
        assertEquals(0, l.color);
        assertEquals(0xFF2C254A, PortalProgramPic.Look.tint(0xFF2C254A, l.color, 96));
    }

    @Test public void aFewWhiteLinesDoNotHideTheColor() {
        int[] px = box(0, N, 0xFFFFFFFF);
        for (int y = 0; y < N; y++) for (int x = 0; x < N / 2; x++) px[y * N + x] = 0xFF0078D4;
        assertEquals(0xFF0078D4, new PortalProgramPic.Look(px, N).color);
    }

    @Test public void nothingToSee() {
        assertTrue(new PortalProgramPic.Look(new int[N * N], N).empty());
    }

    /** Light words stay easy to read, and a sign of the very same colour still stands out. */
    @Test public void theKeyStaysDark() {
        for (int c : new int[]{0xFF0078D4, 0xFFFFDD00, 0xFFFFFFFF, 0xFF1ED760, 0xFFD97757, 0xFFFF0033, 0xFF00FFFF, 0xFF001a33}) {
            assertTrue(light(PortalProgramPic.Look.tint(0xFF2C254A, c, 96)) < 90);
            assertTrue(light(PortalProgramPic.Look.tint(0xFF463B75, c, 142)) < 125);
        }
        assertTrue(light(0xFF0078D4) - light(PortalProgramPic.Look.tint(0xFF1B1634, 0xFF0078D4, 52)) > 50);
    }
}
