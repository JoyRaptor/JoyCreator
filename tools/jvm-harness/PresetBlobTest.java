import com.fadcam.ui.faditor.tools.PresetBlob;
import com.fadcam.ui.faditor.undo.TextBoxLook;
import com.google.gson.JsonObject;

import java.util.List;

/** P017: the shared preset store's shape, and the text box look as a saved preset. */
public class PresetBlobTest {
    static int failed = 0;
    static void check(String n, boolean ok) { if (!ok) { failed++; System.out.println("FAIL " + n); } else System.out.println("ok   " + n); }

    public static void main(String[] a) {
        JsonObject s = new JsonObject();
        s.addProperty("x", 3);
        String b = PresetBlob.put(null, "Neon", s);
        b = PresetBlob.put(b, "amber", s);
        List<String> names = PresetBlob.names(b);
        check("names sorted case-insensitively", names.size() == 2 && names.get(0).equals("amber"));
        check("get returns the settings", PresetBlob.get(b, "Neon").get("x").getAsInt() == 3);
        JsonObject s2 = new JsonObject();
        s2.addProperty("x", 9);
        b = PresetBlob.put(b, "Neon", s2);
        check("same name replaces", PresetBlob.names(b).size() == 2 && PresetBlob.get(b, "Neon").get("x").getAsInt() == 9);
        b = PresetBlob.remove(b, "amber");
        check("remove", PresetBlob.names(b).size() == 1);
        check("missing name is null", PresetBlob.get(b, "nope") == null);
        check("a damaged store reads empty", PresetBlob.names("{not json").isEmpty());
        check("a stored copy is not the caller's object", PresetBlob.get(b, "Neon") != s2);
        check("names are trimmed", "Big title".equals(PresetBlob.cleanName("  Big   title ")));
        check("blank name refused", PresetBlob.cleanName("   ") == null);
        check("long names cut", PresetBlob.cleanName("x".repeat(90)).length() == PresetBlob.MAX_NAME);

        // A text box look survives the round trip through a preset.
        JsonObject look = new JsonObject();
        look.addProperty("color", 0xFFFF00FF); look.addProperty("stroke", 0xFF000000);
        look.addProperty("strokeW", 25f); look.addProperty("shadow", 0x80000000);
        look.addProperty("shadowR", 8f); look.addProperty("shadowAngle", 135f);
        look.addProperty("shadowDist", 6f); look.addProperty("glow", 0xFF00FFFF);
        look.addProperty("glowR", 40f); look.addProperty("plate", 0);
        look.addProperty("wrapEm", 12f); look.addProperty("fit", true);
        look.addProperty("bold", true); look.addProperty("italic", false);
        look.addProperty("underline", false); look.addProperty("font", "Bebas");
        look.addProperty("align", "center"); look.addProperty("textCase", "upper");
        TextBoxLook t = TextBoxLook.fromJson(look);
        check("a saved look reads back", t != null);
        check("and writes the same", t != null && t.toJson().equals(look));
        TextBoxLook again = TextBoxLook.fromJson(t.toJson());
        check("round trip is the same look", again != null && again.sameAs(t));
        JsonObject broken = look.deepCopy();
        broken.remove("font");
        check("a damaged look is null, not a crash", TextBoxLook.fromJson(broken) == null);

        System.out.println(failed == 0 ? "PresetBlobTest: all passed" : "PresetBlobTest: " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
