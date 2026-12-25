import com.fadcam.ui.faditor.sprite.CellNaming;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.util.Arrays;
import java.util.Map;

/**
 * SpriteLab bulk naming: "Name from clips" (name each frame after the saved animation that uses it) and
 * "Copy names to other sheets" (same cell numbers, other sheets in the project).
 * Run: bash tools/jvm-harness/run-cellnaming.sh
 */
public class CellNamingTest {
    static int fails, ids;
    static void eq(String n, Object a, Object b) {
        if (!String.valueOf(a).equals(String.valueOf(b))) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); }
    }

    static SpriteSheet sheet(int cols, int rows) {
        SpriteSheet s = new SpriteSheet("s" + (++ids), "Sheet", "file:///x.png");
        s.setGrid(cols, rows);
        return s;
    }

    static void clip(SpriteSheet s, String name, Integer... frames) {
        SpriteSheet.Preset p = new SpriteSheet.Preset("id" + name, name);
        p.frames.addAll(Arrays.asList(frames));
        s.getPresets().add(p);
    }

    public static void main(String[] x) {
        // From clips: numbered inside each clip, first clip wins for a shared frame.
        SpriteSheet a = sheet(4, 2);
        clip(a, "Walk", 0, 1, 2);
        clip(a, "Jump", 2, 5);
        Map<Integer, String> plan = CellNaming.planFromClips(a, false);
        eq("walk 1", plan.get(0), "Walk 1");
        eq("walk 3", plan.get(2), "Walk 3");
        eq("shared frame stays with first clip", plan.get(2), "Walk 3");
        eq("jump 2", plan.get(5), "Jump 2");
        eq("unused frame untouched", plan.containsKey(3), false);
        eq("plan size", plan.size(), 4);

        // An existing name survives unless overwrite is asked for.
        a.setCellName(1, "Mid stride");
        eq("keeps own name", CellNaming.planFromClips(a, false).containsKey(1), false);
        eq("overwrite replaces", CellNaming.planFromClips(a, true).get(1), "Walk 2");

        // A single-frame clip is just its name; frames off the grid are ignored.
        SpriteSheet b = sheet(2, 1);
        clip(b, "Idle", 0);
        clip(b, "Bad", 9, -1);
        Map<Integer, String> pb = CellNaming.planFromClips(b, false);
        eq("single frame clip", pb.get(0), "Idle");
        eq("off grid ignored", pb.size(), 1);

        // Apply writes through setCellName (both stores) and says how many changed.
        int n = CellNaming.apply(a, CellNaming.planFromClips(a, false));
        eq("applied count", n, 3);
        eq("name written", a.cellName(5), "Jump 2");
        eq("own name kept", a.cellName(1), "Mid stride");
        eq("second apply changes nothing", CellNaming.apply(a, CellNaming.planFromClips(a, false)), 0);

        // Copy to other sheets: by cell number, fill blanks, skip cells the target lacks.
        SpriteSheet src = sheet(2, 2);
        src.setCellName(0, "A"); src.setCellName(1, "B"); src.setCellName(3, "D");
        SpriteSheet t = sheet(2, 1);
        t.setCellName(0, "mine");
        eq("copied", CellNaming.copyNames(src, t, false), 1);
        eq("kept mine", t.cellName(0), "mine");
        eq("filled blank", t.cellName(1), "B");
        eq("cell the target lacks skipped", t.getCellNames().containsKey(3), false);
        eq("overwrite", CellNaming.copyNames(src, t, true), 1);
        eq("overwritten", t.cellName(0), "A");
        eq("never into itself", CellNaming.copyNames(src, src, true), 0);

        // Undo of a copy: the copied names go; what was there, and what was typed since, stays.
        SpriteSheet u = sheet(2, 2);
        u.setCellName(0, "mine");
        Map<Integer, String> was = new java.util.LinkedHashMap<>(u.getCellNames());
        CellNaming.copyNames(src, u, false);
        Map<Integer, String> after = new java.util.LinkedHashMap<>(u.getCellNames());
        u.setCellName(2, "typed since");
        u.setCellName(3, "changed since");
        eq("one copied name is taken back", CellNaming.takeBack(u, was, after), 1);
        eq("the copied one goes", u.cellName(1), null);
        eq("what was there stays", u.cellName(0), "mine");
        eq("a name typed since stays", u.cellName(2), "typed since");
        eq("a copied name changed since stays", u.cellName(3), "changed since");
        eq("a second press finds nothing", CellNaming.takeBack(u, was, after), 0);

        // The same on a sheet whose drawings were put in another order: names belong to the drawing, not the place.
        SpriteSheet m = sheet(2, 1);
        m.swapCells(0, 1);
        m.setCellName(0, "right one");
        was = new java.util.LinkedHashMap<>(m.getCellNames());
        CellNaming.copyNames(src, m, false);
        after = new java.util.LinkedHashMap<>(m.getCellNames());
        CellNaming.takeBack(m, was, after);
        eq("moved cells: its own name is where it was", m.cellName(0), "right one");
        eq("moved cells: the copied one goes", m.cellName(1), null);

        if (fails == 0) System.out.println("CellNamingTest: all passed");
        else { System.out.println(fails + " failed"); System.exit(1); }
    }
}
