import com.fadcam.ui.faditor.sprite.DraftRoll;
import com.fadcam.ui.faditor.sprite.SnapshotName;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** SpriteLab edge cases of 12-22 that need no phone. Run with tools/jvm-harness/run-spritelab-edge.sh. */
public class SpriteLabEdgeCasesTest {
    static int fails, checks;

    static void check(String name, boolean ok) {
        checks++;
        if (!ok) fails++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
    }

    static SpriteSheet sheet(int c, int r) {
        SpriteSheet s = SpriteSheet.create("Hero", "file:///a.png");
        s.setGrid(c, r);
        return s;
    }

    static boolean grid(SpriteSheet s, int c, int r) { return s.getCols() == c && s.getRows() == r && s.cellCount() == c * r; }

    static String frames(DraftRoll d) {
        StringBuilder sb = new StringBuilder();
        for (int[] f : d.frames) sb.append(f[0]).append('x').append(f[1]).append(' ');
        return sb.toString().trim();
    }

    public static void main(String[] a) throws Exception {
        // ── the grid ──
        for (int[] g : new int[][]{{1, 1}, {8, 4}, {99, 99}, {128, 128}, {64, 256}, {256, 64}, {1, 600}, {600, 1}, {4096, 1}, {1, 4096}, {4096, 4}})
            check("a real " + g[0] + " x " + g[1] + " sheet keeps its grid", grid(sheet(g[0], g[1]), g[0], g[1]));
        check("nothing becomes one cell", grid(sheet(0, -5), 1, 1));
        for (int[] g : new int[][]{{100000, 100000}, {65536, 65536}, {Integer.MAX_VALUE, Integer.MAX_VALUE}, {1000, 1000}, {1, Integer.MAX_VALUE}}) {
            int n = sheet(g[0], g[1]).cellCount();
            check(g[0] + " x " + g[1] + " is held to " + SpriteSheet.MAX_CELLS + " cells (" + n + ")", n > 0 && n <= SpriteSheet.MAX_CELLS);
        }
        SpriteSheet huge = sheet(4, 2);
        huge.setGrid(60000, 60000);
        SpriteSheet back = SpriteSheet.fromJson(huge.toJson());
        check("a held grid survives saving and opening", grid(back, huge.getCols(), huge.getRows()));
        com.google.gson.JsonObject old = sheet(4, 2).toJson();
        old.addProperty("cols", 50000);
        old.addProperty("rows", 50000);
        check("a project saved with a freezing grid opens within bounds", SpriteSheet.fromJson(old).cellCount() <= SpriteSheet.MAX_CELLS);

        check("typed 100000 columns beside 2 rows: 256", SpriteSheet.sideFor(100000, 4, 2) == 256);
        check("typed 256 columns beside 256 rows: 64", SpriteSheet.sideFor(256, 4, 256) == 64);
        check("typed 0 or less: 1", SpriteSheet.sideFor(-3, 4, 2) == 1);
        check("a number in range is kept", SpriteSheet.sideFor(12, 4, 2) == 12);
        check("a 600-column sheet can be nudged without falling to 256", SpriteSheet.sideFor(599, 600, 1) == 599);

        // ── margins and spacing ──
        check("two margins leave art on a 100 px picture", SpriteSheet.gapFor(100000, 100, 2) == 49);
        check("three gaps leave art on a 100 px picture", SpriteSheet.gapFor(100000, 100, 3) == 33);
        check("a normal margin is kept", SpriteSheet.gapFor(8, 100, 2) == 8);
        check("a negative margin is 0", SpriteSheet.gapFor(-8, 100, 2) == 0);
        check("one column has no gaps to divide by", SpriteSheet.gapFor(5, 100, 0) == 5);
        SpriteSheet m = sheet(2, 2);
        m.setMargins(Integer.MAX_VALUE, Integer.MAX_VALUE);
        m.setSpacing(Integer.MAX_VALUE, Integer.MAX_VALUE);
        check("margins and spacing cannot overflow", m.getMarginX() * 2 + m.getSpacingX() * 255 > 0 && m.getMarginY() == SpriteSheet.MAX_GAP);

        // ── the roll kept between visits ──
        List<int[]> roll = new ArrayList<>(Arrays.asList(new int[]{0, 1}, new int[]{5, 3}, new int[]{2, 16}, new int[]{5, 1}));
        String text = DraftRoll.encode(roll, 2, "pingpong", "walk, then\nstop");
        DraftRoll d = DraftRoll.decode(text, 8);
        check("a roll comes back frame for frame", d != null && frames(d).equals("0x1 5x3 2x16 5x1") && d.current == 2);
        check("...with its loop and its name on one line", d != null && d.wrap.equals("pingpong") && "walk, then stop".equals(d.name));
        check("an empty roll keeps no file", DraftRoll.encode(new ArrayList<>(), 0, "loop", "x") == null);
        d = DraftRoll.decode(text, 4);
        check("cells the sheet no longer has are left out", d != null && frames(d).equals("0x1 2x16"));
        check("...and the playhead stays on its frame", d != null && d.current == 1);
        check("no cell left: no roll", DraftRoll.decode(DraftRoll.encode(Arrays.asList(new int[]{9, 1}), 0, "loop", null), 4) == null);
        d = DraftRoll.decode(DraftRoll.encode(Arrays.asList(new int[]{1, 0}, new int[]{1, 999}), 77, "sideways", null), 4);
        check("strange holds, playhead and loop are put right", d != null && frames(d).equals("1x1 1x16") && d.current == 1 && d.wrap.equals("loop") && d.name == null);
        boolean threw = false, half = false;
        for (int i = 0; i < text.length(); i++) {
            try { half |= DraftRoll.decode(text.substring(0, i), 8) != null; } catch (RuntimeException e) { threw = true; }
        }
        check("a file cut short anywhere is refused, never a crash", !threw && !half);
        for (String bad : new String[]{null, "", "nonsense", "JCROLL1\nloop\nx\n\n0:1,\n", "JCROLL1\nloop\n0\n\n0,\n"})
            check("damaged text is refused: " + (bad == null ? "null" : bad.replace("\n", "|")), DraftRoll.decode(bad, 8) == null);

        // ── a name is not an undo step ──
        SpriteSheet s = sheet(4, 2);
        s.setCellName(1, "blink");
        String tail = "\0" + "loop|1|0:1,1:2,";
        String before = s.toJson() + tail;
        s.setName("Villain \"2\"");
        String named = SnapshotName.renamed(before, s.getName());
        check("the waiting state takes the new name exactly as the sheet writes it", named.equals(s.toJson() + tail));
        check("a state that cannot be read is left alone", "junk".equals(SnapshotName.renamed("junk", "x")));

        // ── what the screen does with it (source text, as SpriteLabAuditTest does) ──
        String room = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java")), "UTF-8");
        check("saved frames are good news, not an error", room.contains("if (framesDone) JoyToast.done(this, msg"));
        check("Save clip keeps the loop that is set", room.contains("pr.type = labWrap;") && !room.contains("pr.type = \"loop\";"));

        System.out.println(checks - fails + " of " + checks + " passed");
        if (fails > 0) System.exit(1);
    }
}
