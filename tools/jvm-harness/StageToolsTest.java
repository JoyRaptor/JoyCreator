import cc.joycreator.avatar.ui.StageTools;

/** AVA-p: the stage column's buttons per stage, as the pilot's. Exit 1 on any failure; run against a planted-fault copy of StageTools to see it fail. */
public class StageToolsTest {
    static int fail;

    static void ok(boolean c, String what) {
        if (!c) { fail++; System.out.println("  FAIL " + what); }
    }

    public static void main(String[] a) {
        for (int st = 0; st < 4; st++) {
            boolean sel = st < 2;
            ok(StageTools.look(st) == sel, "look only where a selection is shown (stage " + st + ")");
            ok(StageTools.pick(st) == sel, "pick only where a selection is shown (stage " + st + ")");
            ok(StageTools.onion(st) == sel, "onion on Set up and Arrange (stage " + st + ")");
            ok(StageTools.flip(st) == (st == 3), "flip on Perform only (stage " + st + ")");
            ok(StageTools.mesh(st), "bend mesh on every stage, as the pilot's (stage " + st + ")");
        }
        System.out.println(fail == 0 ? "PASSED 20 checks" : "FAILED " + fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
