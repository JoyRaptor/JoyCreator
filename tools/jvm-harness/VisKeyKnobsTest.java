import com.fadcam.ui.faditor.model.VisLabKeys;
import com.fadcam.vislab.model.CompiledScene;
import com.fadcam.vislab.model.KeyKnobs;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.model.VisType;
import com.fadcam.vislab.model.VisTypes;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A look's own key knobs in Studio (VISLAB_TODO S4 "still owed"): 3-4 per look, from its layers. */
public class VisKeyKnobsTest {
    static int fails = 0, oks = 0;

    static void check(boolean ok, String what) {
        if (ok) oks++;
        else { fails++; System.out.println("FAIL: " + what); }
    }

    static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    static float value(CompiledScene.Layer L, String id) {
        L.knobs.eval(null);
        return L.knobs.values[L.type.indexOf(id)];
    }

    public static void main(String[] args) throws Exception {
        VisTypes types = VisTypes.parse(read(new File("app/src/main/assets/vislab/types.json")));

        // every table entry names a real knob with a label that fits the drawer row
        for (String type : KeyKnobs.tableTypes()) {
            VisType t = types.type(type);
            check(t != null, "table type exists: " + type);
            if (t == null) continue;
            for (String[] e : KeyKnobs.table(type)) {
                int i = t.indexOf(e[0]);
                check(i >= 0, type + "." + e[0] + " exists");
                check(e[1].length() <= 7, "label fits the row: " + e[1]);
                if (i >= 0) check(!t.knobs.get(i).rate && !t.knobs.get(i).isChoice() && !e[0].equals("brightness")
                        && !e[0].equals("palShift") && !e[0].equals("size"), type + "." + e[0] + " is a slider of its own");
            }
        }

        // every built-in look gets 3 or 4, with no repeated label
        for (File f : new File("app/src/main/assets/vislab/scenes").listFiles()) {
            if (!f.getName().endsWith(".vis.json")) continue;
            JsonObject look = JsonParser.parseString(read(f)).getAsJsonObject();
            List<KeyKnobs.Pick> picks = KeyKnobs.of(look, types);
            Set<String> labels = new HashSet<>();
            for (KeyKnobs.Pick p : picks) labels.add(p.label);
            check(picks.size() >= 3 && picks.size() <= 4, f.getName() + " has 3-4 key knobs, got " + picks.size());
            check(labels.size() == picks.size(), f.getName() + " labels differ");
        }

        // a knob that is hidden or does nothing in this look is not offered
        JsonObject spec = JsonParser.parseString(
                "{\"layers\":[{\"type\":\"spectrum\",\"p\":{\"mode\":2,\"glow\":0}}]}").getAsJsonObject();
        for (KeyKnobs.Pick p : KeyKnobs.of(spec, types)) {
            check(!p.name.equals("spectrum.glow"), "a knob at 0 is not offered");
            check(!p.name.equals("spectrum.fill"), "a knob hidden in this mode is not offered");
        }

        // the value scales that knob on every layer of the type, within its range, and 1 changes nothing
        VisScene scene = VisScene.parse("{\"layers\":[{\"type\":\"spectrum\",\"p\":{\"height\":0.4}},"
                + "{\"type\":\"spectrum\",\"p\":{\"height\":0.2}}]}");
        CompiledScene c = new CompiledScene(scene, types, null);
        VisType st = types.type("spectrum");
        float max = st.knobs.get(st.indexOf("height")).max;
        java.util.Map<String, Float> m = new java.util.HashMap<>();
        m.put("spectrum.height", 1.5f);
        for (CompiledScene.Layer L : c.layers) L.knobs.keyScale(KeyKnobs.scales(L.type, m));
        check(Math.abs(value(c.layers.get(0), "height") - 0.6f) < 1e-5, "first layer scaled");
        check(Math.abs(value(c.layers.get(1), "height") - 0.3f) < 1e-5, "second layer scaled, keeping their difference");
        m.put("spectrum.height", 2f);
        m.put("spectrum.count", 0f);
        c.layers.get(0).knobs.keyScale(KeyKnobs.scales(st, m));
        check(value(c.layers.get(0), "height") <= max, "never past the knob's top");
        check(value(c.layers.get(0), "count") >= st.knobs.get(st.indexOf("count")).min, "never under its bottom");
        c.layers.get(0).knobs.keyScale(KeyKnobs.scales(st, null));
        check(Math.abs(value(c.layers.get(0), "height") - 0.4f) < 1e-5, "taken back");

        // saved on the item: static and keyed values, defaults left out
        VisLabKeys k = new VisLabKeys();
        String key = VisLabKeys.knobKey("spectrum.height");
        check(k.get(key) == 1f && k.isDefault(), "a key knob rests at 100%");
        k.set(key, 1.6f);
        k.keys().getOrCreate(VisLabKeys.knobKey("nebula.warp")).put(1000, 0.5f,
                com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
        k.set(VisLabKeys.knobKey("mesh.warp"), 9f);
        VisLabKeys back = new VisLabKeys();
        back.readJson(JsonParser.parseString(k.toJson().toString()).getAsJsonObject());
        check(back.get(key) == 1.6f, "static value survives save and reopen");
        check(back.get(VisLabKeys.knobKey("mesh.warp")) == 2f, "kept in range");
        check(back.at(VisLabKeys.knobKey("nebula.warp"), 1000) == 0.5f, "keyed value survives");
        check(back.equals(k) && k.copy().equals(k), "copies and compares (undo)");
        java.util.Map<String, Float> at = back.knobsAt(1000);
        check(at != null && at.get("nebula.warp") == 0.5f && at.get("spectrum.height") == 1.6f, "values at a moment");
        check(new VisLabKeys().knobsAt(0) == null, "nothing changed: nothing passed on");
        back.set(key, 1f);
        check(!back.toJson().toString().contains("spectrum"), "100% is not stored");

        System.out.println("key knobs: " + oks + " ok, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
