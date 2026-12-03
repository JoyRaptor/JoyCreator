import com.fadcam.ui.faditor.sprite.CellNaming;
import com.fadcam.ui.faditor.sprite.CellNaming.Clip;
import java.util.*;

public class CellNamingTest {
    static int fails;
    static void eq(String n, Object a, Object b) { if (!a.equals(b)) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); } }
    static Map<Integer, String> m(Object... kv) { Map<Integer, String> r = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) r.put((Integer) kv[i], (String) kv[i + 1]); return r; }
    public static void main(String[] x) {
        List<Clip> clips = Arrays.asList(new Clip("walk", Arrays.asList(4, 5, 6)), new Clip("idle", Arrays.asList(0)),
                new Clip("run", Arrays.asList(5, 7)));
        eq("numbered, first clip wins", CellNaming.fromClips(clips, 8, m(), false).toString(),
                m(4, "walk 1", 5, "walk 2", 6, "walk 3", 0, "idle", 7, "run 2").toString());
        eq("single frame has no number", CellNaming.fromClips(clips, 8, m(), false).get(0), "idle");
        eq("typed names kept", CellNaming.fromClips(clips, 8, m(5, "mine"), false).containsKey(5), false);
        eq("overwrite replaces", CellNaming.fromClips(clips, 8, m(5, "mine"), true).get(5), "walk 2");
        eq("past the grid skipped", CellNaming.fromClips(clips, 6, m(), false).containsKey(6), false);
        eq("ping-pong names once", CellNaming.fromClips(Arrays.asList(new Clip("p", Arrays.asList(1, 2, 1))), 4, m(), false).toString(),
                m(1, "p 1", 2, "p 2").toString());
        eq("blank clip name skipped", CellNaming.fromClips(Arrays.asList(new Clip("  ", Arrays.asList(1))), 4, m(), false).isEmpty(), true);
        eq("blank existing counts as unnamed", CellNaming.fromClips(clips, 8, m(0, " "), false).get(0), "idle");
        Map<Integer, String> src = m(0, "a", 1, "b", 9, "far", 2, " ");
        eq("copy fills", CellNaming.copyNames(src, 4, m(1, "keep"), false).toString(), m(0, "a").toString());
        eq("copy overwrite", CellNaming.copyNames(src, 4, m(1, "keep"), true).toString(), m(0, "a", 1, "b").toString());
        eq("copy drops past end", CellNaming.copyNames(src, 4, null, false).containsKey(9), false);
        if (fails == 0) System.out.println("CellNamingTest: all passed");
        else { System.out.println(fails + " failed"); System.exit(1); }
    }
}
