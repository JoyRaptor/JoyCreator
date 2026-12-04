import com.fadcam.ui.faditor.sprite.FrameTrack;
import com.fadcam.ui.faditor.sprite.SheetLibrary;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.TapeLabel;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/**
 * Sprite "three missing doors": a sheet made in one project can be brought into another (SPEC_SEMANTIC_CELLS 5.4),
 * and the timeline tape names its keys (5.1). The oracle for the copy is deleting the source project.
 */
public class SheetLibraryTest {
    static int fails = 0;

    static void check(boolean ok, String name) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if (!ok) fails++;
    }

    static SpriteSheet sheet(String id, String name, String uri) {
        SpriteSheet s = new SpriteSheet(id, name, uri);
        s.setGrid(2, 1);
        return s;
    }

    static File project(File root, String id, String name, long saved, SpriteSheet... sheets) throws Exception {
        File dir = new File(root, id);
        dir.mkdirs();
        JsonObject j = new JsonObject();
        j.addProperty("id", id);
        j.addProperty("name", name);
        j.addProperty("lastModified", saved);
        JsonArray a = new JsonArray();
        for (SpriteSheet s : sheets) a.add(s.toJson());
        j.add("spriteSheets", a);
        Files.write(new File(dir, "project.json").toPath(), j.toString().getBytes(StandardCharsets.UTF_8));
        return dir;
    }

    static void delete(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) delete(k);
        f.delete();
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("sheetlib").toFile();
        try {
            byte[] art = {1, 2, 3, 4, 5};
            File a = project(root, "a", "Old film", 100, sheet("hero", "Hero", "project://media/hero.png"));
            new File(a, "media").mkdirs();
            Files.write(new File(a, "media/hero.png").toPath(), art);
            project(root, "b", "Newer film", 200, sheet("hero", "Hero v2", "project://media/gone.png"),
                    sheet("dog", "Dog", "content://pictures/9"));
            File here = project(root, "here", "This film", 300, sheet("mine", "Mine", "content://x/1"));
            new File(root, "broken").mkdirs();
            Files.write(new File(root, "broken/project.json").toPath(), "{\"spriteSheets\": [".getBytes());

            List<SheetLibrary.Entry> found = SheetLibrary.others(root, "here", new HashSet<>());
            check(found.size() == 2, "two sheets offered; this project's own and an unreadable project are skipped ("
                    + found.size() + ")");
            check(!found.isEmpty() && found.get(0).projectName.equals("Newer film"),
                    "the same sheet in two projects is listed once, from the one saved last");
            check(SheetLibrary.others(root, "here", new HashSet<>(Arrays.asList("hero"))).size() == 1,
                    "a sheet this project already has is not offered");
            check(SheetLibrary.bringInto(here, found.get(0).sheet) == null,
                    "a sheet whose picture is gone is refused, not brought over half-made");

            delete(new File(root, "b"));
            found = SheetLibrary.others(root, "here", new HashSet<>());
            SpriteSheet from = found.get(0).sheet;
            from.setCellName(1, "blink");
            SpriteSheet made = SheetLibrary.bringInto(here, from);
            check(made != null && made.getId().equals("hero") && "blink".equals(made.cellName(1)),
                    "brought over with the same id and its cell names");
            delete(a);
            File copy = made == null ? null : new File(new java.net.URI(made.getSheetUri()));
            check(copy != null && copy.isFile() && Arrays.equals(Files.readAllBytes(copy.toPath()), art)
                            && copy.getAbsolutePath().startsWith(here.getAbsolutePath()),
                    "deleting the old project leaves the picture, inside this one");

            check("blink".equals(TapeLabel.of(made, FrameTrack.Key.ofCell(0, 1))), "tape: a named cell shows its name");
            check(TapeLabel.of(made, FrameTrack.Key.ofCell(0, 0)) == null, "tape: an unnamed cell shows nothing");
            check(TapeLabel.of(made, FrameTrack.Key.ofPreset(0, "nope")) == null, "tape: a lost animation shows nothing");
            made.getPresets().add(new SpriteSheet.Preset("w", "Walk"));
            check("Walk".equals(TapeLabel.of(made, FrameTrack.Key.ofPreset(0, "w"))), "tape: an animation shows its name");
            check(TapeLabel.room(100, 160, 500, 3) == 57 && TapeLabel.room(100, 700, 130, 3) == 27
                    && TapeLabel.room(100, 100, 500, 3) == 0, "tape: the words stop at the next key or the end");
        } finally {
            delete(root);
        }
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
