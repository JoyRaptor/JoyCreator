package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, the last frame at the end of every kind of last clip (STU-pauseshift): at another speed, looped, there and back, and held on its
 * last picture; on the screen after a jump to the end and played out, and saved. Alone in the film the clip is the older player's, unless it
 * loops; behind another it is the newer one's. A clip that only runs backward there is none: backward is the way back of there-and-back.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmEndEveryKindTest {
    private final StateWalkFilmEndHand w = new StateWalkFilmEndHand();

    private void ends(String name, String clips, StateWalkFilmEndHand.Change change) throws Exception {
        w.walk("walk-end-kind-" + name, () -> {
            w.open(name, clips, change);
            long end = w.total();
            w.h.look.info(name + ": " + w.e.s.told() + ", the newer player " + ((com.fadcam.ui.faditor.player.FaditorPlayerManager) Look.get(w.h.a, "playerManager")).isGapless());
            w.jumped(name + "-jumped", end, end - 3);   // at half speed, 1 ms before the end is rounded to the frame after the last
            w.playedOut(name + "-played-out", Math.max(0, end - 900), end - 3);
            w.saved(name, end - 3);
        });
    }

    private static void loops(Clip c, int mode, long after) {
        c.setLoopMode(mode);
        c.setLoopAfterMs(after);
    }

    @Test public void fastAlone() throws Exception { ends("fast-alone", "A2000", c -> c.setSpeedMultiplier(2f)); }

    @Test public void slowAlone() throws Exception { ends("slow-alone", "A1000", c -> c.setSpeedMultiplier(0.5f)); }

    @Test public void fastBehindAnother() throws Exception { ends("fast-behind", "B1000 A2000", c -> c.setSpeedMultiplier(2f)); }

    @Test public void slowBehindAnother() throws Exception { ends("slow-behind", "B1000 A1000", c -> c.setSpeedMultiplier(0.5f)); }

    @Test public void looped() throws Exception { ends("loop", "A1500", c -> loops(c, Clip.LOOP_MODE_NORMAL, 1500)); }

    @Test public void thereAndBack() throws Exception { ends("there-and-back", "A1500", c -> loops(c, Clip.LOOP_MODE_PING_PONG, 1500)); }

    @Test public void heldOnItsLast() throws Exception { ends("held", "A1500", c -> loops(c, Clip.LOOP_MODE_STILL, 1500)); }
}
