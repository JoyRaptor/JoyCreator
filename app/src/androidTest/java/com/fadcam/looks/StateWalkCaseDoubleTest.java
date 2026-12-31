package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, a title changed with its drawer open (row 382): after a touch of the case button the picture shows the old words or the
 * new ones, never both. The title is drawn by the effects chain until the change and by its own view after it, and the chain's next
 * picture takes up to some seconds on the emulator, so there the moment between the two can be looked at.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkCaseDoubleTest {
    private static final String CASE = "Letter case: %s. Tap to change.";
    private static final String[] CASES = {"Normal case", "Capitalise first letters", "All caps", "Small caps", "Normal case"};
    /** Run 52957268643: a clean look is at most 9 points from the old words or the new, a doubled one 75 to 381. */
    private static final int LOOKS = 16, MOST = 40;

    /** Points white in one of the two and not in the other, where the title is. */
    private static int apart(Bitmap a, Bitmap b) {
        int n = 0;
        for (int y = Math.round(0.3f * StateWalkTitleHand.H); y < 0.7f * StateWalkTitleHand.H; y++) for (int x = 0; x < StateWalkTitleHand.W; x++) {
            if (StateWalkTitleHand.isWhite(a.getPixel(x, y)) != StateWalkTitleHand.isWhite(b.getPixel(x, y))) n++;
        }
        return n;
    }

    @Test public void neverBoth() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-case-double")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            com.fadcam.ui.faditor.model.FaditorProject project = StateWalkTitleHand.films("case double", 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(project);
            TextOverlayItem o = t.addTitle(500, "the wide river");
            int[] compared = {0};
            for (int c = 1; c < CASES.length; c++) {
                String was = CASES[c - 1], is = CASES[c];
                h.playhead(600);
                t.drawer(o, 0.5f, 0.5f, "Text");
                Look.sleep(3000);
                Bitmap old = h.glance();
                h.pressInDrawer(String.format(CASE, was));
                List<Bitmap> seen = new ArrayList<>();
                for (int i = 0; i < LOOKS; i++) { seen.add(h.glance()); Look.sleep(300); }
                Look.sleep(12000);
                Bitmap now = h.glance();
                h.look.want(String.format(CASE, is), 5000);
                t.save(old, c + "-old");
                t.save(now, c + "-new");
                int all = apart(old, now), worst = 0, at = -1;
                StringBuilder said = new StringBuilder();
                for (int i = 0; i < LOOKS; i++) {
                    int a = apart(seen.get(i), old), b = apart(seen.get(i), now);
                    said.append(a).append('/').append(b).append(' ');
                    if (Math.min(a, b) > worst) { worst = Math.min(a, b); at = i; }
                }
                if (at >= 0) t.save(seen.get(at), c + "-worst-" + at);
                h.look.info(is + ": old and new are " + all + " points apart; each look from the old/from the new: " + said);
                int most = worst, look = at;
                // All caps and Small caps can stand close together: too little apart says nothing.
                if (all > 120) {
                    compared[0]++;
                    h.look.step(c + "-never-both", () -> {
                        if (most > MOST) throw new AssertionError(is + ": look " + look + " is neither the old words nor the new, " + most + " points of " + all);
                    });
                }
                Bitmap open = now;
                Bitmap closed = h.preview(600, c + "-closed");
                h.look.step(c + "-open-is-closed", () -> {
                    int off = apart(open, closed);
                    h.look.info(is + ": the open drawer's words are " + off + " points from the closed preview's");
                    if (StateWalkTitleHand.white(open, 0.3f, 0.7f) > 1.25f * StateWalkTitleHand.white(closed, 0.3f, 0.7f)) throw new AssertionError(is + ": more white with the drawer open");
                });
            }
            h.look.step("enough-compared", () -> { if (compared[0] < 3) throw new AssertionError(compared[0] + " changes compared"); });
            h.end();
        }
    }
}
