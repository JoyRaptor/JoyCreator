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

    @Test public void aCopyGoesOnTheFreeRowJustUnder() {
        Timeline tl = new Timeline();
        put(tl, "up", 3, 2000, 3000);
        TextOverlayItem o = put(tl, "own", 2, 0, 1000);
        put(tl, "low", 1, 2000, 3000);
        put(tl, "last", 0, 2000, 3000);
        OnTop.Rows before = new OnTop.Rows(tl);
        assertEquals("low", copy(tl, o));
        assertFalse(before.grew());
    }

    @Test public void withoutRoomUnderItANewRowGoesInJustThereAndNotUnderEverything() {
        Timeline tl = new Timeline();
        put(tl, "top", 0, 0, 1000);      // three rows that share one place
        put(tl, "up", 0, 2000, 3000);    // free, and over the original
        TextOverlayItem o = put(tl, "own", 0, 0, 1000);
        put(tl, "low", 0, 0, 1000);
        assertEquals(List.of("top", "up", "own", "low"), rows(tl));
        OnTop.Rows before = new OnTop.Rows(tl);
        String made = copy(tl, o);
        put(tl, made, 0, 0, 1000);
        assertTrue(before.grew());
        assertEquals(List.of("top", "up", "own", made, "low"), rows(tl));
        Runnable again = before.again(), back = before.back();
        tl.removeTextOverlay(tl.getTextOverlays().get(4));
        back.run();
        assertEquals(List.of("top", "up", "own", "low"), rows(tl));
        assertTrue(tl.getAllTrackFlags().isEmpty());
        again.run();
        assertEquals(List.of("top", "up", "own", made, "low"), rows(tl));
    }

    @Test public void lockedAndHiddenRowsTakeNothing() {
        Timeline tl = new Timeline();
        TextOverlayItem o = put(tl, "own", 2, 0, 1000);
        put(tl, "low", 1, 2000, 3000);
        tl.getOrCreateTrackFlags("low").locked = true;
        String made = copy(tl, o);
        assertEquals(List.of("own", made, "low"), rows(tl));
        tl.getOrCreateTrackFlags(made).hidden = true;
        String second = copy(tl, o);
        assertEquals(List.of("own", second, made, "low"), rows(tl));
    }

    @Test public void underTheLowestRowThereIsOneMore() {
        Timeline tl = new Timeline();
        put(tl, "up", 1, 0, 1000);
        TextOverlayItem o = put(tl, "own", 0, 0, 1000);
        String made = copy(tl, o);
        put(tl, made, 0, 0, 1000);
        assertEquals(List.of("up", "own", made), rows(tl));
    }

    /** What the person has not touched keeps its number: Joybot's bench holds every other change against us. */
    @Test public void underTheTextLaneNoOtherRowIsTouched() {
        Timeline tl = new Timeline();
        TextOverlayItem o = put(tl, null, 0, 0, 1000);
        String made = copy(tl, o);
        put(tl, made, 0, 0, 1000);
        assertEquals(List.of("text", made), rows(tl));
        assertTrue(tl.getAllTrackFlags().isEmpty());
    }

    /** Three rows on numbers next to each other, as the person's own pictures have them. */
    @Test public void betweenTwoNeighboursItStillGoesInJustThere() {
        for (TrackKind kind : new TrackKind[]{TrackKind.TEXT, TrackKind.LAYER, TrackKind.SPRITE, TrackKind.ADJUSTMENT}) {
            Timeline tl = new Timeline();
            put(tl, "up", 3, 0, 1000);
            TextOverlayItem o = put(tl, "own", 2, 0, 1000);
            put(tl, "low", 1, 0, 1000);
            String made = OnTop.laneForCopy(tl, o.getId(), 0, 1000, kind, "x");
            put(tl, made, 0, 0, 1000);
            assertEquals(kind.name(), List.of("up", "own", made, "low"), rows(tl));
        }
    }

    @Test public void whereThereIsAGapNoOtherRowIsTouched() {
        Timeline tl = new Timeline();
        put(tl, "up", 4, 0, 1000);
        TextOverlayItem o = put(tl, "own", 3, 0, 1000);
        put(tl, "low", 1, 0, 1000);
        String made = copy(tl, o);
        put(tl, made, 0, 0, 1000);
        assertEquals(List.of("up", "own", made, "low"), rows(tl));
        assertEquals(4, tl.getVisualBand().get(0).getZIndex());
        assertEquals(3, tl.getVisualBand().get(1).getZIndex());
        assertEquals(1, tl.getVisualBand().get(3).getZIndex());
    }

    @Test public void aCopySaysThatItIsOne() {
        java.util.function.BiFunction<String, Integer, String> say = (name, n) -> name + " copy" + (n < 2 ? "" : " " + n);
        assertEquals("Cat copy", CopyName.next("Cat", java.util.Set.of("Cat"), say));
        assertEquals("Cat copy 2", CopyName.next("Cat", java.util.Set.of("Cat", "Cat copy"), say));
        assertEquals("Cat copy 2", CopyName.next("Cat copy", java.util.Set.of("Cat", "Cat copy"), say));
        assertEquals("Cat copy 3", CopyName.next("Cat copy 2", java.util.Set.of("Cat", "Cat copy", "Cat copy 2"), say));
        assertEquals("Cat copy", CopyName.next("Cat", java.util.Set.of("Dog copy"), say));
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