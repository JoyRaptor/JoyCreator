import com.fadcam.ui.faditor.sprite.BoardAttachPlan;

import java.util.HashSet;
import java.util.Set;

/**
 * Joy Brush "Send to Studio" into an existing project: where the board lands and which sheet id it keeps.
 */
public class BoardAttachPlanTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] args) {
        // An empty project: the animation plays once and holds, whole canvas (like a new project).
        BoardAttachPlan.Placement empty = BoardAttachPlan.onExisting(0, 1500);
        check(empty.startMs == 0 && empty.endMs == 1500, "empty: one pass from 0");
        check("hold".equals(empty.endBehavior), "empty: holds");
        check(empty.sizeFraction == 1f, "empty: whole canvas");
        check(BoardAttachPlan.onExisting(-5, 1500).endMs == 1500, "a negative length counts as empty");

        // A 30 s project: the overlay runs over all of it, loops, half the canvas.
        BoardAttachPlan.Placement over = BoardAttachPlan.onExisting(30_000, 1500);
        check(over.startMs == 0 && over.endMs == 30_000, "over: whole project");
        check("loop".equals(over.endBehavior), "over: loops");
        check(over.sizeFraction == BoardAttachPlan.OVER_SIZE && over.sizeFraction == 0.5f, "over: half size");

        // A project shorter than one pass is never cut below the animation.
        BoardAttachPlan.Placement tiny = BoardAttachPlan.onExisting(400, 1500);
        check(tiny.endMs == 1500, "short project: the whole pass still shows");
        check("loop".equals(tiny.endBehavior), "short project: still loops");

        // A degenerate animation length is lifted to 1 ms.
        check(BoardAttachPlan.onExisting(0, 0).endMs == 1, "zero-length animation is 1 ms");
        check(BoardAttachPlan.onExisting(10_000, -3).endMs == 10_000, "negative animation length never shortens the overlay");

        // Sheet ids.
        Set<String> taken = new HashSet<>();
        taken.add("a");
        check("b".equals(BoardAttachPlan.sheetIdFor("b", taken, () -> "x")), "a free id is kept");
        check("x".equals(BoardAttachPlan.sheetIdFor("a", taken, () -> "x")), "a taken id is swapped");
        check("x".equals(BoardAttachPlan.sheetIdFor(null, taken, () -> "x")), "a missing id gets one");
        check("x".equals(BoardAttachPlan.sheetIdFor("", taken, () -> "x")), "an empty id gets one");
        final int[] n = {0};
        String[] seq = {"a", "a", "c"};
        check("c".equals(BoardAttachPlan.sheetIdFor("a", taken, () -> seq[n[0]++])), "a fresh id that is also taken is drawn again");

        // DOOR-4 (12-09): the same board sent twice. The sheet id is the board's own id, so a second send of it is a re-send.
        java.util.Map<String, String> held = new java.util.HashMap<>();
        held.put("board1", "v1:100:aaaa");
        BoardAttachPlan.Resend again = BoardAttachPlan.onSend("board1", "v1:100:aaaa", held, () -> "x");
        check(again.kind == BoardAttachPlan.Resend.UNCHANGED && "board1".equals(again.sheetId),
            "same board, same picture: nothing new is added (no second sheet file, no second layer)");
        BoardAttachPlan.Resend edited = BoardAttachPlan.onSend("board1", "v1:100:bbbb", held, () -> "x");
        check(edited.kind == BoardAttachPlan.Resend.UPDATE && "board1".equals(edited.sheetId),
            "same board, changed picture: the sheet it already has is updated in place");
        BoardAttachPlan.Resend other = BoardAttachPlan.onSend("board2", "v1:100:aaaa", held, () -> "x");
        check(other.kind == BoardAttachPlan.Resend.NEW && "board2".equals(other.sheetId), "a different board is new, keeps its id");
        BoardAttachPlan.Resend none = BoardAttachPlan.onSend(null, "v1:1:c", held, () -> "x");
        check(none.kind == BoardAttachPlan.Resend.NEW && "x".equals(none.sheetId), "no id: new, fresh id");
        java.util.Map<String, String> noPrint = new java.util.HashMap<>();
        noPrint.put("board1", null);
        check(BoardAttachPlan.onSend("board1", "v1:100:aaaa", noPrint, () -> "x").kind == BoardAttachPlan.Resend.UPDATE,
            "an existing sheet whose picture cannot be read is updated, not duplicated");

        // Sprite Lab's Use in Studio (12-23): a sprite that is the whole film
        BoardAttachPlan.Placement hop = BoardAttachPlan.onEmpty(800, "loop");
        check(hop.endMs == 3200 && "loop".equals(hop.endBehavior), "a 0.8 s loop plays whole passes for 3.2 s");
        check(BoardAttachPlan.onEmpty(5000, "loop").endMs == 5000, "a long loop plays once through");
        BoardAttachPlan.Placement one = BoardAttachPlan.onEmpty(800, "once");
        check(one.endMs == 3000 && "hold".equals(one.endBehavior), "a once clip is not repeated: its last picture is held to 3 s");
        check(BoardAttachPlan.onEmpty(5000, "once").endMs == 5000, "a long once clip is one pass");
        java.util.List<Integer> even = java.util.Collections.emptyList();
        check(BoardAttachPlan.passMs(even, 4, "loop", 12f) == 333, "four drawings at 12 a second are a third of a second");
        check(BoardAttachPlan.passMs(even, 4, "pingpong", 12f) == 500, "there and back is six drawings");
        check(BoardAttachPlan.passMs(java.util.Arrays.asList(1, 3), 2, "once", 4f) == 1000, "a held drawing counts for as long as it is held");
        BoardAttachPlan.Placement pp = BoardAttachPlan.onEmpty(500, "pingpong");
        check(pp.endMs == 3000 && "pingpong".equals(pp.endBehavior), "a ping-pong still goes there and back");
        check(BoardAttachPlan.canvasTimes(128, 128) == 6, "128 px sprites film at 768");
        check(BoardAttachPlan.canvasTimes(1080, 1920) == 1, "a big sprite keeps its size");
        check(java.util.Arrays.equals(BoardAttachPlan.canvas(128, 128), new int[]{768, 768, 768}), "a square one fills its film");
        check(java.util.Arrays.equals(BoardAttachPlan.canvas(1001, 3), new int[]{4004, 144, 12}), "a long thin one has room above and below: no encoder films 12 pixels");
        check(java.util.Arrays.equals(BoardAttachPlan.canvas(1, 200), new int[]{144, 4000, 4000}), "a tall thin one has room beside it");
        for (int[] c : new int[][]{{33, 47}, {1, 1}, {16, 16}, {1001, 501}, {8, 900}}) {
            int k = BoardAttachPlan.canvasTimes(c[0], c[1]);
            check(k >= 1 && c[0] * k % 2 == 0 && c[1] * k % 2 == 0 && Math.max(c[0], c[1]) * k <= 4096,
                    c[0] + " x " + c[1] + ": even sides an encoder takes (x" + k + ")");
        }

        System.out.println("BoardAttachPlanTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
