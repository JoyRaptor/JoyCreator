import com.fadcam.ui.faditor.project.SiblingRelink;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;

/**
 * HYG5-b, STATE row "Relink by content hash and filename": after one relink, the other missing clips are found by name
 * in the picked file's folder, and a clip cut from the same file takes the pick. A clip whose file is NOT in the folder
 * stays missing (until 12-11 a "hash" step matched the pick against itself and pointed every such clip at the pick).
 */
public class SiblingRelinkTest {
    static int fails, passes;
    static void check(boolean ok, String what) {
        if (ok) { passes++; System.out.println("ok   " + what); } else { fails++; System.out.println("FAIL " + what); }
    }
    static File write(File f, String t) throws Exception {
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(t.getBytes("UTF-8")); }
        return f;
    }

    static void trim(long in, long out, long now, long wantIn, long wantOut, String what) {
        long[] t = SiblingRelink.trim(in, out, now);
        check(t[0] == wantIn && t[1] == wantOut, what + " (" + t[0] + " to " + t[1] + ")");
    }

    public static void main(String[] a) throws Exception {
        File dir = Files.createTempDirectory("sibling-relink").toFile();
        File picked = write(new File(dir, "garden.mp4"), "GARDEN");
        File beach = write(new File(dir, "beach.mp4"), "BEACH");

        SiblingRelink.Match m = SiblingRelink.find(dir, "beach.mp4", "garden.mp4");
        check(m != null && !m.samePick && beach.equals(m.file), "a missing clip whose file sits beside the pick finds it");
        m = SiblingRelink.find(dir, "remuxed_beach.mp4", "garden.mp4");
        check(m != null && !m.samePick && beach.equals(m.file), "a remuxed_ copy's clip finds the original by its clean name");
        m = SiblingRelink.find(dir, "remuxed_garden.mp4", "garden.mp4");
        check(m != null && m.samePick, "a clip cut from the same file takes the pick");
        m = SiblingRelink.find(dir, "Remuxed_garden.mp4", "garden.mp4");
        check(m != null && m.samePick, "the remuxed_ prefix in any case");
        m = SiblingRelink.find(dir, "garden.mp4", "garden.mp4");
        check(m != null && picked.equals(m.file), "the same name resolves to the picked file");
        check(SiblingRelink.find(dir, "mountain.mp4", "garden.mp4") == null,
                "a clip whose file is not in the folder stays missing, NOT pointed at the pick");
        check(SiblingRelink.find(null, "remuxed_garden.mp4", "garden.mp4") != null
                && SiblingRelink.find(null, "remuxed_garden.mp4", "garden.mp4").samePick, "no folder: the same file's clip takes the pick");
        check(SiblingRelink.find(null, "beach.mp4", "garden.mp4") == null, "no folder: another clip stays missing");
        File sub = new File(dir, "beach2.mp4"); sub.mkdirs();
        check(SiblingRelink.find(dir, "beach2.mp4", "garden.mp4") == null, "a folder with the clip's name is not a file");

        trim(2000, 5000, 8000, 2000, 5000, "a file long enough: the same part plays");
        trim(2000, 5000, 4000, 2000, 4000, "a shorter file: the piece ends where the file ends");
        trim(50000, 53000, 10000, 7000, 10000, "a piece past the new end keeps its length (it was one millisecond)");
        trim(50000, 53000, 2000, 0, 2000, "a file shorter than the piece: all of it");
        trim(2000, 5000, 0, 2000, 5000, "a file of unknown length changes nothing");

        System.out.println("SiblingRelinkTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
