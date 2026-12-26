package cc.joycreator.portal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PortalPlayingTest {

    private static PortalPlaying.Said said(String title, boolean playing, long position, long at) {
        return new PortalPlaying.Said(title, "artist", playing, position, 200_000, at);
    }

    @Test
    public void timePassingIsNoNewsButAJumpIs() {
        PortalPlaying.Said first = said("song", true, 10_000, 1_000);
        assertTrue(first.newsAfter(null));
        assertFalse(said("song", true, 40_300, 31_000).newsAfter(first));
        assertTrue(said("song", true, 90_000, 31_000).newsAfter(first));
        assertTrue(said("song", false, 40_000, 31_000).newsAfter(first));
        assertTrue(said("other", true, 40_000, 31_000).newsAfter(first));
    }

    @Test
    public void aPausedPlayerStandsStill() {
        PortalPlaying.Said paused = said("song", false, 10_000, 1_000);
        assertFalse(said("song", false, 10_000, 900_000).newsAfter(paused));
        assertTrue(said("song", false, 50_000, 900_000).newsAfter(paused));
    }
}
