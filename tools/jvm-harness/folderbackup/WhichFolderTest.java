package com.fadcam.joyfolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fadcam.joyfolder.SharedCopy.Seen;
import com.fadcam.joyfolder.SharedCopy.Turn;

/**
 * FOLD-whichfolder: somebody changes to another Joy Creator folder and back. A note about the other folder said "nothing changed
 * here", and another device's version took the place of newer work. Real folders on disk; the work is a line of text.
 */
public final class WhichFolderTest {

    private static int passed, failed;

    private static void check(String what, boolean ok, Object got) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what + "   got: " + got);
        }
    }

    private static final Map<String, Integer> NONE = Collections.emptyMap();

    /** A Joy Creator folder with the copy of one work in it. */
    static final class Place {
        final JoyFolder jf;
        String text;
        Map<String, Integer> saves = NONE;
        int date, written;

        Place(String name) throws Exception {
            File root = new File(Files.createTempDirectory("whichfolder").toFile(), name);
            root.mkdirs();
            jf = JoyFolder.open(new FileJoyFs(root));
        }

        void otherDevice(String says, boolean counts) {
            text = says;
            date++;
            if (counts) {
                saves = new LinkedHashMap<>(saves);
                saves.merge("other", 1, Integer::sum);
            }
        }
    }

    /** What StudioMirror (with counts) and DrawingLibrary (without) do. */
    static final class App {
        final boolean counts;
        String mine = "start", note;
        final List<String> beside = new ArrayList<>(), versions = new ArrayList<>();
        Turn last;

        App(boolean counts) { this.counts = counts; }

        void look(Place p) { mirror(p, true); }

        void save(Place p, String says) {
            mine = says;
            mirror(p, false);
        }

        private void mirror(Place p, boolean look) {
            Seen seen = Seen.fromJson(note);
            if (seen != null) seen = seen.here(p.jf);
            if (look && seen != null && p.text != null && seen.isAt("p", 1, p.date)) { last = null; return; }   // nothing new, not read
            last = SharedCopy.turn(seen, mine, p.text, p.saves, counts ? 0 : 1);
            switch (last) {
                case SAME: break;
                case TAKE:
                    if (!look) return;
                    versions.add(mine);
                    mine = p.text;
                    break;
                case BOTH: beside.add(p.text);   // and then ours
                case WRITE:
                    p.saves = counts ? SharedCopy.counted(seen, p.saves, "me") : NONE;
                    p.text = mine;
                    p.date++;
                    p.written++;
            }
            note = Seen.next(p.jf, seen, "p", 1, p.date, mine, p.saves).toJson();
        }

        String state() { return last + ", ours " + mine + ", beside " + beside + ", versions " + versions; }
    }

    public static void main(String[] a) throws Exception {
        for (boolean counts : new boolean[]{false, true}) {
            String kind = counts ? "a project: " : "a drawing: ";
            oneFolder(kind, counts);
            thereAndBack(kind, counts);
            unsure(kind, counts);
        }
        manySaves();
        nineFolders();
        names();
        oldApp();
        System.out.println("WhichFolder: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** The plain case: the note is from before folders had names, and the folder is the one it always was. */
    private static void oneFolder(String kind, boolean counts) throws Exception {
        Place x = new Place("X");
        App app = new App(counts);
        app.look(x);
        com.google.gson.JsonObject old = com.google.gson.JsonParser.parseString(app.note).getAsJsonObject();
        old.remove("in");
        app.note = old.toString();
        int written = x.written;
        app.look(x);
        check(kind + "after the update nothing is read, written or doubled", app.last == null && x.written == written && app.beside.isEmpty(), app.state());
        check(kind + "and the note itself is not touched", app.note.equals(old.toString()), app.note);
        x.otherDevice("theirs", counts);
        app.look(x);
        check(kind + "another device's work still comes in by itself", app.mine.equals("theirs") && app.beside.isEmpty(), app.state());
        app.save(x, "ours");
        check(kind + "and ours goes over it", x.text.equals("ours") && app.beside.isEmpty(), app.state());
    }

    private static void thereAndBack(String kind, boolean counts) throws Exception {
        for (int saves = 0; saves < 3; saves++) {
            Place x = new Place("X"), y = new Place("Y");
            App app = new App(counts);
            app.look(x);
            app.look(y);
            for (int i = 0; i < saves; i++) app.save(y, "in Y " + i);
            String ours = app.mine;
            app.look(x);
            check(kind + "back after " + saves + " saves, X untouched: X has ours, nothing doubled",
                    x.text.equals(ours) && app.mine.equals(ours) && app.beside.isEmpty() && app.versions.isEmpty(), app.state());

            x = new Place("X"); y = new Place("Y");
            app = new App(counts);
            app.look(x);
            app.look(y);
            for (int i = 0; i < saves; i++) app.save(y, "in Y " + i);
            x.otherDevice("theirs", counts);
            app.look(x);
            if (saves == 0) check(kind + "not worked on in Y, worked on in X by another: theirs comes in, nothing doubled",
                    app.mine.equals("theirs") && app.beside.isEmpty(), app.state());
            else check(kind + "worked on in Y " + saves + " times and in X by another: both are kept, ours in its place",
                    app.mine.equals(ours) && x.text.equals(ours) && app.beside.equals(Collections.singletonList("theirs")), app.state());
            app.save(x, "on");
            check(kind + "and from there as ever", x.text.equals("on") && app.beside.size() == (saves == 0 ? 0 : 1), app.state());
            app.look(y);
            check(kind + "to Y again: it gets ours", y.text.equals("on") && app.mine.equals("on") && app.beside.size() == (saves == 0 ? 0 : 1), app.state());
        }
    }

    /** It can't be told which folder this is: never theirs in the place of ours. */
    private static void unsure(String kind, boolean counts) throws Exception {
        Place x = new Place("X");
        App app = new App(counts);
        app.look(x);
        x.jf.name = "";
        app.look(x);
        check(kind + "not to be told which folder, the same in it: nothing happens", app.last == Turn.SAME && app.beside.isEmpty(), app.state());
        x.otherDevice("theirs", counts);
        app.look(x);
        check(kind + "not to be told which folder, another's work in it: both are kept", app.mine.equals("start") && app.beside.size() == 1, app.state());
        Place z = new Place("Z");
        z.otherDevice("theirs", counts);
        app = new App(counts);
        app.look(x = new Place("X"));
        app.look(z);
        check(kind + "a folder never used before holds another version: both are kept", app.mine.equals("start") && app.beside.size() == 1, app.state());
        app = new App(counts);
        app.look(x = new Place("X"));
        app.note = app.note.substring(1);
        x.otherDevice("theirs", counts);
        app.look(x);
        check(kind + "a note that can't be read: both are kept", app.mine.equals("start") && app.beside.size() == 1, app.state());
    }

    private static void manySaves() throws Exception {
        Place x = new Place("X"), y = new Place("Y");
        App app = new App(false);
        app.look(x);
        app.look(y);
        for (int i = 0; i < 100; i++) app.save(y, "in Y " + i);
        app.look(x);
        check("a hundred saves in Y: what X had is still known, and not doubled", x.text.equals("in Y 99") && app.beside.isEmpty(), app.state());
    }

    private static void nineFolders() throws Exception {
        List<Place> all = new ArrayList<>();
        App app = new App(false);
        for (int i = 0; i < 10; i++) {
            Place p = new Place("F" + i);
            all.add(p);
            app.look(p);
        }
        int kept = com.google.gson.JsonParser.parseString(app.note).getAsJsonObject().getAsJsonArray("elsewhere").size();
        check("the note remembers eight folders", kept == 8, kept);
        all.get(0).otherDevice("theirs", false);
        app.look(all.get(0));
        check("the one that fell out is as never used: both are kept", app.mine.equals("start") && app.beside.size() == 1, app.state());
        all.get(7).otherDevice("theirs", false);
        app.look(all.get(7));
        check("one still remembered: theirs comes in", app.mine.equals("theirs") && app.beside.size() == 1, app.state());
    }

    private static String card(String id) { return FolderNames.address("com.android.externalstorage.documents", id); }

    private static void names() throws Exception {
        String x = card("primary:Joy Creator"), y = card("primary:Other");
        FolderNames n = new FolderNames(null);
        String first = n.before(x, "x");
        check("the folder in use at the update has the old notes", n.name(x, "x", null, t -> false).equals(first), first);
        n = new FolderNames(n.toJson());
        check("the same at the next start, marked by then", n.name(x, "x", "m1", t -> false).equals(first) && n.before(y, "y").equals(first), n.toJson());
        check("the same when a sync tool cleaned the mark away", n.name(x, "x", null, t -> false).equals(first), n.toJson());
        check("the Documents shortcut is the same place", card("home:Joy").equals(card("primary:Documents/Joy")), card("home:Joy"));
        check("capitals do not count", card("primary:JOY creator").equals(x), x);
        String other = n.name(y, "y", "m2", t -> true);
        check("another folder, another name", !other.equals(first), n.toJson());
        n = new FolderNames(n.toJson());
        check("back, and it is the first one again", n.name(x, "x", "m1", t -> true).equals(first), n.toJson());
        check("a mark that can't be read: not to be told", n.name(x, "x", "", t -> true).isEmpty(), n.toJson());
        check("which passes", n.name(x, "x", "m1", t -> true).equals(first), n.toJson());
        String copy = n.name(card("primary:Copy"), "c", "m1", t -> false);
        check("a copy by hand, or an original out of reach: a name of its own", !copy.equals(first), n.toJson());
        n = new FolderNames(null);
        first = n.name(x, "x", "m1", t -> false);
        check("renamed: nothing lies at the old address", n.name(card("primary:New name"), "n", "m1", "x"::equals).equals(first), n.toJson());
        check("whoever lies at the old address later is another", !n.name(x, "x", "m3", t -> true).equals(first), n.toJson());
        n = new FolderNames(null);
        first = n.before(x, "x");
        String fought = n.name(x, "x", "m1", t -> true);
        fought = n.name(x, "x", "m9", t -> true);
        check("two marks met in the sync: not sure, so a new name", !fought.equals(first) && n.before(x, "x").equals(first), n.toJson());
        check("no mark, a new address: not sure", !n.name(y, "y", null, t -> true).equals(first), n.toJson());
        n = new FolderNames("[{");
        check("the list of names is damaged: nothing old is believed", n.before(x, "x").isEmpty() && !n.name(x, "x", "m1", t -> true).isEmpty(), n.toJson());
        n = new FolderNames(null);
        check("no folder before the update", n.before(null, null).isEmpty(), n.toJson());
        Place p = new Place("marks");
        check("a folder without a mark", FolderNames.markIn(p.jf.fs) == null, "");
        p.jf.writeAtomic(JoyFolder.HIDDEN + "/folder-mark.json", "{\"mark\":\"m\"}".getBytes(StandardCharsets.UTF_8));
        check("its mark", "m".equals(FolderNames.markIn(p.jf.fs)), FolderNames.markIn(p.jf.fs));
        p.jf.writeAtomic(JoyFolder.HIDDEN + "/folder-mark.json", "{\"ma".getBytes(StandardCharsets.UTF_8));
        check("a damaged one", "".equals(FolderNames.markIn(p.jf.fs)), FolderNames.markIn(p.jf.fs));
    }

    /** An app from before this reads what it always read, and passes over the rest. */
    private static void oldApp() throws Exception {
        Place x = new Place("X"), y = new Place("Y");
        App app = new App(true);
        app.look(x);
        app.look(y);
        com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(app.note).getAsJsonObject();
        check("an older app finds its five fields as they were", o.get("place").getAsString().equals("p") && o.get("size").getAsLong() == 1
                && o.get("modified").getAsLong() == y.date && o.get("hash").getAsString().equals("start") && o.get("saves").isJsonObject(), o);
        List<String> files = new ArrayList<>();
        try (java.util.stream.Stream<java.nio.file.Path> s = Files.walk(((FileJoyFs) x.jf.fs).root().toPath())) {
            s.filter(Files::isRegularFile).forEach(f -> files.add(f.getFileName().toString()));
        }
        check("nothing new lies in the folder", !files.contains("folder-mark.json") && !files.toString().contains("name"), files);
    }
}
