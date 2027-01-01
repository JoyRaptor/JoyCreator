package cc.joycreator.foldergone;

import static cc.joycreator.foldergone.GonePassTest.run;
import static cc.joycreator.foldergone.Rig.check;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.SharedCopy;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;

/**
 * FOLD-whichfolder: the sync's record says that a project's file was deleted, and there is no note of it. Work done since its last
 * copy is not in what was deleted, so the project is written again. The real shelf; Studio's answers are made up.
 */
public class NewerWorkTest {

    /** The Studio of {@link ShelvesTest}, which can also say that a save waits. */
    static final class Studio implements ProjectShelf.Studio {
        final ShelvesTest.Studio s;
        boolean waits;

        Studio(ShelvesTest.Studio s) { this.s = s; }

        @Override public String placeOf(String id) { return s.placeOf(id); }
        @Override public String inStep(String id, FolderIndex.Item item) { return s.inStep(id, item); }
        @Override public SharedCopy.Seen lastCopy(String id) { return waits ? null : s.lastCopy(id); }
        @Override public boolean saveWaits(String id) { return waits; }
        @Override public String says(JsonObject form) { return s.says(form); }
        @Override public String sidecars(File dir) { return s.sidecars(dir); }
        @Override public byte[] folderForm(JoyFolder jf, String id) { return s.folderForm(jf, id); }
        @Override public boolean busy(String id) { return s.busy(id); }
        @Override public void moved(JoyFolder jf, String id, String path) { s.moved(jf, id, path); }
        @Override public void gone(JoyFolder jf, String id) { s.gone(jf, id); }
        @Override public void write(JoyFolder jf, String id) throws IOException { s.write(jf, id); }
    }

    static final String PLACE = "Promo/Promo.joyproject";
    static Studio studio;

    /** A project whose file the sync took out of the folder; this device never noted it. */
    static Rig deleted() throws IOException {
        Rig r = ShelvesTest.rig();
        studio = new Studio(ShelvesTest.studio);
        r.more = new Shelf[]{new ProjectShelf(ShelvesTest.projects, ShelvesTest.putAway, studio)};
        r.start();
        ShelvesTest.project(r, "p1", "Promo", 0);
        r.away(PLACE);
        return r;
    }

    static void saved(Rig r, String name, long after) throws IOException {
        File f = new File(ShelvesTest.projects, "p1/project.json");
        Files.write(f.toPath(), ("{\"id\":\"p1\",\"name\":\"" + name + "\"}").getBytes(StandardCharsets.UTF_8));
        f.setLastModified(ShelvesTest.studio.last.get("p1").modified + after);
    }

    static boolean held(Rig r) throws IOException {
        new SyncRecordTest.Book(r).removed(PLACE).to(r.date() + 1);
        r.notes.first(r.jf, r.more[0]);
        return r.notes.here(r.jf, ProjectShelf.KIND).contains("p1");
    }

    static void kept(String what, Rig r) throws IOException {
        check(what + ": it is not held back, so it is written again", !held(r), r.notes.here(r.jf, ProjectShelf.KIND));
        r.look();
        r.later();
        check(what + ": and is not in the Trash", ShelvesTest.inApp("p1") && r.trash().isEmpty(), r.trash());
    }

    static void gone(String what, Rig r) throws IOException {
        check(what + ": it is held back", held(r), r.notes.here(r.jf, ProjectShelf.KIND));
        r.look();
        r.later();
        check(what + ": and goes to the Trash", !ShelvesTest.inApp("p1") && r.trash().size() == 1, r.trash());
    }

    public static void main(String[] a) {
        run("worked on since its last copy", () -> {
            Rig r = deleted();
            saved(r, "More", 5_000);
            kept("worked on", r);
        });
        run("a save still waits for its copy", () -> {
            Rig r = deleted();
            studio.waits = true;
            kept("a save waits", r);
        });
        run("not worked on", () -> gone("not worked on", deleted()));
        run("saved again with nothing changed", () -> {
            Rig r = deleted();
            saved(r, "Promo", 5_000);
            gone("nothing changed", r);
        });
        run("its form is another one, without a save since", () -> {
            Rig r = deleted();
            saved(r, "More", -5_000);
            gone("no save since", r);
        });
        run("last copied in another folder", () -> {
            Rig r = deleted();
            JoyFolder other = new Rig().jf;
            SharedCopy.Seen there = ShelvesTest.studio.last.get("p1");
            SharedCopy.Seen note = SharedCopy.Seen.next(other, null, there.place, there.size, there.modified, there.hash, new HashMap<>()).here(r.jf);
            ShelvesTest.studio.last.put("p1", note);
            if (note.place == null) ShelvesTest.studio.places.remove("p1");   // as StudioMirror answers
            kept("copied elsewhere", r);
        });
        System.out.println("NewerWork: " + Rig.passed + " passed, " + Rig.failed + " failed");
        if (Rig.failed > 0) System.exit(1);
    }
}
