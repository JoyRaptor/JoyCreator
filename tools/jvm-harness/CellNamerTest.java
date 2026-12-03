import com.fadcam.ui.faditor.sprite.CellNamer;
import java.util.*;

public class CellNamerTest {
    static int fails;
    static void eq(String n, Object a, Object b) { if (!a.equals(b)) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); } }
    static CellNamer.Clip clip(String name, int... f) {
        List<Integer> l = new ArrayList<>(); for (int i : f) l.add(i); return new CellNamer.Clip(name, l);
    }
    public static void main(String[] x) {
        // from clips: numbered by place in the clip, 1-based
        List<CellNamer.Clip> clips = Arrays.asList(clip("walk", 0, 1, 2), clip("idle", 3), clip("jump", 2, 4));
        Map<Integer, String> got = CellNamer.fromClips(clips, 6, new HashMap<>(), false);
        eq("walk 1", got.get(0), "walk 1"); eq("walk 2", got.get(1), "walk 2"); eq("walk 3", got.get(2), "walk 3");
        eq("single frame clip has no number", got.get(3), "idle");
        eq("first clip wins on a shared cell", got.get(2), "walk 3");
        eq("later clip names its other cell", got.get(4), "jump 2");
        eq("cell in no clip stays unnamed", got.containsKey(5), false);
        // existing names are kept unless overwrite
        Map<Integer, String> have = new HashMap<>(); have.put(1, "step");
        eq("kept", CellNamer.fromClips(clips, 6, have, false).containsKey(1), false);
        eq("overwritten", CellNamer.fromClips(clips, 6, have, true).get(1), "walk 2");
        // frames outside the sheet are ignored
        eq("out of range", CellNamer.fromClips(Arrays.asList(clip("x", 0, 9)), 3, new HashMap<>(), false).containsKey(9), false);
        eq("blank clip name skipped", CellNamer.fromClips(Arrays.asList(clip("  ", 0)), 3, new HashMap<>(), false).isEmpty(), true);
        // copy to another sheet: only cells that exist there, blanks only by default
        Map<Integer, String> src = new TreeMap<>(); src.put(0, "a"); src.put(1, "b"); src.put(7, "z");
        Map<Integer, String> dst = new HashMap<>(); dst.put(1, "mine");
        Map<Integer, String> c = CellNamer.copy(src, 4, dst, false);
        eq("copy fills blank", c.get(0), "a"); eq("copy keeps theirs", c.containsKey(1), false);
        eq("copy skips beyond end", c.containsKey(7), false);
        eq("copy overwrite", CellNamer.copy(src, 4, dst, true).get(1), "b");
        if (fails == 0) System.out.println("CellNamerTest: all passed");
        else { System.out.println(fails + " failed"); System.exit(1); }
    }
}
