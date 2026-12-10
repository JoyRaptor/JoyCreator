import com.fadcam.ui.studio.templates.TemplateCopier;
import com.fadcam.ui.studio.templates.TemplatePlan;
import com.fadcam.ui.studio.templates.TemplateShelf;
import com.fadcam.ui.studio.templates.TemplateSpec;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * P095 template gallery, on a plain JVM: the built-in templates read and are complete, the slots (placeholders) are
 * listed as written, broken or unsafe templates are refused, a plan fills slots from the person's picks and copies
 * every stand-in it keeps into the new project (never pointing back into the template), making two projects gives
 * two independent sets of copies and leaves the template's files and text as they were, and pack templates never
 * push a built-in out.
 *
 * Run: bash tools/jvm-harness/run-templates.sh
 */
public class TemplatesTest {

    static final String ASSETS = "app/src/main/assets/";
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) { pass++; System.out.println("ok   " + what); }
        else { fail++; System.out.println("FAIL " + what); }
    }

    static String read(String path) throws IOException {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    static String sha(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(Files.readAllBytes(f.toPath()));
        StringBuilder b = new StringBuilder();
        for (byte x : md.digest()) b.append(String.format("%02x", x));
        return b.toString();
    }

    static final Function<String, String> SAME = s -> s;

    static TemplateSpec builtIn(String id) throws Exception {
        return TemplateSpec.parse(read(ASSETS + "templates/" + id + ".template.json"));
    }

    public static void main(String[] args) throws Exception {
        builtIns();
        slots();
        refused();
        Map<String, String> before = hashes();
        planWithoutPicks();
        planWithPicks();
        copies();
        check(before.equals(hashes()), "no template file changed while plans and copies were made");
        shelf();
        System.out.println("TemplatesTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    /** Every built-in reads; its files, words and VisLab look exist. */
    static void builtIns() throws Exception {
        String strings = read("app/src/main/res/values/strings_templates.xml");
        Set<String> names = new HashSet<>();
        Matcher m = Pattern.compile("<(?:string|plurals) name=\"([a-z0-9_]+)\"").matcher(strings);
        while (m.find()) names.add(m.group(1));

        List<String> files = new ArrayList<>();
        for (JsonElement e : JsonParser.parseString(read(ASSETS + "templates/index.json")).getAsJsonObject()
                .getAsJsonArray("templates")) files.add(e.getAsString());
        check(files.size() == 5, "five built-in templates listed (" + files.size() + ")");
        Set<String> ids = new HashSet<>();
        for (String f : files) {
            TemplateSpec t;
            try {
                t = TemplateSpec.parse(read(ASSETS + "templates/" + f));
            } catch (TemplateSpec.Bad b) {
                check(false, f + " reads: " + b.getMessage());
                continue;
            }
            check(ids.add(t.id), f + ": id " + t.id + " is unique");
            check(f.equals(t.id + ".template.json"), f + ": file named after its id");
            for (TemplateSpec.Slot s : t.slots) {
                check(new File(ASSETS + s.standIn).isFile(), t.id + "/" + s.id + ": stand-in " + s.standIn + " is in the app");
            }
            List<String> words = new ArrayList<>(Arrays.asList(t.name, t.about));
            for (TemplateSpec.Slot s : t.slots) words.add(s.label);
            for (TemplateSpec.Text x : t.texts) { words.add(x.text); if (x.field != null) words.add(x.field); }
            boolean allThere = true;
            for (String w : words) {
                if (!w.startsWith("@string/")) { allThere = false; System.out.println("     not a string resource: " + w); continue; }
                if (!names.contains(w.substring(8))) { allThere = false; System.out.println("     missing string: " + w); }
            }
            check(allThere, t.id + ": every word is in strings_templates.xml");
            if (t.visualizer != null && t.visualizer.look != null) {
                check(new File(ASSETS + "vislab/scenes/" + t.visualizer.look + ".vis.json").isFile(),
                        t.id + ": VisLab look " + t.visualizer.look + " ships with the app");
            }
        }
    }

    /** The placeholders, in the order and kinds the files give them. */
    static void slots() throws Exception {
        TemplateSpec s = builtIn("slideshow");
        StringBuilder b = new StringBuilder();
        for (TemplateSpec.Slot x : s.slots) b.append(x.id).append(':').append(x.kind).append(' ');
        check(b.toString().trim().equals("pic1:PICTURE pic2:PICTURE pic3:PICTURE pic4:PICTURE song:SONG"),
                "slideshow lists its slots in order: " + b.toString().trim());
        check(s.track.equals(Arrays.asList("pic1", "pic2", "pic3", "pic4")), "slideshow track is the four pictures");
        check(s.between != null && s.between.type.equals("CROSS_DISSOLVE") && s.between.ms == 700, "slideshow dissolves 700 ms");
        check(s.slot("pic1").stillMs == 3500, "a 3.5 s picture is 3500 ms");
        TemplateSpec v = builtIn("vertical-short");
        check(v.slots.size() == 1 && v.slots.get(0).kind == TemplateSpec.Kind.VIDEO, "vertical short has one video slot");
        check(v.canvasKey().equals("9_16"), "vertical short is a 9_16 canvas");
        check(v.texts.size() == 2 && v.texts.get(0).field != null, "vertical short has two texts, the title editable");
        TemplateSpec mv = builtIn("music-visualiser");
        check(mv.music != null && mv.music.stretch && mv.visualizer != null, "music visualiser: song stretches the cover, has a visualiser");
    }

    static void refusedOne(String json, String what) {
        try {
            TemplateSpec.parse(json);
            check(false, "refused: " + what);
        } catch (TemplateSpec.Bad b) {
            check(true, "refused: " + what + " (" + b.getMessage() + ")");
        }
    }

    static String tpl(String slots, String track, String extra) {
        return "{\"format\":\"joy.template/1\",\"id\":\"t\",\"name\":\"T\",\"canvas\":\"16:9\",\"slots\":[" + slots
                + "],\"track\":[" + track + "]" + extra + "}";
    }

    static final String PIC = "{\"id\":\"a\",\"kind\":\"picture\",\"label\":\"A\",\"standIn\":\"m/a.jpg\"}";

    /** Broken or unsafe templates never reach the gallery. */
    static void refused() {
        try {
            TemplateSpec.parse(tpl(PIC, "\"a\"", ""));
            check(true, "a minimal template reads");
        } catch (TemplateSpec.Bad b) {
            check(false, "a minimal template reads: " + b.getMessage());
        }
        refusedOne("{\"format\":\"joy.template/2\"}", "another format");
        refusedOne("not json", "not JSON");
        refusedOne(tpl(PIC.replace("picture", "hologram"), "\"a\"", ""), "an unknown slot kind");
        refusedOne(tpl(PIC.replace("m/a.jpg", "../secret.jpg"), "\"a\"", ""), "a stand-in path out of the template");
        refusedOne(tpl(PIC.replace("m/a.jpg", "/sdcard/a.jpg"), "\"a\"", ""), "an absolute stand-in path");
        refusedOne(tpl(PIC.replace("m/a.jpg", "C:/a.jpg"), "\"a\"", ""), "a drive in a stand-in path");
        refusedOne(tpl(PIC.replace("m/a.jpg", "m\\\\a.jpg"), "\"a\"", ""), "a backslash in a stand-in path");
        refusedOne(tpl(PIC, "\"b\"", ""), "a track naming an unknown slot");
        refusedOne(tpl(PIC + "," + PIC, "\"a\"", ""), "two slots with one id");
        refusedOne(tpl(PIC + ",{\"id\":\"s\",\"kind\":\"song\",\"label\":\"S\",\"standIn\":\"m/s.m4a\"}", "\"a\",\"s\"", ""),
                "a song on the picture track");
        refusedOne(tpl(PIC + ",{\"id\":\"s\",\"kind\":\"song\",\"label\":\"S\",\"standIn\":\"m/s.m4a\"}", "\"a\"", ""),
                "a slot nothing uses");
        refusedOne(tpl(PIC, "\"a\"", ",\"visualizer\":{\"look\":\"neon-bars\"}"), "a visualiser with no song");
        refusedOne(tpl(PIC, "\"a\"", ",\"between\":{\"type\":\"EXPLODE\",\"ms\":500}"), "an unknown blend");
        refusedOne(tpl(PIC, "\"a\"", "").replace("16:9", "7:3"), "an unknown canvas");
    }

    /** Hashes of every built-in template file and stand-in. */
    static Map<String, String> hashes() throws Exception {
        Map<String, String> out = new HashMap<>();
        for (File f : new File(ASSETS + "templates").listFiles()) if (f.isFile()) out.put(f.getPath(), sha(f));
        for (File f : new File(ASSETS + "templates/media").listFiles()) out.put(f.getPath(), sha(f));
        File song = new File(ASSETS + "vislab/demo/vislab_demo.m4a");
        out.put(song.getPath(), sha(song));
        return out;
    }

    /** Nothing picked: every slot keeps a COPY of its stand-in, made inside the project. */
    static void planWithoutPicks() throws Exception {
        TemplateSpec t = builtIn("slideshow");
        TemplatePlan p = TemplatePlan.of(t, null, null, SAME);
        check(p.copies.size() == 5, "five stand-ins to copy (4 pictures + song): " + p.copies.size());
        boolean intoTemplate = false, allCopied = true;
        Set<String> names = new HashSet<>();
        for (TemplatePlan.Clip c : p.track) {
            if (!c.media.standIn() || c.media.copied == null) allCopied = false;
            if (c.media.uri != null && c.media.uri.contains("templates/")) intoTemplate = true;
            if (c.media.copied != null && (c.media.copied.contains("/") || c.media.copied.equals(t.slot(c.slot).standIn))) intoTemplate = true;
            if (c.media.copied != null) names.add(c.media.copied);
            if (!c.still) allCopied = false;
        }
        check(allCopied, "every track clip is a copied stand-in still");
        check(!intoTemplate, "no clip points into the template");
        check(names.size() == 4 && names.contains("template-pic1.jpg"), "copies get their own names: " + names);
        check(p.song != null && "template-song.m4a".equals(p.song.media.copied), "the song is a copy too");
        check(p.track.get(0).label.equals("@string/template_slot_picture_1"), "a stand-in clip wears its slot's label");
        check(p.words.size() == 1 && p.words.get(0).text.equals("@string/template_text_title"), "default words kept");
        check(TemplatePlan.open(t, null) == 5, "five spaces still to fill");
    }

    /** Picks replace their slots; the rest keep copied stand-ins; typed words win, blank ones do not. */
    static void planWithPicks() throws Exception {
        TemplateSpec t = builtIn("slideshow");
        String source = t.source;
        Map<String, TemplatePlan.Fill> fills = new HashMap<>();
        fills.put("pic2", new TemplatePlan.Fill("content://media/beach.jpg", true, "beach.jpg"));
        fills.put("song", new TemplatePlan.Fill("content://media/tune.mp3", false, "tune.mp3"));
        Map<Integer, String> typed = new HashMap<>();
        typed.put(0, "  Summer  ");
        TemplatePlan p = TemplatePlan.of(t, fills, typed, SAME);
        check(p.copies.size() == 3, "only the three empty slots are copied: " + p.copies.size());
        check("content://media/beach.jpg".equals(p.track.get(1).media.uri) && !p.track.get(1).media.standIn(),
                "a picked picture fills its slot");
        check(p.track.get(1).label.equals("beach.jpg"), "a pick is named after its file");
        check("content://media/tune.mp3".equals(p.song.media.uri), "a picked song fills the song slot");
        check(p.words.get(0).text.equals("Summer"), "typed words replace the default (trimmed)");
        typed.put(0, "   ");
        check(TemplatePlan.of(t, fills, typed, SAME).words.get(0).text.equals("@string/template_text_title"), "blank words keep the default");
        check(TemplatePlan.open(t, fills) == 3, "three spaces still to fill");

        TemplateSpec v = builtIn("vertical-short");
        Map<String, TemplatePlan.Fill> pv = new HashMap<>();
        pv.put("video", new TemplatePlan.Fill("content://media/clip.mp4", false, "clip.mp4"));
        TemplatePlan vp = TemplatePlan.of(v, pv, null, SAME);
        check(!vp.track.get(0).still && vp.copies.isEmpty(), "a picked video is a video clip and nothing is copied");
        pv.put("video", new TemplatePlan.Fill("content://media/me.jpg", true, "me.jpg"));
        check(TemplatePlan.of(v, pv, null, SAME).track.get(0).still, "a photo in a video space is a still");

        check(t.source.equals(source) && t.source.equals(read(ASSETS + "templates/slideshow.template.json")),
                "the template's text is unchanged after planning");
        check(t.slot("pic2").standIn.equals("templates/media/picture_2.jpg"), "the filled slot still names its stand-in");
    }

    /** Two projects from one template: two independent sets of copies; the template's files are untouched. */
    static void copies() throws Exception {
        TemplateSpec t = builtIn("slideshow");
        TemplateCopier.Home home = rel -> new FileInputStream(ASSETS + rel);
        File tmp = Files.createTempDirectory("templates-test").toFile();
        File a = new File(tmp, "projectA"), b = new File(tmp, "projectB");
        File[] ca = TemplateCopier.copyInto(TemplatePlan.of(t, null, null, SAME), home, a);
        File[] cb = TemplateCopier.copyInto(TemplatePlan.of(t, null, null, SAME), home, b);
        boolean same = ca.length == 5 && cb.length == 5;
        for (int i = 0; i < ca.length && same; i++) {
            File src = new File(ASSETS + TemplatePlan.of(t, null, null, SAME).copies.get(i).from);
            same = ca[i].isFile() && cb[i].isFile() && sha(ca[i]).equals(sha(src)) && sha(cb[i]).equals(sha(src))
                    && ca[i].getParentFile().equals(new File(a, "assets")) && !ca[i].equals(cb[i]);
        }
        check(same, "each project gets its own byte-for-byte copies in its own assets folder");
        String srcHash = sha(new File(ASSETS + "templates/media/picture_1.jpg"));
        String bHash = sha(cb[0]);
        Files.write(ca[0].toPath(), "edited in project A".getBytes(StandardCharsets.UTF_8));
        check(sha(new File(ASSETS + "templates/media/picture_1.jpg")).equals(srcHash), "changing project A's copy leaves the template's file");
        check(sha(cb[0]).equals(bHash), "changing project A's copy leaves project B's");
        check(ca[0].delete() && new File(ASSETS + "templates/media/picture_1.jpg").isFile(), "deleting project A's copy leaves the template's file");
        for (File f : new File(a, "assets").listFiles()) f.delete();
        for (File f : new File(b, "assets").listFiles()) f.delete();
        new File(a, "assets").delete(); new File(b, "assets").delete(); a.delete(); b.delete(); tmp.delete();
    }

    /** Built-ins first; a pack's clashing id gets the pack's name in front; nothing is dropped. */
    static void shelf() throws Exception {
        TemplateSpec slide = builtIn("slideshow"), intro = builtIn("title-intro");
        List<TemplateShelf.Item> builtIns = Arrays.asList(new TemplateShelf.Item(slide, null, ""), new TemplateShelf.Item(intro, null, ""));
        TemplateSpec own = TemplateSpec.parse(tpl(PIC, "\"a\"", "").replace("\"id\":\"t\"", "\"id\":\"party\""));
        List<TemplateShelf.Item> packs = Arrays.asList(
                new TemplateShelf.Item(slide, "Cool Pack", "Supplies/Packs/Cool Pack"),
                new TemplateShelf.Item(own, "Cool Pack", "Supplies/Packs/Cool Pack"),
                new TemplateShelf.Item(slide, "Cool Pack", "Supplies/Packs/Cool Pack"));
        List<TemplateShelf.Item> all = TemplateShelf.merge(builtIns, packs);
        StringBuilder ids = new StringBuilder();
        for (TemplateShelf.Item i : all) ids.append(i.spec.id).append(' ');
        check(ids.toString().trim().equals("slideshow title-intro cool-pack-slideshow party cool-pack-slideshow-2"),
                "built-ins win an id clash, the pack's is kept under its pack's name: " + ids.toString().trim());
        check(all.get(0).builtIn() && all.get(0).spec == slide, "the built-in slideshow is the one with its own id");
        check(all.get(2).home.equals("Supplies/Packs/Cool Pack") && !all.get(2).builtIn(), "a pack template keeps its pack home");
        check(slide.id.equals("slideshow"), "renaming a pack's copy never renames the built-in");
    }
}
