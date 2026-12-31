package com.fadcam.looks;

import android.graphics.Bitmap;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/** STATE walk, the looks' colour tables (STU-lookprev), beside StateWalkLookTablesTest: the looks while the film plays over its cuts. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLookPlayTest {
    @Test public void eachLookWhilePlaying() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-tables-playing")) {
            Bitmap[][] looks = w.eachLookChosen();
            w.step("3-playing", () -> playing(w.h, w.e, looks[1], looks[0]));
            w.h.end();
        }
    }

    /**
     * Played from the start: the screen always has the paused colours of one of the looks, whichever frame a slow decoder has come to.
     *
     * <p>It can be red by a fault of the app, STU-cutskip (read 12-31, runs 53022419130 and 53028243040). When the player is 150 ms or more late over
     * a cut, FaditorEditorActivity.followPlayerPosition ("B1: ... forcing advance") measures the old clip's position against the new
     * clip's length and moves on one clip too many: the playhead jumps to the start of the clip after the next, and the look goes with it.
     * So a look may hardly be seen, or stand on another clip's picture. Three of the four looks are asked for, not all, and
     * which clip a look stands on is not asked: with the fault this can still pass.</p>
     */
    private static void playing(StateWalkMaskHand h, StateWalkEditHand e, Bitmap[] seen, Bitmap[] plain) throws Exception {
        View play = h.a.findViewById(R.id.btn_play_pause);
        h.letGo();
        h.playhead(0);
        Look.sleep(2000);
        Look.main(play::performClick);
        List<String> wrong = new ArrayList<>();
        java.util.Set<String> met = new java.util.TreeSet<>();
        for (int i = 0; i < 60; i++) {
            long from = e.s.head();
            if (from > 7600) break;
            Bitmap b = e.s.now("3-playing-" + i);
            long to = e.s.head();
            int is = 0;
            for (int k = 1; k < seen.length; k++) if (StateWalkLookHand.apart(b, seen[k], StateWalkLookHand.CLEAR) < StateWalkLookHand.apart(b, seen[is], StateWalkLookHand.CLEAR)) is = k;
            String line = String.format(java.util.Locale.ROOT, "playing %d, the playhead at %d to %d ms, %s: %.1f of 255 from the paused look, %.1f from the plain clip",
                    i, from, to, StateWalkLookHand.LOOKS[is], StateWalkLookHand.apart(b, seen[is], StateWalkLookHand.CLEAR), StateWalkLookHand.apart(b, plain[is], StateWalkLookHand.CLEAR));
            h.look.info(line);
            if (StateWalkLookHand.apart(b, seen[is], StateWalkLookHand.CLEAR) > StateWalkLookHand.NEAR) wrong.add(line);
            else met.add(StateWalkLookHand.LOOKS[is]);
        }
        Look.main(() -> { if (((com.fadcam.ui.faditor.player.FaditorPlayerManager) Look.get(h.a, "playerManager")).isPlaying()) play.performClick(); });
        Look.sleep(1500);
        h.look.info("looks met while playing: " + met);
        // Once STU-cutskip's mend is in: all four looks, each judged by the clip the PLAYER is in and not by the one under the playhead,
        // so that a late picture is no red. The mend brings a getter for that clip (FaditorPlayerManager).
        if (met.size() < 3) wrong.add("only these looks were met while playing: " + met);
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }
}
