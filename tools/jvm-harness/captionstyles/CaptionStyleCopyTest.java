import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.studio.CaptionStyleFolderCopy;
import com.fadcam.joyfolder.studio.CaptionStyleFolderCopy.Style;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * FILE-b (2026-12-09): the caption styles the person saved get a readable copy in the Joy Creator folder, come back
 * after a reinstall, are not written over by a sync, and stay deleted once deleted.
 */
public class CaptionStyleCopyTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    static Style style(String id, String label, int base) {
        return new Style(id, label, "{\"v\":1,\"id\":\"" + id + "\",\"label\":\"" + label + "\",\"base\":" + base
                + ",\"anim\":\"POP\",\"bold\":true}");
    }

    static List<File> captionFiles(File root) {
        List<File> out = new ArrayList<>();
        walk(root, out);
        return out;
    }

    static void walk(File d, List<File> out) {
        File[] all = d.listFiles();
        if (all == null) return;
        Arrays.sort(all);
        for (File f : all) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".caption.json")) out.add(f);
        }
    }

    static String text(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        File folderDir = Files.createTempDirectory("cap-folder").toFile();
        JoyFolder jf = JoyFolder.open(new FileJoyFs(folderDir));

        Style neon = style("custom_aaaa-1", "Neon Pop", 11), calm = style("custom_bbbb-2", "Calm", 22);
        Style draft = style("customdraft_clip9", "draft", 33);

        // ---- a back-fill gives each saved style a readable file; a working draft is not the person's work
        List<Style> app = Arrays.asList(neon, calm, draft);
        check(CaptionStyleFolderCopy.copyMissing(jf, app) == 2, "two saved styles are copied, the draft is not");
        List<File> files = captionFiles(folderDir);
        check(files.size() == 2, "two files in the folder " + files);
        boolean named = false;
        for (File f : files) if (f.getName().equals("Neon Pop.caption.json")) named = true;
        check(named, "the file is named after the style, readable");
        check(files.size() == 2 && text(files.get(0)).contains("custom_") && text(files.get(0)).contains("\"base\""),
                "and it holds the style's own id and settings");
        check(files.get(0).getParentFile().getName().equals("Looks"), "under Supplies/Looks");

        // ---- a sync never writes over a file (a hand edit survives)
        File neonFile = new File(files.get(0).getParentFile(), "Neon Pop.caption.json");
        String edited = text(neonFile).replace("\"base\": 11", "\"base\": 999");
        Files.write(neonFile.toPath(), edited.getBytes(StandardCharsets.UTF_8));
        JoyFolder jf2 = JoyFolder.open(new FileJoyFs(folderDir));
        check(CaptionStyleFolderCopy.copyMissing(jf2, app) == 0, "a second sync copies nothing");
        check(text(neonFile).contains("999"), "and the hand edit is still there");

        // ---- a change the person makes writes through
        CaptionStyleFolderCopy.save(jf2, style("custom_aaaa-1", "Neon Pop", 5));
        check(captionFiles(folderDir).size() == 2, "saving a changed style does not make a second file");
        check(text(neonFile).contains("\"base\": 5"), "the file shows the change");
        CaptionStyleFolderCopy.save(jf2, style("custom_cccc-3", "Brand new", 7));
        check(captionFiles(folderDir).size() == 3, "a new style gets a new file");
        CaptionStyleFolderCopy.save(jf2, style("custom_dddd-4", "Brand new", 8));
        check(captionFiles(folderDir).size() == 4, "a second style with the same name gets a free name, nothing is written over");

        // ---- a reinstall: the app has none, the folder brings them all back
        JoyFolder fresh = JoyFolder.open(new FileJoyFs(folderDir));
        List<Style> back = CaptionStyleFolderCopy.restorable(fresh, new HashSet<String>());
        Set<String> ids = new HashSet<>();
        for (Style s : back) ids.add(s.id);
        check(ids.equals(new HashSet<>(Arrays.asList("custom_aaaa-1", "custom_bbbb-2", "custom_cccc-3", "custom_dddd-4"))),
                "all four come back with their ids " + ids);
        check(CaptionStyleFolderCopy.restorable(fresh, ids).isEmpty(), "what the app already has is not offered");
        Set<String> some = new HashSet<>(Arrays.asList("custom_aaaa-1"));
        check(CaptionStyleFolderCopy.restorable(fresh, some).size() == 3, "only the missing ones are offered");

        // ---- a deleted style goes to Trash and stays gone
        check(CaptionStyleFolderCopy.removed(fresh, "custom_bbbb-2", System.currentTimeMillis()), "delete finds the file");
        check(captionFiles(folderDir).size() == 3, "its file left the folder");
        boolean inTrash = false;
        for (File f : captionFiles(new File(folderDir, ".joycreator"))) inTrash = true;
        check(inTrash, "and is in the Trash, not gone for good");
        JoyFolder after = JoyFolder.open(new FileJoyFs(folderDir));
        Set<String> left = new HashSet<>();
        for (Style s : CaptionStyleFolderCopy.restorable(after, new HashSet<String>())) left.add(s.id);
        check(!left.contains("custom_bbbb-2") && left.size() == 3, "a restore does not bring the deleted style back");
        check(!CaptionStyleFolderCopy.removed(after, "custom_nope", 1L), "deleting an unknown style is nothing");

        // ---- a non-style file with the ending is left alone
        Files.write(new File(neonFile.getParentFile(), "notes.caption.json").toPath(), "[1,2]".getBytes(StandardCharsets.UTF_8));
        check(CaptionStyleFolderCopy.restorable(after, new HashSet<String>()).size() == 3, "other json is ignored");

        System.out.println(passes + " pass, " + fails + " fail");
        System.exit(fails == 0 ? 0 : 1);
    }
}
