import cc.joycreator.avatar.file.FileMoves;

import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/** A renamed character's or scene's file follows its name, in a real folder on the PC: one file, one card, and old paths still lead to it. */
public class FileMovesTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static String write(JoyFolder jf, String rel) throws Exception {
        jf.writeAtomic(rel, "{}".getBytes(StandardCharsets.UTF_8));
        jf.index.put(rel, 2, 1, null, null);
        return rel;
    }

    /** The cards the Menu would show for this kind of file. */
    static int cards(JoyFolder jf, FileKind kind) {
        int n = 0;
        for (FolderIndex.Item it : jf.index.items()) if (FileKind.of(it.path.substring(it.path.lastIndexOf('/') + 1)) == kind) n++;
        return n;
    }

    public static void main(String[] a) throws Exception {
        File root = new File(a[0]);
        Files.createDirectories(root.toPath());
        JoyFolder jf = JoyFolder.open(new FileJoyFs(root));
        String bob = write(jf, "Bob.character.json");
        String rob = FileMoves.rename(jf, bob, "Rob", FileKind.CHARACTER);
        ok("Rob.character.json".equals(rob) && jf.fs.stat(rob) != null && jf.fs.stat(bob) == null, "the file follows the new name (" + rob + ")");
        ok(cards(jf, FileKind.CHARACTER) == 1 && jf.index.get(bob) == null, "one card, no ghost of the old name");
        ok(rob.equals(FileMoves.rename(jf, rob, "Rob", FileKind.CHARACTER)), "the same name is no change");
        ok(rob.equals(FileMoves.rename(jf, rob, "  ", FileKind.CHARACTER)), "no name is no change");
        String two = write(jf, "Bob 2.character.json");
        write(jf, "Bob.character.json");
        ok(two.equals(FileMoves.rename(jf, two, "Bob", FileKind.CHARACTER)), "a numbered file stays while another has the plain name");
        ok("Rob 2.character.json".equals(FileMoves.rename(jf, two, "Rob", FileKind.CHARACTER)) && jf.fs.stat(rob) != null, "a taken name gets a number, nothing is written over");
        int had = cards(jf, FileKind.CHARACTER);
        String low = FileMoves.rename(jf, rob, "rob", FileKind.CHARACTER);           // (a PC's disk may refuse a change of capitals only: then it stays)
        ok(low.equalsIgnoreCase(rob) && jf.fs.stat(low) != null && cards(jf, FileKind.CHARACTER) == had, "only the capitals changed: still one file, still there (" + low + ")");
        String odd = FileMoves.rename(jf, low, "Who: me/you?", FileKind.CHARACTER);
        ok(odd.startsWith("Who") && odd.endsWith(".character.json") && jf.fs.stat(odd) != null, "a name with signs a file cannot have (" + odd + ")");
        jf.fs.mkdirs("Work");
        String sc = write(jf, "Work/Meadow.scene.json");
        ok("Work/The park.scene.json".equals(FileMoves.rename(jf, sc, "The park", FileKind.SCENE)) && cards(jf, FileKind.SCENE) == 1, "a scene in a subfolder follows its name there");
        // who still knows the old path
        Map<String, String> m = FileMoves.with(new LinkedHashMap<>(), "A", "B");
        m = FileMoves.with(m, "B", "C");
        ok("C".equals(m.get("A")) && "C".equals(m.get("B")), "two renames in a row: every old path leads to the file (" + m + ")");
        m = FileMoves.with(m, "C", "A");
        ok(m.get("A") == null && "A".equals(m.get("B")) && "A".equals(m.get("C")), "its first name back: no path leads in a circle (" + m + ")");
        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
