package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The live screen's bar: when it is there, and which touches bring it back. */
public class PortalBarTest {

    @Test public void hidesThreeSecondsAfterItsLastTouch() {
        PortalBar bar = new PortalBar(0, 0);
        bar.show(1000);
        assertFalse(bar.tick(3999));
        assertTrue(bar.tick(4000));
        assertFalse(bar.shown());
    }

    @Test public void workingOnTheScreenHidesAtOnceButNotWhileHeld() {
        PortalBar bar = new PortalBar(0, 0);
        bar.wrong(true, 0);
        assertFalse(bar.work());
        assertEquals(-1, bar.dueIn(9000));
        bar.wrong(false, 9000);
        assertEquals(PortalBar.STAY_MS, bar.dueIn(9000));
        bar.reader(true, 9000);
        assertFalse(bar.tick(99_000));
        bar.reader(false, 99_000);
        bar.open(true, 99_000);
        assertFalse(bar.work());
        bar.open(false, 99_000);
        assertTrue(bar.work());
    }

    @Test public void backClosesTheListThenShowsThenLeaves() {
        PortalBar bar = new PortalBar(0, 0);
        bar.open(true, 0);
        assertEquals(PortalBar.Back.CLOSED, bar.back(0));
        bar.work();
        assertEquals(PortalBar.Back.SHOWED, bar.back(0));
        assertEquals(PortalBar.Back.LEAVE, bar.back(1));
    }

    @Test public void theHintIsSaidTwice() {
        PortalBar bar = new PortalBar(0, 0);
        assertTrue(bar.hint());
        assertTrue(bar.hint());
        assertFalse(bar.hint());
        assertFalse(new PortalBar(2, 0).hint());
    }

    private static PortalSight sight(int w, int h) {
        PortalSight sight = new PortalSight(new PortalSight.Out() {
            @Override public void point(double u, double v) { }

            @Override public void button(String name, boolean down) { }

            @Override public void scroll(int dx, int dy) { }

            @Override public void moved() { }
        }, 1);
        sight.view(w, h);
        sight.picture(1600, 900);
        return sight;
    }

    private static PortalBar.Black.Where at(PortalSight s, double x, double y) {
        return PortalBar.Black.where(x, y, s.left(), s.top(), s.width(), s.height(), 16);
    }

    private static boolean tap(PortalSight s, double x, double y) {
        PortalBar.Black black = new PortalBar.Black();
        black.start(at(s, x, y), x, y, 0);
        return black.up(at(s, x, y), x, y, 100, 8, 300);
    }

    @Test public void aTapOnTheBlackCountsButNotANearMiss() {
        PortalSight upright = sight(400, 800);                  // the picture: y 287.5 to 512.5
        assertTrue(tap(upright, 200, 100));
        assertTrue(tap(upright, 200, 700));
        assertFalse(tap(upright, 200, 280));
        assertEquals(PortalBar.Black.Where.NEAR, at(upright, 200, 280));
        assertFalse(tap(upright, 200, 400));
        PortalSight sideways = sight(800, 360);                 // the picture: x 80 to 720
        assertTrue(tap(sideways, 30, 180));
        assertTrue(tap(sideways, 770, 180));
        assertFalse(tap(sideways, 70, 180));
        assertFalse(tap(sideways, 400, 5));
        assertTrue(PortalBar.Black.room(sideways.left(), sideways.top(), 16));
        sideways.zoomAt(2, 400, 180);                           // zoomed, it fills the screen: no black
        assertFalse(tap(sideways, 30, 180));
        assertFalse(PortalBar.Black.room(sideways.left(), sideways.top(), 16));
    }

    @Test public void aDragAHoldOrASecondFingerIsNoTap() {
        PortalBar.Black black = new PortalBar.Black();
        PortalBar.Black.Where on = PortalBar.Black.Where.BLACK;
        black.start(on, 10, 10, 0);
        black.spoil();                                          // a second finger
        assertFalse(black.up(on, 10, 10, 50, 8, 300));
        black.start(on, 10, 10, 0);
        black.move(10, 40, 8);
        assertFalse(black.up(on, 10, 10, 50, 8, 300));
        black.start(on, 10, 10, 0);
        assertFalse(black.up(on, 10, 10, 900, 8, 300));
        black.start(on, 10, 10, 0);
        assertFalse(black.up(PortalBar.Black.Where.NEAR, 12, 10, 50, 8, 300));
    }

    @Test public void aTapShowsThenHides() {
        PortalBar bar = new PortalBar(0, 0);
        assertTrue(bar.tap(true, 0));
        assertFalse(bar.tap(false, 0));
        assertTrue(bar.shown());
    }

    @Test public void onlyADownwardPullFromTheTopIsTaken() {
        PortalBar.Pull pull = new PortalBar.Pull();
        pull.start(100, 5, 32, false);
        assertEquals(PortalBar.Pull.Say.WAIT, pull.move(103, 9, 8, 24));
        assertFalse(pull.taken());                              // lifted here it is an exact tap
        assertEquals(PortalBar.Pull.Say.TAKE, pull.move(101, 18, 8, 24));
        assertEquals(PortalBar.Pull.Say.SHOW, pull.move(101, 40, 8, 24));
        assertEquals(PortalBar.Pull.Say.MINE, pull.move(300, 200, 8, 24));
        assertTrue(pull.taken());

        pull.start(100, 5, 32, false);                          // sideways: the computer's drag
        assertEquals(PortalBar.Pull.Say.PASS, pull.move(130, 8, 8, 24));
        assertEquals(PortalBar.Pull.Say.PASS, pull.move(130, 80, 8, 24));

        pull.start(100, 50, 32, false);                         // not the top edge
        assertEquals(PortalBar.Pull.Say.PASS, pull.move(100, 90, 8, 24));
        pull.start(100, 5, 32, true);                           // the bar is already out
        assertEquals(PortalBar.Pull.Say.PASS, pull.move(100, 90, 8, 24));
    }
}
