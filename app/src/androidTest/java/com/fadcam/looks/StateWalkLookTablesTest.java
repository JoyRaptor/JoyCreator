package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Method;

/**
 * STATE walk, the looks' colour tables (STU-lookprev), beside StateWalkFilterTest, which has Warm: the preview draws the table the film
 * draws, for every other look that has one, paused and scrubbed. Playing: StateWalkLookPlayTest. A cropped clip, a still, half the
 * strength, effect cards: StateWalkLookShapesTest. A look and the sliders: StateWalkLookOrderTest.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLookTablesTest {
    @Test public void eachLookIsInTheFilmAsInThePreview() throws Exception {
        try (StateWalkLookHand w = new StateWalkLookHand("walk-tables")) {
            Bitmap[] seen = w.eachLookChosen()[1];
            for (int i : new int[]{2, 1}) {
                String look = StateWalkLookHand.LOOKS[i];
                long at = StateWalkLookHand.AT[i];
                w.step("2-scrubbed-to-" + look, () -> {
                    w.h.letGo();
                    w.h.playhead(at + 1700);                       // in the next clip, which has another look
                    for (long ms = at + 1600; ms >= at; ms -= 100) { scrub(w.e, ms); Look.sleep(40); }
                    Look.sleep(3000);
                    w.near("scrubbed to " + look, w.e.s.now("2-scrubbed-" + look), seen[i], StateWalkLookHand.CLEAR);
                });
            }
            String film = w.export();
            for (int i = 0; i < seen.length; i++) w.film(film, "4-" + StateWalkLookHand.LOOKS[i], StateWalkLookHand.AT[i], seen[i]);
            w.h.end();
        }
    }

    /** What a finger on the timeline does. */
    private static void scrub(StateWalkEditHand e, long ms) {
        EditorTimelineView t = e.s.strip();
        Look.main(() -> {
            try {
                Method m = EditorTimelineView.class.getDeclaredMethod("updatePlayheadFromX", float.class, long.class);
                m.setAccessible(true);
                m.invoke(t, t.getWidth() / 2f, ms);
            } catch (ReflectiveOperationException x) { throw new AssertionError(x); }
        });
    }
}
