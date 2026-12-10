import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

/**
 * P062: the files the WEB SpriteLab downloads must open in the phone's SpriteLab with nothing lost.
 * tools/spritelab/sidecar_fixture.mjs runs the web page's own export code; this reads what it wrote through
 * SpriteSheet.fromJson (the same call the phone's "Import .sprite.json" makes) and compares every field to
 * numbers worked out by hand here, then once more after the phone writes it back out (toJson) and reads it again.
 * Usage: java SpriteLabWebSidecarTest <dir holding grid.sprite.json and baked.sprite.json>
 */
public class SpriteLabWebSidecarTest {
    static int fails = 0;

    static void check(String what, Object got, Object want) {
        boolean ok = want.equals(got);
        if (!ok) fails++;
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got " + got + "  want " + want));
    }

    static SpriteSheet read(String dir, String file) throws Exception {
        String text = new String(Files.readAllBytes(Paths.get(dir, file)), StandardCharsets.UTF_8);
        JsonObject j = JsonParser.parseString(text).getAsJsonObject();
        return SpriteSheet.fromJson(j);
    }

    static List<Integer> ints(Integer... v) { return Arrays.asList(v); }

    static void grid(String tag, SpriteSheet s) {
        check(tag + " name", s.getName(), "hero");
        check(tag + " columns", s.getCols(), 4);
        check(tag + " rows", s.getRows(), 3);
        check(tag + " margins", s.getMarginX() + "," + s.getMarginY(), "8,8");
        check(tag + " gutters", s.getSpacingX() + "," + s.getSpacingY(), "2,2");
        check(tag + " fps", s.getFps(), 10f);
        check(tag + " pivot", s.getPivotX() + "," + s.getPivotY(), "0.5,0.5");
        check(tag + " cell 1 name (idle moved to slot 1)", String.valueOf(s.cellName(1)), "idle");
        check(tag + " cell 5 name", String.valueOf(s.cellName(5)), "blink");
        check(tag + " cell 5 tags", s.cellAt(5) == null ? "none" : s.cellAt(5).tags.toString(), "[face, eyes]");
        check(tag + " viseme REST", s.getVisemeMap().get("REST"), 1);
        check(tag + " viseme OO", s.getVisemeMap().get("OO"), 3);
        check(tag + " animation count", s.getPresets().size(), 2);
        SpriteSheet.Preset walk = s.presetById("walk");
        check(tag + " walk exists", walk != null, true);
        if (walk != null) {
            check(tag + " walk type", walk.type, "pingpong");
            check(tag + " walk fps", walk.fps, 12f);
            check(tag + " walk frames", walk.frames, ints(1, 2, 3));
            check(tag + " walk holds", walk.weights, ints(1, 3, 1));
        }
        SpriteSheet.Preset blink = s.presetById("blink");
        check(tag + " blink exists", blink != null, true);
        if (blink != null) {
            check(tag + " blink type", blink.type, "once");
            check(tag + " blink frames", blink.frames, ints(5, 6));
        }
    }

    static void baked(String tag, SpriteSheet s) {
        check(tag + " baked columns x rows", s.getCols() + "x" + s.getRows(), "3x2");
        check(tag + " baked no margins", s.getMarginX() + s.getMarginY() + s.getSpacingX() + s.getSpacingY(), 0);
        check(tag + " baked cell 0 name", String.valueOf(s.cellName(0)), "idle");
        check(tag + " baked cell 3 name", String.valueOf(s.cellName(3)), "blink");
        check(tag + " baked viseme OO", s.getVisemeMap().get("OO"), 2);
        SpriteSheet.Preset walk = s.presetById("walk");
        check(tag + " baked walk frames renumbered", walk == null ? null : walk.frames, ints(0, 1, 2));
        check(tag + " baked walk holds", walk == null ? null : walk.weights, ints(1, 3, 1));
        SpriteSheet.Preset blink = s.presetById("blink");
        check(tag + " baked blink frames renumbered", blink == null ? null : blink.frames, ints(3, 4));
        boolean inside = true;
        for (SpriteSheet.Preset p : s.getPresets()) for (int f : p.frames) if (f < 0 || f >= s.cellCount()) inside = false;
        check(tag + " every baked frame is a cell of the sheet", inside, true);
    }

    public static void main(String[] a) throws Exception {
        String dir = a[0];
        SpriteSheet g = read(dir, "grid.sprite.json");
        grid("grid", g);
        // What the phone does next: keeps it, saves it (toJson) and reads it back. Nothing may change.
        grid("grid again", SpriteSheet.fromJson(g.toJson()));
        SpriteSheet b = read(dir, "baked.sprite.json");
        baked("baked", b);
        baked("baked again", SpriteSheet.fromJson(b.toJson()));
        System.out.println(fails == 0 ? "PASS SpriteLabWebSidecarTest" : "FAIL SpriteLabWebSidecarTest: " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
