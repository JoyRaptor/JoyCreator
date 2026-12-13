import com.fadcam.ui.faditor.layers.LinkGroup;
import com.fadcam.ui.faditor.layers.LinkMember;
import com.fadcam.ui.faditor.layers.LinkedProperty;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.RiderPositions;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.undo.EditActions;
import com.fadcam.ui.faditor.undo.UndoManager;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;

/**
 * Owner 12-13 ("the ripple is killing me"): adding a clip must push the layers over later clips
 * along with them, and undo must put every layer back EXACTLY where it was, against the real
 * Timeline, UndoManager and AddClipAction. Mirrors the editor's performUndo order: open the ripple
 * bracket, undo, close the bracket, then restore the recorded layer positions.
 *
 * Run: bash tools/jvm-harness/run-clipinsert.sh
 */
public class ClipInsertUndoTest {

    static int fails = 0, checks = 0;

    static void check(boolean c, String n) {
        checks++;
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (!c) fails++;
    }

    static void eq(long got, long want, String n) {
        check(got == want, n + "  (got " + got + ", want " + want + ")");
    }

    /** sourceUri stays null: android.jar is compile-only (see AnchorShiftTest). */
    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    static TextOverlayItem overlay(long startMs, long endMs) {
        TextOverlayItem o = new TextOverlayItem("t", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        o.setTimeRange(startMs, endMs);
        return o;
    }

    static UndoManager manager(Timeline tl) {
        UndoManager um = new UndoManager();
        um.setPositionKeeper(new UndoManager.PositionKeeper() {
            public Object capturePositions() { return RiderPositions.capture(tl); }
            public void restorePositions(Object p) { ((RiderPositions) p).restore(tl); }
        });
        // No snapshot restorer here (it needs the main looper); resetBaseline still takes the
        // cheap position record, standing in for the tick after each edit.
        um.resetBaseline();
        return um;
    }

    /** The editor's performUndo, in its order. */
    static void undo(Timeline tl, UndoManager um) {
        Map<String, Long> before = tl.beginStructural();
        um.undo();
        tl.endStructural(before);
        um.applyPendingPositionRestore();
    }

    static void redo(Timeline tl, UndoManager um) {
        Map<String, Long> before = tl.beginStructural();
        um.redo();
        tl.endStructural(before);
        um.applyPendingPositionRestore();
    }

    public static void main(String[] a) {
        // ── 1. Insert at the very start, with the bracket the fixed editor uses ──────────────
        Timeline tl = new Timeline();
        tl.addClip(clip(1000));
        tl.addClip(clip(2000));            // starts 0 / 1000
        TextOverlayItem onFirst = overlay(200, 800);       // over clip 1
        TextOverlayItem straddle = overlay(900, 1300);     // starts in clip 1, runs into clip 2
        TextOverlayItem onSecond = overlay(1200, 1800);    // over clip 2
        tl.addTextOverlay(onFirst);
        tl.addTextOverlay(straddle);
        tl.addTextOverlay(onSecond);
        UndoManager um = manager(tl);

        Clip added = clip(500);
        Map<String, Long> br = tl.beginStructural();
        tl.addClip(0, added);
        tl.endStructural(br);
        um.recordAction(new EditActions.AddClipAction(tl, added, 0));
        um.resetBaseline();

        eq(tl.getClipStartMs(0), 0, "insert at start: the new clip is FIRST");
        eq(onFirst.getStartMs(), 700, "insert at start: a layer over clip 1 moves with clip 1");
        eq(straddle.getStartMs(), 1400, "insert at start: a layer straddling clips 1 and 2 moves with clip 1");
        eq(onSecond.getStartMs(), 1700, "insert at start: a layer over clip 2 moves with clip 2");
        eq(onSecond.getEndMs(), 2300, "insert at start: its length is kept");

        undo(tl, um);
        eq(tl.getClipCount(), 2, "undo: the added clip is gone");
        eq(onFirst.getStartMs(), 200, "undo: clip 1's layer is back exactly");
        eq(straddle.getStartMs(), 900, "undo: the straddling layer is back exactly");
        eq(straddle.getEndMs(), 1300, "undo: ...end too");
        eq(onSecond.getStartMs(), 1200, "undo: clip 2's layer is back exactly");

        redo(tl, um);
        eq(onFirst.getStartMs(), 700, "redo: clip 1's layer moves again");
        eq(onSecond.getStartMs(), 1700, "redo: clip 2's layer moves again");

        // ── 2. The OLD bug, as a positive control: an insert that did NOT ripple ─────────────
        // Undo's ripple pass then shifts layers back by an amount they never moved. The recorded
        // positions must repair it; without them the layer would land 1000 ms early.
        Timeline t2 = new Timeline();
        t2.addClip(clip(1000));
        t2.addClip(clip(2000));
        TextOverlayItem rider = overlay(1200, 1800);
        t2.addTextOverlay(rider);
        UndoManager um2 = manager(t2);
        Clip unbracketed = clip(1000);
        t2.addClip(0, unbracketed);                 // no bracket: the layer stays at 1200
        um2.recordAction(new EditActions.AddClipAction(t2, unbracketed, 0));
        um2.resetBaseline();
        Map<String, Long> b2 = t2.beginStructural();
        um2.undo();
        t2.endStructural(b2);
        eq(rider.getStartMs(), 200, "control: without the restore, undo's ripple lands the layer 1000 ms early");
        check(um2.applyPendingPositionRestore(), "control: a restore was pending after an in-session undo");
        eq(rider.getStartMs(), 1200, "control: the restore puts it back exactly where it was");

        // ── 3. Group move carries everything TIME-linked, on screen or not ───────────────────
        Timeline t3 = new Timeline();
        t3.addClip(clip(5000));
        TextOverlayItem x = overlay(100, 200), y = overlay(300, 400), z = overlay(4000, 4100),
                lone = overlay(4500, 4600);
        t3.addTextOverlay(x); t3.addTextOverlay(y); t3.addTextOverlay(z); t3.addTextOverlay(lone);
        LinkGroup g1 = new LinkGroup("g1");
        g1.properties.add(LinkedProperty.TIME);
        g1.members.add(new LinkMember("textOverlay", x.getId(), false));
        g1.members.add(new LinkMember("textOverlay", y.getId(), false));
        LinkGroup g2 = new LinkGroup("g2");                   // chained through y
        g2.properties.add(LinkedProperty.TIME);
        g2.members.add(new LinkMember("textOverlay", y.getId(), false));
        g2.members.add(new LinkMember("textOverlay", z.getId(), false));
        t3.addLinkGroup(g1);
        t3.addLinkGroup(g2);
        Set<String> moved = t3.expandWithTimeLinks(Arrays.asList(x.getId()));
        check(moved.contains(y.getId()), "links: a directly linked partner comes along");
        check(moved.contains(z.getId()), "links: a partner linked through a chain comes along (off screen)");
        check(!moved.contains(lone.getId()), "links: an unlinked layer is left alone");

        System.out.println("\n" + (checks - fails) + "/" + checks + " passed");
        if (fails > 0) System.exit(1);
    }
}
