import cc.joycreator.avatar.file.SaveLedger;
import cc.joycreator.avatar.file.SaveTroubles;

import java.util.ArrayList;
import java.util.List;

/** The audit's R2 and R4: where a character was saved belongs to that character, and two saves of a new one make one file. */
public class SaveLedgerTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    /** A folder: a path of null makes a new file; a renamed character's file follows its name. */
    static final class Folder implements SaveLedger.Saver<String> {
        final List<String> files = new ArrayList<>();
        int renames;

        public String save(String doc, String path, boolean renamed) {
            if (path == null) {
                String made = doc + (files.isEmpty() ? "" : " " + (files.size() + 1)) + ".character";
                files.add(made);
                return made;
            }
            if (!renamed) return path;
            renames++;
            files.remove(path);
            files.add(doc + ".character");
            return doc + ".character";
        }
    }

    public static void main(String[] a) {
        Folder f = new Folder();
        SaveLedger led = new SaveLedger();
        // R4: two saves of a never-saved character queued before the first finished; the second is of the object an edit made (find 1)
        String p1 = led.run("u1", "New character", "New character", null, f);
        String p2 = led.run("u1", "New character", new String("New character"), null, f);
        ok(f.files.size() == 1 && p1.equals(p2), "two saves of a new character make one file (" + f.files + ")");
        // R2: A's save names A's file; Topps (another character, no place) must not take it
        ok(led.pathOf("u2") == null, "another character has no path because of A's save");
        led.adopt("u2", null, "Topps");
        String pt = led.run("u2", "Topps", "Topps", null, f);
        ok(f.files.size() == 2 && !pt.equals(p1), "Topps is saved to its own file, not over A's");
        ok(p1.equals(led.pathOf("u1")), "A is still where it was");
        led.adopt("u1", null, "New character");
        ok(p1.equals(led.pathOf("u1")), "A back on the stage with no place given is still known");
        // a character opened from the folder keeps its place
        led.adopt("u3", "Pip.character", "Pip");
        f.files.add("Pip.character");
        ok("Pip.character".equals(led.run("u3", "Pip", "Pip", null, f)) && f.files.size() == 3 && f.renames == 0, "an opened character is saved over its own file");
        // a new name: its file is renamed once, and a save asked for before that goes to it under the new name (finds 7, 8)
        String bob = led.run("u3", "Bob", "Bob", "Pip.character", f);
        String late = led.run("u3", "Bob", "Bob", "Pip.character", f);
        ok("Bob.character".equals(bob) && "Bob.character".equals(late) && f.renames == 1 && f.files.size() == 3, "a rename moves the file once, a late save follows it (" + late + ", " + f.renames + ")");
        // the Menu renames a file
        ok("u3".equals(led.renamed("Bob.character", "Rob.character", "Rob")) && "Rob.character".equals(led.pathOf("u3")), "a card renamed in the Menu is known by its new place");
        ok("Rob.character".equals(led.run("u3", "Rob", "Rob", "Pip.character", f)) && f.renames == 1, "and saved there, whatever old place the save was asked with");
        ok(led.renamed("Nobody.character", "Somebody.character", "x") == null, "a file nothing here knows belongs to nobody");
        // two files that share a uid (copied by hand): the one asked for is written, not the other
        led.adopt("u3", "Copy.character", "Rob");
        ok("Rob.character".equals(led.run("u3", "Rob", "Rob", "Rob.character", f)), "a save goes to the file it was asked for");
        // found by a scene: only when nothing is known yet (find 2)
        ok(led.found("u4", "Shelf.character", "Shelf") && "Shelf.character".equals(led.run("u4", "Shelf", "Shelf", null, f)), "a character a scene found by its uid is saved in its own file");
        ok(!led.found("u4", "Other.character", "Shelf") && "Shelf.character".equals(led.pathOf("u4")), "a second find does not move it");
        // a save that fails leaves the place and the name as they were
        led.run("u4", "Shelby", "Shelby", null, (doc, path, renamed) -> null);
        ok("Shelby.character".equals(led.run("u4", "Shelby", "Shelby", null, f)), "a rename the folder missed is done at the next save");

        // find 5: said once per outage, and what left the stage is still owed
        SaveTroubles<String> t = new SaveTroubles<>();
        ok(t.failed("u1", "A", "A.character", false, t.turn()) && t.owed().isEmpty(), "the first failure is said; the one on the stage is not owed");
        ok(!t.failed("u1", "A", "A.character", false, t.turn()), "the next one is not said again");
        ok(!t.failed("u1", "A2", "A.character", true, t.turn()) && t.owed().size() == 1 && "A2".equals(t.owed().get(0).doc), "one that left the stage unsaved is owed, as it was last");
        t.failed("u2", "B", null, true, t.turn());
        t.kept("u1", t.turn());
        ok(t.owed().size() == 1 && "u2".equals(t.owed().get(0).uid), "a save that works pays its own");
        ok(t.failed("u2", "B", null, true, t.turn()) && t.owed().size() == 1, "and a new outage is said again");
        t.failed("u5", "E", "E.character", true, t.turn());
        ok(t.owed("u5") != null && "E".equals(t.owed("u5").doc) && t.owed("u9") == null, "what is owed for one is found by its uid");
        t.forget("u5");
        ok(t.owed("u5") == null && t.owed().size() == 1 && !t.failed("u2", "B", null, true, t.turn()), "an undone or deleted one is not written any more, and the outage is not said twice");
        t.failed("u6", "F", "F.character", true, t.turn());
        t.forgetFile(null);
        t.forgetFile("F.character");
        ok(t.owed().size() == 1 && t.owed("u2") != null, "one deleted is known by its file; one with no file yet stays");
        // left the stage while an older save of it still ran, and opened again before its own save had its turn
        long older = t.turn();
        t.leaves("u7", "G2", "G.character");
        ok(t.owed("u7") != null && "G2".equals(t.owed("u7").doc), "one that leaves changed is owed at once, before its save has failed");
        t.kept("u7", older);
        ok(t.owed("u7") != null, "an older save that works does not pay for what came after it");
        t.failed("u7", "G1", "G.character", true, older);
        ok("G2".equals(t.owed("u7").doc), "nor does an older one that fails take its place");
        t.kept("u7", t.turn());
        ok(t.owed("u7") == null, "its own save does");
        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
