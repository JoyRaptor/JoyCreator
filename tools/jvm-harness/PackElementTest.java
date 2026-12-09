import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.PackShelf;
import com.fadcam.vislab.model.CompiledScene;
import com.fadcam.vislab.model.LookValidator;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.model.VisType;
import com.fadcam.vislab.model.VisTypes;
import com.fadcam.vislab.packs.ElementIds;
import com.fadcam.vislab.packs.ElementReader;
import com.fadcam.vislab.packs.ElementSwitches;
import com.fadcam.vislab.packs.PackElement;
import com.fadcam.vislab.packs.ShaderRules;
import com.fadcam.vislab.packs.TestVerdict;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * W1-P038, VisLab elements from Joy packs: reading and checking a vis-element entry, refusing everything a pack may not
 * bring, the namespaced ids, the fingerprint that turns a changed shader back off, the registry overlay (built-ins
 * untouched, unknown pack layers kept), and the test's verdict. Pure Java + Gson, against the real types.json and the
 * sample pack in tools/cloud/emulator/assets/vislab_pack_element.
 */
public class PackElementTest {
    static int fails = 0, oks = 0;
    static final String SAMPLE = "tools/cloud/emulator/assets/vislab_pack_element";

    static void check(boolean ok, String what) {
        if (ok) oks++;
        else { fails++; System.out.println("FAIL: " + what); }
    }

    static String read(String path) throws IOException {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    /** A pack held in memory: path from the pack's top -> text. */
    static ElementReader.Files mem(Map<String, String> files) {
        return p -> {
            String s = files.get(p);
            if (s == null) throw new IOException("no " + p);
            return s;
        };
    }

    static final String GOOD_FRAG = "in vec2 vPos;\nout vec4 o;\n// a uniform in a comment is fine\nvoid main() { o = vec4(palw(vPos.x + uP[1].x), 1.0) * uOpacity; }\n";

    static ElementReader.Result entry(String json, String frag) {
        Map<String, String> files = new HashMap<>();
        files.put("e/x.frag", frag);
        return ElementReader.read("someone.pack", "Some pack", "x", json, mem(files));
    }

    static String typeJson(String extra) {
        return "{\"id\":\"x\",\"label\":\"X\",\"draw\":\"fullscreen\",\"frag\":\"e/x.frag\"" + extra
                + ",\"params\":[{\"id\":\"a\",\"slot\":\"0x\",\"min\":0,\"max\":1,\"def\":0.5},{\"id\":\"b\",\"slot\":\"1x\",\"min\":0,\"max\":2,\"def\":1}]}";
    }

    static void refused(String what, ElementReader.Result r, String reasonHas) {
        check(r.element == null, what + ": refused");
        check(r.reason != null && r.reason.contains(reasonHas), what + ": reason mentions \"" + reasonHas + "\" (got: " + r.reason + ")");
    }

    public static void main(String[] args) throws Exception {
        VisTypes types = VisTypes.parse(read("app/src/main/assets/vislab/types.json"));

        // ---- names: a pack can never take a built-in's id
        for (String id : types.types.keySet()) {
            check(!id.contains(".") && !ElementIds.isPackType(id), "built-in id has no dot and is not a pack id: " + id);
        }
        check(ElementIds.typeId("Film Titles.v2", "Glow Grid").equals("pack.film-titles-v2.glow-grid"), "typeId slugs both parts");
        check(ElementIds.typeId("agent.glow-elements", "glowgrid").equals(ElementIds.typeId("agent.glow-elements", "glowgrid")), "typeId stable");
        check("film-titles-v2".equals(ElementIds.packSlugOf("pack.film-titles-v2.glow-grid")), "pack part read back");
        check(ElementIds.packSlugOf("plasma") == null && ElementIds.packSlugOf("pack.") == null
                && ElementIds.packSlugOf("pack.x.") == null && ElementIds.packSlugOf(null) == null, "not pack ids");

        // ---- the sample pack, read the way the app reads it (PackShelf over the folder, then ElementReader)
        File root = Files.createTempDirectory("packel").toFile();
        File pack = new File(root, "Supplies/Packs/TEST glow elements");
        copyTree(new File(SAMPLE), pack);
        FileJoyFs fs = new FileJoyFs(root);
        List<PackShelf.Found> found = PackShelf.installed(fs, "vis-element");
        check(found.size() == 1, "the shelf finds the sample pack's one vis-element entry (" + found.size() + ")");
        PackShelf.Found f = found.get(0);
        ElementReader.Result sr = ElementReader.read(f.pack.id, f.pack.name, f.label(),
                new String(PackShelf.readAll(fs, f.rel), StandardCharsets.UTF_8),
                p -> new String(PackShelf.readAll(fs, com.fadcam.joyfolder.PackFolders.entryPath(f.packDir, p)), StandardCharsets.UTF_8));
        check(sr.element != null, "sample element reads (" + sr.reason + ")");
        PackElement glow = sr.element;
        check("pack.agent-glow-elements.glowgrid".equals(glow.typeId), "sample type id " + glow.typeId);
        check(VisType.DRAW_FULLSCREEN.equals(glow.type.draw) && "pack".equals(glow.type.family), "fullscreen, pack family");
        check(glow.fragName.equals(glow.type.frag) && glow.fragName.startsWith(glow.typeId + "-") && glow.fragName.endsWith(".frag"), "shader filed under its namespaced name: " + glow.fragName);
        check(glow.type.knobs.size() == 5 && glow.type.knob("cells").slot == 1 && glow.type.knob("pulse").music, "knobs read with their slots");
        check("TEST glow elements".equals(glow.packName) && "glowgrid".equals(glow.localId), "pack name and local id");

        // ---- the registry: built-ins untouched; the element only where it was put
        VisType plasma = types.type("plasma");
        check(types.type(glow.typeId) == null, "an element that is off is not in the registry");
        VisTypes trial = types.withPackType(glow.type);
        check(trial.type(glow.typeId) == glow.type && types.type(glow.typeId) == null, "a test registry does not leak into the shared one");
        types.putPackType(glow.type);
        check(types.type(glow.typeId) == glow.type, "turned on: the registry finds it");
        check(types.type("plasma") == plasma && types.types.size() == trial.types.size(), "built-ins unchanged");
        check(!types.types.containsKey(glow.typeId), "not listed among the built-in families");
        boolean threw = false;
        try {
            types.putPackType(new VisType("plasma", "Fake", "pack", "", "fullscreen", "x.frag", null, null, null, null, null, null, 6, new java.util.ArrayList<>(), 1f, new java.util.ArrayList<>()));
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw && types.type("plasma") == plasma, "a pack type can never replace a built-in");

        // ---- a look that names it: kept when off, drawn when on
        String look = "{\"id\":\"t\",\"name\":\"T\",\"layers\":[{\"type\":\"plasma\",\"p\":{}},{\"type\":\"" + glow.typeId + "\",\"name\":\"Glow grid\",\"pack\":\"TEST glow elements\",\"p\":{\"cells\":99}}]}";
        types.removePackType(glow.typeId);
        JsonObject off = JsonParser.parseString(look).getAsJsonObject();
        List<String> notes = LookValidator.fix(off, types);
        check(off.getAsJsonArray("layers").size() == 2, "off: the layer is kept in the look");
        check(notes.size() == 1 && notes.get(0).contains("agent-glow-elements") && notes.get(0).contains("kept"), "off: says which pack it needs (" + notes + ")");
        check(off.getAsJsonArray("layers").get(1).getAsJsonObject().getAsJsonObject("p").get("cells").getAsFloat() == 99f, "off: its settings are left as they were");
        check(new CompiledScene(new VisScene(off), types, null).layers.size() == 1, "off: the renderer skips it, the rest draws");
        types.putPackType(glow.type);
        JsonObject on = JsonParser.parseString(look).getAsJsonObject();
        LookValidator.fix(on, types);
        check(on.getAsJsonArray("layers").get(1).getAsJsonObject().getAsJsonObject("p").get("cells").getAsFloat() == 24f, "on: its knobs are checked like any layer's (cells 99 -> 24)");
        CompiledScene cs = new CompiledScene(new VisScene(on), types, null);
        check(cs.layers.size() == 2 && cs.layers.get(1).type == glow.type, "on: the renderer draws it");
        types.removePackType(glow.typeId);

        // ---- the fingerprint: a changed shader is a different element and goes back off
        Map<String, String> files = new HashMap<>();
        files.put("e/x.frag", GOOD_FRAG);
        String tj = typeJson("");
        PackElement a1 = ElementReader.read("someone.pack", "Some pack", "x", tj, mem(files)).element;
        PackElement a2 = ElementReader.read("someone.pack", "Some pack", "x", tj, mem(files)).element;
        files.put("e/x.frag", GOOD_FRAG.replace("1.0)", "0.9)"));
        PackElement b = ElementReader.read("someone.pack", "Some pack", "x", tj, mem(files)).element;
        PackElement k = ElementReader.read("someone.pack", "Some pack", "x", tj.replace("\"max\":2", "\"max\":3"), mem(files)).element;
        check(a1 != null && a2 != null && b != null && k != null, "variants read");
        check(a1.hash.equals(a2.hash) && a1.switchKey().equals(a2.switchKey()), "same element, same fingerprint");
        check(!a1.hash.equals(b.hash) && !a1.switchKey().equals(b.switchKey()), "changed shader, new fingerprint");
        check(!b.hash.equals(k.hash), "changed knob range, new fingerprint");
        check(!a1.fragName.equals(b.fragName) && a1.typeId.equals(b.typeId), "same type id, new shader name");
        Set<String>[] disk = new Set[]{new HashSet<>()};
        ElementSwitches.Store store = new ElementSwitches.Store() {
            public Set<String> load() { return new HashSet<>(disk[0]); }
            public void save(Set<String> keys) { disk[0] = new HashSet<>(keys); }
        };
        ElementSwitches sw = new ElementSwitches(store);
        check(!sw.isOn(a1), "every element starts off");
        sw.turnOn(a1);
        check(sw.isOn(a1) && sw.isOn(a2), "on");
        check(!sw.isOn(b), "the changed shader is off (it must pass a new test)");
        check(new ElementSwitches(store).isOn(a1), "the switch is kept");
        sw.turnOn(b);
        check(sw.isOn(b) && !sw.isOn(a1) && disk[0].size() == 1, "turning the new one on drops the old switch");
        sw.turnOff(b);
        check(!new ElementSwitches(store).isOn(b) && disk[0].isEmpty(), "off is kept too");

        // ---- refusals
        refused("not JSON", entry("{nope", GOOD_FRAG), "could not be read");
        refused("a list", entry("[1,2]", GOOD_FRAG), "not a layer type");
        refused("particles", entry(typeJson("").replace("fullscreen", "particles"), GOOD_FRAG), "fullscreen");
        refused("kind instanced", entry(typeJson(",\"kind\":\"instanced\""), GOOD_FRAG), "fullscreen");
        refused("a vertex shader", entry(typeJson(",\"vert\":\"e/x.vert\""), GOOD_FRAG), "engine part");
        refused("no frag", entry(typeJson("").replace("\"frag\":\"e/x.frag\"", "\"frag2\":\"e/x.frag\""), GOOD_FRAG), "no shader");
        refused("frag outside", entry(typeJson("").replace("e/x.frag", "../x.frag"), GOOD_FRAG), "outside the pack");
        refused("frag missing", entry(typeJson("").replace("e/x.frag", "e/y.frag"), GOOD_FRAG), "could not be read");
        StringBuilder big = new StringBuilder(GOOD_FRAG);
        while (big.length() <= ShaderRules.MAX_BYTES) big.append("// padding padding padding padding padding padding\n");
        refused("too big", entry(typeJson(""), big.toString()), "larger than");
        refused("own uniform", entry(typeJson(""), "uniform float uMine;\n" + GOOD_FRAG), "uniform");
        refused("own block", entry(typeJson(""), "layout(std140) uniform B { vec4 x; };\n" + GOOD_FRAG), "layout");
        refused("version line", entry(typeJson(""), "#version 300 es\n" + GOOD_FRAG), "#version");
        refused("extension line", entry(typeJson(""), "#extension GL_OES_standard_derivatives : enable\n" + GOOD_FRAG), "#version or #extension");
        refused("uP[12]", entry(typeJson(""), GOOD_FRAG.replace("uP[1]", "uP[12]")), "uP[12]");
        refused("no main", entry(typeJson(""), "out vec4 o;\nvoid mian() { o = vec4(1.0); }\n"), "main");
        refused("no out", entry(typeJson(""), "void main() { }\n"), "out vec4");
        refused("empty shader", entry(typeJson(""), "  \n"), "empty");
        refused("knob without slot", entry(typeJson("").replace("\"slot\":\"1x\",", ""), GOOD_FRAG), "no slot");
        refused("knob slot 12x", entry(typeJson("").replace("\"1x\"", "\"12x\""), GOOD_FRAG), "no slot");
        refused("two knobs, one slot", entry(typeJson("").replace("\"1x\"", "\"0x\""), GOOD_FRAG), "same slot");
        refused("two knobs, one id", entry(typeJson("").replace("\"id\":\"b\"", "\"id\":\"a\""), GOOD_FRAG), "two knobs are called");
        refused("knob min > max", entry(typeJson("").replace("\"min\":0,\"max\":2", "\"min\":3,\"max\":2"), GOOD_FRAG), "range");
        refused("knob without id", entry(typeJson("").replace("\"id\":\"b\",", ""), GOOD_FRAG), "could not be read");
        refused("params not a list", entry("{\"id\":\"x\",\"frag\":\"e/x.frag\",\"params\":{}}", GOOD_FRAG), "not a list");
        StringBuilder many = new StringBuilder("{\"id\":\"x\",\"frag\":\"e/x.frag\",\"params\":[");
        String[] ax = {"x", "y", "z", "w"};
        for (int i = 0; i < 25; i++) many.append(i > 0 ? "," : "").append("{\"id\":\"k").append(i).append("\",\"slot\":\"").append(i / 4).append(ax[i % 4]).append("\",\"min\":0,\"max\":1,\"def\":0}");
        refused("25 knobs", entry(many.append("]}").toString(), GOOD_FRAG), "more than");
        ElementReader.Result nodraw = entry(typeJson("").replace("\"draw\":\"fullscreen\",", ""), GOOD_FRAG);
        check(nodraw.element != null && VisType.DRAW_FULLSCREEN.equals(nodraw.element.type.draw), "no draw field = fullscreen");
        ElementReader.Result res = entry(typeJson(",\"res\":9"), GOOD_FRAG);
        check(res.element != null && res.element.type.res == 1f, "res clamped to 1");
        ElementReader.Result noId = ElementReader.read("p", "P", "Neon Wave", "{\"frag\":\"e/x.frag\"}", mem(java.util.Collections.singletonMap("e/x.frag", GOOD_FRAG)));
        check(noId.element != null && "pack.p.neon-wave".equals(noId.element.typeId) && "Neon Wave".equals(noId.element.type.label), "no id: the file's name");

        // ---- the test's verdict
        float[] base = {5, 6, 5};
        check(TestVerdict.judge(null, base, new float[]{8, 9, 7}, new float[]{10, 11, 10}).passed(), "cheap element passes");
        check(TestVerdict.judge(null, base, new float[]{55, 55, 55}, new float[]{55, 55, 55}).passed(), "exactly at the limit passes (50 ms over)");
        check(TestVerdict.judge(null, base, new float[]{8, 9, 7}, new float[]{80, 90, 85}).outcome == TestVerdict.Outcome.TOO_SLOW, "slow at its maximum = too slow");
        check(TestVerdict.judge(null, base, new float[]{Float.NaN, 1, 1}, new float[]{Float.NaN, Float.NaN, 1}).outcome == TestVerdict.Outcome.TOO_SLOW, "unreadable times are not a pass");
        check(TestVerdict.judge("glowgrid: 0:12: error", base, base, base).outcome == TestVerdict.Outcome.DID_NOT_BUILD, "a build error fails");
        check(TestVerdict.judge(null, base, new float[0], new float[0]).outcome == TestVerdict.Outcome.DID_NOT_BUILD, "no frames is not a pass");
        check(!TestVerdict.timedOut().passed(), "a hang is not a pass");
        check(TestVerdict.TIMEOUT_MS > 0 && TestVerdict.WARM >= 1 && TestVerdict.TIMED >= 1, "test settings sane");

        System.out.println((fails == 0 ? "PASS" : "FAILED") + " PackElementTest: " + oks + " ok, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }

    static void copyTree(File from, File to) throws IOException {
        if (from.isDirectory()) {
            to.mkdirs();
            String[] names = from.list();
            if (names != null) for (String n : names) copyTree(new File(from, n), new File(to, n));
        } else {
            Files.copy(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
