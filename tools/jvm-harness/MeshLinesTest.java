import cc.joycreator.avatar.draw.MeshLines;
import cc.joycreator.avatar.solve.Item;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** AVA-p: the bend mesh's lines, as the pilot's (al-app.js app.mesh). Exit 1 on any failure. */
public class MeshLinesTest {
    static int fail, n;

    static void ok(boolean c, String what) {
        n++;
        if (!c) { fail++; System.out.println("  FAIL " + what); }
    }

    static Item item(String id, int nx, boolean ghost) {
        Item it = new Item();
        it.id = id;
        it.nx = nx;
        it.ghost = ghost;
        it.v = new float[]{0, 0, 10, 0, 0, 10, 10, 10};          // a 2x2 grid of points: two triangles
        it.idx = new int[]{0, 1, 2, 1, 3, 2};
        return it;
    }

    public static void main(String[] a) {
        Item arm = item("arm", 2, false), flat = item("flat", 1, false), ghost = item("ghost", 2, true), head = item("head", 3, false);
        List<Item> all = Arrays.asList(arm, flat, ghost, head);
        float[] live = MeshLines.edges(all, null);
        ok(live.length == 2 * 6 * 4, "live: every bending drawing, 3 lines a triangle, 4 floats a line (got " + live.length + ")");
        float[] sel = MeshLines.edges(all, Collections.singleton("arm"));
        ok(sel.length == 6 * 4, "building: only the part in hand (got " + sel.length + ")");
        ok(Arrays.equals(Arrays.copyOf(sel, 12), new float[]{0, 0, 10, 0, 10, 0, 0, 10, 0, 10, 0, 0}),
                "first triangle's edges a-b, b-c, c-a (got " + Arrays.toString(Arrays.copyOf(sel, 12)) + ")");
        ok(MeshLines.edges(all, Collections.singleton("flat")).length == 0, "a drawing that does not bend (nx < 2) has no mesh");
        ok(MeshLines.edges(all, Collections.singleton("ghost")).length == 0, "an onion ghost has no mesh");
        ok(MeshLines.edges(all, Collections.<String>emptySet()).length == 0, "nothing in hand: no mesh");
        System.out.println(fail == 0 ? "PASSED " + n + " checks" : "FAILED " + fail + " of " + n);
        System.exit(fail == 0 ? 0 : 1);
    }
}
