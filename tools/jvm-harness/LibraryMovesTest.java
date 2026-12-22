import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;
import com.fadcam.ui.library.LibraryMoves;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * LIB-v5 (owner 12-17): recordings and exports renamed and moved in one or two taps, the folder's index following them.
 * Before 12-17 the Library renamed only projects, drawings and TextLab looks, and nothing could be moved.
 */
public final class LibraryMovesTest {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        whichCards();
        folderChoices();
        names();
        renameKeepsExtensionAndOrigin();
        moveFollowsIndex();
        writeAndAnnounceTells();
        System.out.println("LibraryMovesTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void whichCards() {
        check(LibraryMoves.isPlainFile(file("Recordings/a.wav", LibraryKind.RECORDINGS, FileKind.AUDIO)), "a recording in the folder");
        check(LibraryMoves.isPlainFile(file("Exports/b.mp4", LibraryKind.EXPORTS, FileKind.VIDEO)), "an export");
        check(LibraryMoves.isPlainFile(file("Pictures/c.png", LibraryKind.IMAGES, FileKind.IMAGE)), "a picture");
        LibraryItem app = file(null, LibraryKind.RECORDINGS, FileKind.VIDEO);
        check(!LibraryMoves.isPlainFile(app), "a recording only in the app's own storage is not a folder file");
        LibraryItem pack = file("Packs/x/y.png", LibraryKind.SUPPLIES, FileKind.IMAGE);
        pack.inPack = true;
        check(!LibraryMoves.isPlainFile(pack), "a pack's file moves only with its pack");
        check(!LibraryMoves.isPlainFile(file("Drawings/d.joybrush", LibraryKind.DRAWINGS, FileKind.DRAWING)), "a drawing has its own rename");
    }

    static void folderChoices() {
        List<String> paths = Arrays.asList(
                "Recordings/Voice recording 1/voice.json",
                "Recordings/Voice recording 1/Voice recording 1.wav",
                "Recordings/clip.mp4",
                "Exports/2026/out.mp4",
                ".joycreator/index.json",
                ".joycreator/Trash/old.mp4",
                "Packs/Film titles/manifest.json",
                "top.png");
        List<String> got = LibraryMoves.folderChoices(paths, Collections.singletonList("Packs/Film titles"));
        check(got.equals(Arrays.asList("", "Exports", "Exports/2026", "Packs", "Recordings")),
                "top, real folders and the folders above them; no bookkeeping, pack or recording folders: " + got);
        check(LibraryMoves.readable("Exports/2026", "Top").equals("Exports › 2026") && LibraryMoves.readable("", "Top").equals("Top"),
                "folder names read plainly");
    }

    static void names() {
        check("Kitchen idea".equals(LibraryMoves.cleanName("  Kitchen idea ")), "trimmed");
        check("a b".equals(LibraryMoves.cleanName("a/b")), "no folder signs");
        check(LibraryMoves.cleanName("  ") == null && LibraryMoves.cleanName("...") == null, "nothing left: no rename");
        check("hidden".equals(LibraryMoves.cleanName(".hidden")), "never a hidden name");
    }

    static void renameKeepsExtensionAndOrigin() throws Exception {
        JoyFolder jf = JoyFolder.open(new FileJoyFs(Files.createTempDirectory("moves").toFile()));
        jf.fs.mkdirs("Recordings");
        String rel = jf.addFile("Recordings", "Voice recording.wav", bytes("x"), "recording");
        String to = jf.renameFile(rel, "Kitchen idea");
        check("Recordings/Kitchen idea.wav".equals(to), "the extension stays: " + to);
        check(jf.fs.stat(rel) == null && jf.fs.stat(to) != null, "the file has its new name");
        check(jf.index.get(rel) == null && jf.index.get(to) != null && "recording".equals(jf.index.get(to).origin),
                "its index entry follows, still a recording");
        String rel2 = jf.addFile("Recordings", "Other.wav", bytes("y"), "recording");
        String clash = jf.renameFile(rel2, "Kitchen idea.wav");
        check("Recordings/Kitchen idea 2.wav".equals(clash), "a taken name gets a number, never overwrites: " + clash);
        check(jf.renameFile(to, "a/b") == null, "a name with a folder sign is refused");
        // Phone storage takes capitals for the same name, as this PC does: edge hunt 12-22
        String caps = jf.renameFile(to, "KITCHEN Idea");
        java.util.List<String> names = new java.util.ArrayList<>();
        for (com.fadcam.joyfolder.JoyFs.Entry e : jf.fs.list("Recordings")) names.add(e.name);
        check("Recordings/KITCHEN Idea.wav".equals(caps) && names.contains("KITCHEN Idea.wav") && names.size() == 2,
                "a change of capitals only is a plain rename: " + caps + " " + names);
        check(jf.index.get(caps) != null && "recording".equals(jf.index.get(caps).origin), "its index entry follows it too");
    }

    static void moveFollowsIndex() throws Exception {
        JoyFolder jf = JoyFolder.open(new FileJoyFs(Files.createTempDirectory("moves").toFile()));
        jf.fs.mkdirs("Exports");
        jf.fs.mkdirs("Keep");
        String rel = jf.addFile("Exports", "out.mp4", bytes("v"), "export");
        String to = jf.moveFile(rel, "Keep");
        check("Keep/out.mp4".equals(to), "moved into the folder: " + to);
        check(jf.fs.stat(rel) == null && jf.index.get(rel) == null, "gone from where it was");
        check(jf.index.get(to) != null && "export".equals(jf.index.get(to).origin), "still an export where it is now");
        String again = jf.addFile("Exports", "out.mp4", bytes("w"), "export");
        String second = jf.moveFile(again, "Keep");
        check("Keep/out 2.mp4".equals(second), "a taken name there gets a number: " + second);
        check(new String(jf.readAll(to), StandardCharsets.UTF_8).equals("v"), "the first one is untouched");
        String top = jf.moveFile(second, "");
        check("out 2.mp4".equals(top), "to the top of the folder: " + top);
    }

    static void writeAndAnnounceTells() throws Exception {
        JoyFolder jf = JoyFolder.open(new FileJoyFs(Files.createTempDirectory("moves").toFile()));
        final String[] told = {null};
        JoyFolder.setPlacedListener((f, rel, size, modified, origin) -> told[0] = rel + "|" + origin);
        jf.fs.mkdirs("Recordings/Voice 1");
        jf.writeAndAnnounce("Recordings/Voice 1/Voice 1.wav", bytes("abc"), "recording");
        check("Recordings/Voice 1/Voice 1.wav|recording".equals(told[0]), "the Library is told at once: " + told[0]);
        check(jf.index.get("Recordings/Voice 1/Voice 1.wav") != null, "and the index has it");
        told[0] = null;
        jf.writeAndAnnounce("Recordings/Voice 1/Voice 1.wav", bytes("abcd"), null);
        check("Recordings/Voice 1/Voice 1.wav|recording".equals(told[0]), "written again: same place, origin kept");
        JoyFolder.setPlacedListener(null);
    }

    private static LibraryItem file(String path, LibraryKind kind, FileKind fk) {
        LibraryItem it = new LibraryItem("folder:" + path, kind, "n", 0, 1, false);
        it.folderPath = path;
        it.fileKind = fk;
        return it;
    }

    private static ByteArrayInputStream bytes(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "  ok   " : "  FAIL ") + what);
    }
}
