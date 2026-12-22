import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.studio.SceneDropCopy;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * FILE-b (2026-12-22): a scene sent from the Avatar room to Studio is kept in the app's own files (avatar_scene_drops) and the
 * project's characters point at that file. An uninstall deleted it and the project came back without its cast. The drop is
 * now kept in the Joy Creator folder too, and read back from there when the app's copy is gone.
 */
public class SceneDropCopyTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    static void write(File f, String s) throws Exception {
        f.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(s.getBytes(StandardCharsets.UTF_8)); }
    }

    static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    static File temp(String p) throws Exception { return Files.createTempDirectory(p).toFile(); }

    public static void main(String[] args) throws Exception {
        File app = temp("scenedrops-app");
        File drops = new File(app, "avatar_scene_drops");
        write(new File(drops, "aaaa.scene.json"), "{\"scene\":\"A\"}");
        write(new File(drops, "bbbb.scene.json"), "{\"scene\":\"B\"}");
        write(new File(drops, "cccc.scene.json.part"), "{\"half");       // half-written: left
        write(new File(drops, "notes.txt"), "not a scene");              // not a drop: left
        File folderDir = temp("scenedrops-folder");
        JoyFolder jf = JoyFolder.open(new FileJoyFs(folderDir));

        // 1 every drop goes into the folder's hidden area, once
        int n = SceneDropCopy.copyForward(jf, drops);
        check(n == 2, "two drops copied (got " + n + ")");
        File kept = new File(folderDir, JoyFolder.HIDDEN + "/scene-drops");
        String[] names = kept.list();
        if (names != null) Arrays.sort(names);
        check(names != null && Arrays.equals(names, new String[]{"aaaa.scene.json", "bbbb.scene.json"}),
                "the folder keeps exactly the two drops (" + (names == null ? "none" : String.join(",", names)) + ")");
        check(read(new File(kept, "aaaa.scene.json")).equals("{\"scene\":\"A\"}"), "the kept copy is the same text");
        check(SceneDropCopy.copyForward(jf, drops) == 0, "a second run copies nothing");
        check(new File(drops, "aaaa.scene.json").isFile(), "the app's own copy stays");

        // 2 keep one drop as it is made
        File d = new File(drops, "dddd.scene.json");
        write(d, "{\"scene\":\"D\"}");
        check(SceneDropCopy.keep(jf, d), "keep() puts a new drop in the folder");
        check(new File(kept, "dddd.scene.json").isFile(), "the new drop is in the folder");
        check(!SceneDropCopy.keep(jf, new File(drops, "cccc.scene.json.part")), "keep() refuses a half-written file");

        // 3 after an uninstall the app's files are gone: the drop comes back from the folder
        File app2 = temp("scenedrops-app-reinstalled");
        File gone = new File(new File(app2, "avatar_scene_drops"), "aaaa.scene.json");
        JoyFolder jf2 = JoyFolder.open(new FileJoyFs(folderDir));
        check(!gone.exists(), "(setup) the reinstalled app has no drop");
        check(SceneDropCopy.restore(jf2, gone), "restore() finds the drop in the folder");
        check(gone.isFile() && read(gone).equals("{\"scene\":\"A\"}"), "the drop is back at the path the project names, same text");
        check(SceneDropCopy.restore(jf2, gone), "restore() of a file that is there is a yes, and touches nothing");
        File never = new File(new File(app2, "avatar_scene_drops"), "zzzz.scene.json");
        check(!SceneDropCopy.restore(jf2, never), "restore() of a drop the folder never had is a no");
        check(!never.exists(), "and makes no file");
        check(!SceneDropCopy.restore(null, new File(new File(app2, "avatar_scene_drops"), "bbbb.scene.json")), "no folder: a no, no crash");

        // 4 a ref that is not a drop is never looked up in the folder
        File other = new File(app2, "elsewhere/aaaa.scene.json");
        check(!SceneDropCopy.restore(jf2, other), "a file outside avatar_scene_drops is not restored from the folder");

        System.out.println(fails == 0 ? "PASS SceneDropCopy " + passes + "/" + (passes + fails) : "FAILED " + fails + " of " + (passes + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
