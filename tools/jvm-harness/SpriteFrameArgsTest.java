import com.fadcam.ui.faditor.ai.SpriteFrameArgs;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/**
 * author_sprite_animation's frame list (owner's Note 20 report, 12-03: Joybot said the tool "won't accept a short
 * four-cell frame list for this sheet, so it keeps refusing"). Models send the list in many shapes when the tool's
 * schema is open: numbers, numbers as text, one string "0,1,2,3", a range, the cells' names. Every honest shape is a
 * list of cells; only a cell that is not on the sheet is refused, and that refusal says what IS on it.
 * Run: bash tools/jvm-harness/run-spriteframes.sh
 */
public class SpriteFrameArgsTest {
    static int fails, passes;

    static void eq(String n, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) { passes++; System.out.println("PASS  " + n); }
        else { fails++; System.out.println("FAIL  " + n + ": want " + want + ", got " + got); }
    }

    static void check(String n, boolean ok, String detail) {
        if (ok) { passes++; System.out.println("PASS  " + n); }
        else { fails++; System.out.println("FAIL  " + n + ": " + detail); }
    }

    static SpriteSheet grid(int cols, int rows) {
        SpriteSheet s = new SpriteSheet("s1", "Sprite", "file:///x.png");
        s.setGrid(cols, rows);
        return s;
    }

    static String frames(Object raw, SpriteSheet s) {
        SpriteFrameArgs.Result r = SpriteFrameArgs.parse(raw, s);
        return r.ok() ? r.frames.toString() : "ERROR " + r.error;
    }

    public static void main(String[] x) throws Exception {
        SpriteSheet s = grid(4, 2);   // 8 cells, 0..7

        // The shapes a model sends for "the first four cells".
        eq("numbers", "[0, 1, 2, 3]", frames(new JSONArray("[0,1,2,3]"), s));
        eq("numbers as text in a list", "[0, 1, 2, 3]", frames(new JSONArray("[\"0\",\"1\",\"2\",\"3\"]"), s));
        eq("one string with commas", "[0, 1, 2, 3]", frames("0,1,2,3", s));
        eq("one string holding the list", "[0, 1, 2, 3]", frames("[0, 1, 2, 3]", s));
        eq("spaces only", "[0, 1, 2, 3]", frames("0 1 2 3", s));
        eq("a range", "[0, 1, 2, 3]", frames("0-3", s));
        eq("a range in words", "[4, 5, 6, 7]", frames("4 to 7", s));
        eq("a range inside a list", "[0, 1, 2, 3, 6]", frames(new JSONArray("[\"0-3\", 6]"), s));
        eq("decimals that are whole", "[0, 1]", frames(new JSONArray("[0.0, 1.0]"), s));
        eq("one number", "[5]", frames(5, s));
        eq("repeats kept (a hold)", "[0, 1, 1, 2]", frames(new JSONArray("[0,1,1,2]"), s));

        // Cells by their names, as label_sprite_cells gave them (any case, with or without spaces).
        s.setCellName(0, "idle");
        s.setCellName(1, "Walk 1");
        s.setCellName(2, "walk_2");
        eq("names", "[1, 2, 0]", frames(new JSONArray("[\"walk 1\", \"WALK_2\", \"Idle\"]"), s));
        eq("names and numbers", "[0, 1, 3]", frames(new JSONArray("[\"idle\", 1, \"3\"]"), s));

        // W1-P065: a word means a GROUP of cells. A numbered family of names plays in number order ...
        s.setCellName(3, "Walk 10");
        eq("family by number (Walk 1, walk_2, Walk 10)", "[1, 2, 3]", frames("walk", s));
        // ... a tag beats a family, and plays in reading order; a hold repeats one cell.
        SpriteSheet.Cell c5 = new SpriteSheet.Cell(5, ""); c5.tags.add("blink"); s.getCells().add(c5);
        SpriteSheet.Cell c4 = new SpriteSheet.Cell(4, ""); c4.tags.add("Blink"); s.getCells().add(c4);
        eq("tag group in reading order", "[4, 5]", frames("blink", s));
        eq("hold a named cell", "[0, 0, 0]", frames("idle x3", s));
        eq("a whole performance", "[0, 0, 4, 5, 1, 2, 3]", frames(new JSONArray("[\"idle*2\", \"blink\", \"walk\"]"), s));
        eq("an exact name wins over the family", "[1]", frames("walk 1", s));
        String none = frames("dance", s);
        check("an unknown word is refused and the groups are listed", none.startsWith("ERROR") && none.contains("Blink (2 cells)"), none);
        check("a silly hold is refused", frames("idle x500", s).contains("1 to 64"), frames("idle x500", s));
        // An image sequence counts its frames, not the 3x3 grid a new sheet starts with.
        SpriteSheet seq = new SpriteSheet("q1", "Sprite", "file:///x.png");
        List<String> uris = new ArrayList<>();
        for (int i = 0; i < 12; i++) uris.add("file:///f" + i + ".png");
        seq.setSequenceFrames(uris);
        eq("sequence: all twelve frames", "[0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11]",
                frames(new JSONArray("[0,1,2,3,4,5,6,7,8,9,10,11]"), seq));

        // Refusals: plain, and they say what IS on the sheet so the next try can be right.
        String off = frames(new JSONArray("[0,1,2,9]"), s);
        check("off the sheet refused", off.startsWith("ERROR"), off);
        check("refusal names the cells there are", off.contains("0 to 7"), off);
        check("refusal names the named cells", off.contains("idle"), off);
        String unknown = frames(new JSONArray("[\"jump\"]"), s);
        check("unknown name refused", unknown.startsWith("ERROR") && unknown.contains("jump"), unknown);
        check("unknown name lists the names", unknown.contains("walk 1") || unknown.contains("Walk 1"), unknown);
        check("empty refused", frames(new JSONArray("[]"), s).startsWith("ERROR"), "");
        check("missing refused", frames(null, s).startsWith("ERROR"), "");
        check("negative refused", frames(new JSONArray("[-1, 0]"), s).startsWith("ERROR"), "");
        check("refusal has no 'Error:' of its own (the tool adds it)",
                !SpriteFrameArgs.parse(new JSONArray("[99]"), s).error.startsWith("Error"), "");

        System.out.println();
        System.out.println(passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
