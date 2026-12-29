import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.ui.library.LibraryFilter;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;
import com.fadcam.ui.library.PackContents;
import com.fadcam.ui.library.ProjectTags;
import com.fadcam.ui.library.ProjectTagsFile;
import com.fadcam.ui.library.ProjectVoiceovers;
import com.fadcam.ui.library.SupplyGroup;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * W1-P082 project tags, W1-P085 the supplies row, FILE-d pack sizes and voiceovers: the pure parts of the Library
 * work of 12-09. Run by tools/jvm-harness/run-librarytags.sh. Each block was seen to fail on a deliberate break
 * first (see the FILE-1 card, 12-09 section).
 */
public class LibraryTagsTest {

    private static int pass, fail;

    private static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL: " + what); }
    }

    private static void eq(Object want, Object got, String what) {
        check(want == null ? got == null : want.equals(got), what + " (want " + want + ", got " + got + ")");
    }

    public static void main(String[] a) throws Exception {
        tagsModel();
        manyProjects();
        handEdited();
        tagsFile();
        filter();
        supplyShelves();
        packs();
        voiceovers();
        System.out.println("LibraryTagsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    // ── ProjectTags ─────────────────────────────────────────────────────────

    /** Thousands of cards get their tags in one go; each must be what asking for that one project says. */
    private static void manyProjects() {
        StringBuilder b = new StringBuilder("{\"projects\":[{\"name\":\"  \",\"tags\":[\"nobody\"]}");
        List<LibraryItem> all = new ArrayList<>();
        for (int i = 0; i < 4000; i++) {
            // By id, by hand with no id, the same name twice (the first wins), an id that is not this project's, none at all.
            String name = i % 5 == 2 ? "Café twin" : i % 5 == 4 ? " " : "Café project " + i;
            if (i % 5 != 4) b.append(",{\"name\":\"").append(i % 5 == 1 ? name.toUpperCase() + " " : name).append("\",\"tags\":[\"b").append(i % 7).append("\",\"a\"]")
                    .append(i % 5 == 0 ? ",\"id\":\"id" + i + "\"" : i % 5 == 3 ? ",\"id\":\"other" + i + "\"" : "").append("}");
            LibraryItem it = new LibraryItem("p" + i, LibraryKind.PROJECTS, name, i, -1, false);
            it.projectId = "id" + i;
            all.add(it);
        }
        ProjectTags t = ProjectTags.parse(b.append("]}").toString());
        java.lang.management.ThreadMXBean cpu = java.lang.management.ManagementFactory.getThreadMXBean();
        long at = cpu.getCurrentThreadCpuTime();
        t.applyTo(all);
        long ms = (cpu.getCurrentThreadCpuTime() - at) / 1_000_000;
        int wrong = 0, tagged = 0;
        for (LibraryItem it : all) {
            if (!it.tags.equals(t.tagsOf(it.projectId, ProjectTags.nameFor(it)))) wrong++;
            if (!it.tags.isEmpty()) tagged++;
        }
        eq(0, wrong, "4,000 cards carry what asking for each says");
        eq(2400, tagged, "and the ones that have tags have them");
        check(ms < 700, "4,000 projects tagged by hand are put on their cards at once (" + ms + " ms)");
    }


    static void tagsModel() {
        ProjectTags t = ProjectTags.parse(null);
        check(t.readable(), "no file reads as a fresh store");
        check(t.add("p1", "Beach day", "  #Holiday   trip "), "a tag is added");
        eq(Collections.singletonList("Holiday trip"), t.tagsOf("p1", "Beach day"), "a tag is trimmed, spaces run together, # dropped");
        check(!t.add("p1", "Beach day", "holiday TRIP"), "the same tag in another case is not added twice");
        t.add("p1", "Beach day", "kids");
        t.add("p1", "Beach day", "Take 10");
        t.add("p1", "Beach day", "Take 2");
        eq(Arrays.asList("Holiday trip", "kids", "Take 2", "Take 10"), t.tagsOf("p1", "Beach day"), "tags in reading order");
        String longTag = "abcdefghijklmnopqrstuvwxyz0123456789XYZ";
        t.add("p2", "Picnic", longTag);
        eq(ProjectTags.MAX_TAG, t.tagsOf("p2", "Picnic").get(0).length(), "a long tag is cut to the limit");

        // found by id after a rename anywhere (the name passed is the new one)
        eq(4, t.tagsOf("p1", "Beach day 2026").size(), "a project renamed elsewhere keeps its tags (found by id)");
        check(t.renamed("p1", "Beach day", "Seaside"), "rename moves the entry's name");
        check(t.toJson().contains("\"Seaside\"") && !t.toJson().contains("\"Beach day\""), "the file reads the new name");

        // remove
        check(t.remove("p1", "Seaside", "KIDS"), "a tag comes off, case ignored");
        check(!t.remove("p1", "Seaside", "kids"), "removing it twice changes nothing");
        t.remove("p2", "Picnic", longTag);
        check(!t.toJson().contains("Picnic"), "a project with no tags left is not written");

        // another project with the same name does not inherit tags held under an id
        eq(Collections.emptyList(), t.tagsOf("other-id", "Seaside"), "same name, other id: no tags");

        // applyTo: projects only, matched by the stored name when the card shows another
        LibraryItem proj = new LibraryItem("project:p1", LibraryKind.PROJECTS, "clip.mp4", 1, -1, false);
        proj.projectId = "p1";
        proj.searchAlias = "Seaside";
        LibraryItem pic = new LibraryItem("folder:x.png", LibraryKind.IMAGES, "x", 1, 1, false);
        pic.projectId = "p1";
        t.applyTo(Arrays.asList(proj, pic));
        eq(3, proj.tags.size(), "a project card gets its tags");
        check(pic.tags.isEmpty(), "anything that is not a project gets none");

        ProjectTags u = ProjectTags.parse(null);
        u.add("a", "A", "travel");
        u.add("b", "B", "Travel");
        u.add("b", "B", "art");
        eq(Arrays.asList("art", "travel"), u.allTags(), "every tag once, sorted");
    }

    static void handEdited() {
        // typed by hand: no ids, a trailing comma, a tag written as a string, junk to skip
        String hand = "{\n \"projects\": [\n"
                + "  { \"name\": \"Café trip\", \"tags\": \"food\" },\n"
                + "  { \"name\": \"Garden\", \"tags\": [\"plants\", 2026, null, \"\", \"plants\", [\"x\"]] },\n"
                + "  { \"tags\": [\"orphan\"] },\n"
                + "  \"not an entry\",\n"
                + " ],\n}";
        ProjectTags t = ProjectTags.parse(hand);
        check(t.readable(), "a trailing comma typed by hand is forgiven");
        eq(Collections.singletonList("food"), t.tagsOf("id-cafe", "cafe trip"), "found by name, accents and case ignored; a lone string is a tag");
        eq(Arrays.asList("2026", "plants"), t.tagsOf(null, "Garden"),
                "a bare number is a tag; nulls, empties, lists and repeats are skipped");
        check(!t.allTags().contains("orphan"), "an entry with no name and no id is skipped");
        // the app writing it gives the hand entry the project's id, so later renames follow it
        t.add("id-cafe", "Café trip", "summer");
        check(t.toJson().contains("\"id\": \"id-cafe\""), "a hand entry gets the id once the app writes it");
        eq(2, t.tagsOf("id-cafe", "Renamed later").size(), "and is found by id after that");

        ProjectTags m = ProjectTags.parse("{\"projects\": {\"Garden\": [\"plants\"], \"Sea\": \"blue\"}}");
        eq(Collections.singletonList("blue"), m.tagsOf(null, "Sea"), "the short form name -> tags is accepted");
        eq(Collections.singletonList("plants"), m.tagsOf(null, "garden"), "short form, name case ignored");

        check(!ProjectTags.parse("{ this is not json").readable(), "broken text is not readable");
        check(!ProjectTags.parse("[1,2]").readable(), "a list at the top is not readable");
        check(ProjectTags.parse("   ").readable(), "blank is a fresh store");
        check(ProjectTags.parse("{ this is not json").allTags().isEmpty(), "broken text reads as no tags, never a crash");
        check(ProjectTags.parse("{\"projects\": 5}").allTags().isEmpty(), "a wrong shape reads as no tags");
    }

    // ── ProjectTagsFile, on a real folder on disk ───────────────────────────

    static void tagsFile() throws Exception {
        File dir = Files.createTempDirectory("tags").toFile();
        try {
            JoyFolder jf = JoyFolder.open(new FileJoyFs(dir));
            ProjectTags none = ProjectTagsFile.update(jf, t -> false, 1000L);
            check(none.allTags().isEmpty() && !new File(dir, ProjectTagsFile.NAME).exists(), "a change that changes nothing writes nothing");

            ProjectTagsFile.update(jf, t -> t.add("p1", "Beach day", "holiday"), 1000L);
            File f = new File(dir, ProjectTagsFile.NAME);
            check(f.isFile(), "Tags.json is written at the top of the folder");
            String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            check(text.contains("\"about\"") && text.contains("\n  \"projects\""), "the file is readable: an about line, pretty printed");

            JoyFolder again = JoyFolder.open(new FileJoyFs(dir));   // as after a reinstall
            eq(Collections.singletonList("holiday"), ProjectTagsFile.read(again).tagsOf("p1", "Beach day"), "tags read back from the folder");

            ProjectTagsFile.update(again, t -> t.renamed("p1", "Beach day", "Seaside"), 2000L);
            check(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).contains("Seaside"), "a rename is written");

            // a hand edit that broke the file: kept in the Trash, as it was, before the new one is written
            String broken = "{ \"projects\": [ { \"name\": \"Seaside\" \"tags\": [\"holiday\"] } ";
            Files.write(f.toPath(), broken.getBytes(StandardCharsets.UTF_8));
            check(ProjectTagsFile.read(again).allTags().isEmpty(), "a broken file reads as no tags");
            ProjectTagsFile.update(again, t -> t.add("p1", "Seaside", "sea"), 3000L);
            List<JoyFolder.TrashItem> trash = again.trashItems();
            check(trash.size() == 1 && trash.get(0).originalName().equals(ProjectTagsFile.NAME), "the broken file went to the Trash");
            if (!trash.isEmpty()) {
                byte[] kept = again.readAll(JoyFolder.TRASH + "/" + trash.get(0).name);
                eq(broken, new String(kept, StandardCharsets.UTF_8), "the Trash copy is the person's text, byte for byte");
            }
            eq(Collections.singletonList("sea"), ProjectTagsFile.read(again).tagsOf("p1", "Seaside"), "and the new file holds the change");
            ProjectTagsFile.update(again, t -> t.add("p1", "Seaside", "boats"), 4000L);
            eq(1, again.trashItems().size(), "a readable file is never sent to the Trash");

            check(ProjectTagsFile.isTagsFile("Tags.json") && ProjectTagsFile.isTagsFile("tags.json"), "the tags file is known by name");
            check(!ProjectTagsFile.isTagsFile("Client A/Tags.json"), "only the one at the top");
        } finally {
            delete(dir);
        }
    }

    // ── LibraryFilter: tags ─────────────────────────────────────────────────

    static void filter() {
        LibraryItem a = project("a", "Beach day", "holiday", "Kids");
        LibraryItem b = project("b", "Garden", "plants");
        LibraryItem c = project("c", "Café trip", "Holiday");
        LibraryItem pic = new LibraryItem("folder:h.png", LibraryKind.IMAGES, "holiday snap", 1, 1, false);
        List<LibraryItem> all = Arrays.asList(a, b, c, pic);

        LibraryFilter f = new LibraryFilter();
        f.setQuery("kids");
        eq(Collections.singletonList(a), f.apply(all), "search finds a project by its tag");
        f.setQuery("");
        check(LibraryFilter.hasTag(c, "HOLIDAY") && !LibraryFilter.hasTag(b, "holiday"), "hasTag ignores case");
        check(LibraryFilter.hasTag(b, null), "no tag chosen passes everything");

        Map<String, Integer> counts = f.tagCounts(all);
        eq(Arrays.asList("holiday", "Kids", "plants"), new ArrayList<>(counts.keySet()), "the tag row: each tag once, in reading order");
        eq(2, counts.get("holiday"), "two projects carry holiday (any case)");
        f.setQuery("garden");
        eq(Collections.singletonList("plants"), new ArrayList<>(f.tagCounts(all).keySet()), "the tag row follows the search");
        f.setQuery("");

        f.setKind(LibraryKind.PROJECTS);
        f.setNarrowing(it -> LibraryFilter.hasTag(it, "holiday"));
        List<LibraryItem> shown = f.apply(all);
        check(shown.size() == 2 && shown.contains(a) && shown.contains(c), "choosing a tag shows only projects carrying it");
        f.setKind(LibraryKind.IMAGES);
        check(!f.hasNarrowing(), "another chip lets go of the tag");
    }

    private static LibraryItem project(String id, String name, String... tags) {
        LibraryItem it = new LibraryItem("project:" + id, LibraryKind.PROJECTS, name, 1, -1, false);
        it.projectId = id;
        it.tags = Arrays.asList(tags);
        return it;
    }

    // ── SupplyGroup ─────────────────────────────────────────────────────────

    static void supplyShelves() {
        eq(SupplyGroup.BRUSHES, shelf("Soft pencil.brush.json"), "a brush");
        eq(SupplyGroup.PAPERS, shelf("Cold press.paper.json"), "a paper");
        eq(SupplyGroup.PALETTES, shelf("Dusk.palette.json"), "a palette");
        eq(SupplyGroup.GRADES, shelf("Teal orange.grade.json"), "a grade");
        eq(SupplyGroup.GRADES, shelf("Film.cube"), "a LUT is a grade");
        eq(SupplyGroup.CAPTIONS, shelf("Bold pop.caption.json"), "a caption style");
        eq(SupplyGroup.CAPTIONS, shelf("Bars.waveform.json"), "a waveform style sits with captions");
        eq(SupplyGroup.LOOKS, shelf("Dust.text.json"), "a TextLab look");
        eq(SupplyGroup.LOOKS, shelf("Tunnel.vis.json"), "a VisLab look");
        eq(SupplyGroup.FONTS, shelf("Inter.ttf"), "a font");
        LibraryItem pack = new LibraryItem("folder:Supplies/Packs/Film titles", LibraryKind.SUPPLIES, "Film titles", 1, -1, false);
        pack.fileKind = FileKind.PLUGIN;
        eq(SupplyGroup.PACKS, SupplyGroup.of(pack), "an installed pack");
        LibraryItem clip = new LibraryItem("folder:a.mp4", LibraryKind.CLIPS, "a", 1, 1, false);
        clip.fileKind = FileKind.VIDEO;
        eq(null, SupplyGroup.of(clip), "a clip is no supply");
    }

    private static SupplyGroup shelf(String file) {
        LibraryItem it = new LibraryItem("folder:" + file, LibraryKind.SUPPLIES, FileKind.baseOf(file), 1, 1, false);
        it.fileKind = FileKind.of(file);
        it.fileName = file;
        return SupplyGroup.of(it);
    }

    // ── PackContents ────────────────────────────────────────────────────────

    static void packs() throws Exception {
        File dir = Files.createTempDirectory("pack").toFile();
        try {
            File pack = new File(dir, "Supplies/Packs/Film titles");
            write(new File(pack, "joypack.json"), 40);
            write(new File(pack, "Looks/Dust.text.json"), 100);
            write(new File(pack, "Looks/Dust.5x4.sprite.webp"), 1000);
            write(new File(pack, "Brushes/Ink.brush.json"), 60);
            write(new File(pack, "readme.txt"), 7);
            write(new File(pack, ".installing/junk.brush.json"), 5000);
            FileJoyFs fs = new FileJoyFs(dir);
            PackContents pc = PackContents.read(fs, "Supplies/Packs/Film titles");
            eq(1207L, pc.bytes, "a pack's size is every file in it, hidden work left out");
            List<String> listed = new ArrayList<>();
            for (PackContents.File f : pc.files) if (f.listed()) listed.add(f.path);
            Collections.sort(listed);
            eq(Arrays.asList("Supplies/Packs/Film titles/Brushes/Ink.brush.json",
                    "Supplies/Packs/Film titles/Looks/Dust.5x4.sprite.webp",
                    "Supplies/Packs/Film titles/Looks/Dust.text.json"), listed,
                    "presets and their moving previews are listed; the manifest and a readme are not");
            check(!pc.cut, "a small pack is read whole");
        } finally {
            delete(dir);
        }
    }

    // ── voiceovers ──────────────────────────────────────────────────────────

    static void voiceovers() {
        check(ProjectVoiceovers.isVoiceover("Voiceover", "content://x/document/primary%3AJoy%2Fsound.wav"), "the Studio's label");
        check(ProjectVoiceovers.isVoiceover(null, "file:///data/user/0/app/files/faditor_audio/voiceover_1733.wav"), "the recorder's file name");
        check(ProjectVoiceovers.isVoiceover("Narration", "content://t/document/primary%3AJoy%20Creator%2Fvoiceover_1.wav"), "a folder copy keeps its file name");
        check(!ProjectVoiceovers.isVoiceover("Extracted audio", "file:///x/song.mp3"), "music is not a voiceover");
        check(!ProjectVoiceovers.isVoiceover(null, null), "nothing is not a voiceover");
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private static void write(File f, int bytes) throws Exception {
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), new byte[bytes]);
    }

    private static void delete(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) delete(k);
        f.delete();
    }
}
