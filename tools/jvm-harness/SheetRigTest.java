import com.fadcam.ui.faditor.avatar.AvatarRig;
import com.fadcam.ui.faditor.avatar.AvatarRigValidator;
import com.fadcam.ui.faditor.avatar.SheetRig;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.util.Collections;

/**
 * SpriteLab "Build a rig from this sheet" (SPEC_SEMANTIC_CELLS 5.3): the rig takes the sheet's own viseme map.
 * Run: bash tools/jvm-harness/run-sheetrig.sh
 */
public class SheetRigTest {
    static int fails;
    static void eq(String n, Object a, Object b) {
        if (!String.valueOf(a).equals(String.valueOf(b))) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); }
    }

    public static void main(String[] x) {
        SpriteSheet s = new SpriteSheet("sh1", "Dino", "file:///x.png");
        s.setGrid(3, 2);
        eq("no visemes: not ready", SheetRig.isReady(s), false);
        s.getVisemeMap().put("AA", 4);
        s.getVisemeMap().put("OO", 2);
        eq("visemes: ready", SheetRig.isReady(s), true);

        AvatarRig rig = SheetRig.build(s, "  ");
        eq("name falls back to sheet name", rig.getName(), "Dino");
        eq("AA from sheet", rig.getVisemeMap().get("AA"), 4);
        eq("OO from sheet", rig.getVisemeMap().get("OO"), 2);
        eq("only the sheet's visemes, no seeded extras", rig.getVisemeMap().size(), 2);
        eq("every part draws from the sheet", rig.getParts().get(0).sheetId, "sh1");
        eq("has a mouth part", rig.getParts().stream().anyMatch(p -> "mouth".equals(p.id)), true);
        eq("rig is valid", AvatarRigValidator.validate(rig, Collections.singleton("sh1")).isEmpty(), true);

        AvatarRig named = SheetRig.build(s, "Rex");
        eq("explicit name", named.getName(), "Rex");

        SpriteSheet bare = new SpriteSheet("sh2", "Bare", "file:///y.png");
        AvatarRig seeded = SheetRig.build(bare, "B");
        eq("no sheet map keeps the default seeded map", seeded.getVisemeMap().isEmpty(), false);

        // The rig does not alias the sheet's map.
        rig.getVisemeMap().put("EE", 1);
        eq("sheet map untouched", s.getVisemeMap().size(), 2);

        System.out.println(fails == 0 ? "ALL GREEN" : "FAILURES: " + fails);
        if (fails > 0) System.exit(1);
    }
}
