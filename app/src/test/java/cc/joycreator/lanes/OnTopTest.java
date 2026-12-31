package cc.joycreator.lanes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Where a new lane and a copy's lane go, and that Undo puts every row back. */
public class OnTopTest {

    private static TextOverlayItem put(Timeline tl, String lane, int z, long from, long to) {
        TextOverlayItem o = new TextOverlayItem("x", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        o.setLayerId(lane);
        o.setTimeRange(from, to);
        tl.addTextOverlay(o);
        if (z != 0) tl.getOrCreateTrackFlags(lane).zIndex = z;
        return o;
    }

    private static List<String> rows(Timeline tl) {
        List<String> out = new ArrayList<>();
        for (Track t : tl.getVisualBand()) out.add(t.getId());
        return out;
    }

    private static String copy(Timeline tl, TextOverlayItem of) {
        return OnTop.laneForCopy(tl, of.getId(), of.getStartMs(), of.getEndMs(), TrackKind.TEXT, "Text");
    }

    @Test public void aNewLaneIsTheTopRow() {
        Timeline tl = new Timeline();
        put(tl, "a", 5, 0, 1000);
        String made = OnTop.newLane(tl, TrackKind.LAYER, "Lane");
        assertEquals(made, rows(tl).get(0));
    }

    @Test public void aCopyGoesOnTheFreeRowAbove() {
        Timeline tl = new Timeline();
        put(tl, "up", 2, 2000, 3000);
        TextOverlayItem o = put(tl, "own", 1, 0, 1000);
        put(tl, "low", 0, 2000, 3000);
        OnTop.Rows before = new OnTop.Rows(tl);
        assertEquals("up", copy(tl, o));
        assertFalse(before.grew());
    }

    @Test public void withoutRoomAboveANewRowGoesInJustThereAndNeverUnder() {
        Timeline tl = new Timeline();
        put(tl, "top", 0, 0, 1000);      // three rows that share one place
        put(tl, "up", 0, 0, 1000);
        TextOverlayItem o = put(tl, "own", 0, 0, 1000);
        put(tl, "low", 0, 2000, 3000);   // free, and under the original
        assertEquals(List.of("top", "up", "own", "low"), rows(tl));
        OnTop.Rows before = new OnTop.Rows(tl);
        String made = copy(tl, o);
        put(tl, made, 0, 0, 1000);
        assertTrue(before.grew());
        assertEquals(List.of("top", "up", made, "own", "low"), rows(tl));
        Runnable again = before.again(), back = before.back();
        tl.removeTextOverlay(tl.getTextOverlays().get(4));
        back.run();
        assertEquals(List.of("top", "up", "own", "low"), rows(tl));
        assertTrue(tl.getAllTrackFlags().isEmpty());
        again.run();
        assertEquals(List.of("top", "up", made, "own", "low"), rows(tl));
    }

    @Test public void lockedAndHiddenRowsTakeNothing() {
        Timeline tl = new Timeline();
        put(tl, "up", 2, 2000, 3000);
        TextOverlayItem o = put(tl, "own", 1, 0, 1000);
        tl.getOrCreateTrackFlags("up").locked = true;
        String made = copy(tl, o);
        assertEquals(List.of("up", made, "own"), rows(tl));
        tl.getOrCreateTrackFlags(made).hidden = true;
        String second = copy(tl, o);
        assertEquals(List.of("up", made, second, "own"), rows(tl));
    }

    @Test public void lanesAreFoundWhereTheyLie() {
        Timeline tl = new Timeline();
        put(tl, "a", 1, 0, 1000);
        put(tl, "b", 4, 0, 1000);
        List<String> ask = new ArrayList<>(List.of("a", "b"));
        ask.add(null);
        int[] at = OnTop.rows(tl, tl.getVisualBand(), ask);
        assertEquals(1, at[0]);
        assertEquals(0, at[1]);
        assertEquals(2, at[2]);   // the empty text lane lies under both
    }
}