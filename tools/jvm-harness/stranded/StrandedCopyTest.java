import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.studio.StrandedCopy;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * FILE-b (2026-12-09): a finished export kept in the app's own folder while the Joy Creator folder was out of
 * reach is copied into the folder once it can be reached, never twice, never deleting the app's copy.
 */
public class StrandedCopyTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    static void write(File f, byte[] data) throws Exception {
        f.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(data); }
    }

    static byte[] bytes(int seed, int n) {
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) (i * 31 + seed);
        return b;
    }

    static File temp(String p) throws Exception { return Files.createTempDirectory(p).toFile(); }

    /** Every non-hidden file under the folder, by relative path. */
    static java.util.List<String> filesIn(File root) {
        java.util.List<String> out = new java.util.ArrayList<>();
        walk(root, "", out);
        return out;
    }

    static void walk(File dir, String rel, java.util.List<String> out) {
        File[] all = dir.listFiles();
        if (all == null) return;
        Arrays.sort(all);
        for (File f : all) {
            if (f.getName().startsWith(".")) continue;
            String r = rel.isEmpty() ? f.getName() : rel + "/" + f.getName();
            if (f.isDirectory()) walk(f, r, out); else out.add(r);
        }
    }

    public static void main(String[] args) throws Exception {
        File stranded = temp("stranded-app");
        byte[] a = bytes(1, 300_000), b = bytes(2, 5000);
        write(new File(stranded, "Dust.mp4"), a);
        write(new File(stranded, "Dust 2.sprite.png"), b);
        write(new File(stranded, "half.mp4.part"), bytes(3, 100));    // not finished: left alone
        write(new File(stranded, "empty.mp4"), new byte[0]);          // nothing in it

        File folderDir = temp("stranded-folder");
        JoyFolder jf = JoyFolder.open(new FileJoyFs(folderDir));

        int n = StrandedCopy.copyForward(jf, stranded, Placement.What.EXPORT, "export");
        java.util.List<String> got = filesIn(folderDir);
        check(n == 2, "two finished exports are copied (got " + n + ")");
        check(got.size() == 2, "and nothing else lands in the folder " + got);
        String dust = null;
        for (String g : got) if (g.endsWith("Dust.mp4")) dust = g;
        check(dust != null && Arrays.equals(Files.readAllBytes(new File(folderDir, dust).toPath()), a),
                "the clip is in the folder byte for byte under its own name");
        check(new File(stranded, "Dust.mp4").isFile() && new File(stranded, "Dust 2.sprite.png").isFile(),
                "the app's own copies are never deleted");

        // run again, and again after a fresh open (the next app start): nothing is copied twice
        check(StrandedCopy.copyForward(jf, stranded, Placement.What.EXPORT, "export") == 0, "a second run copies nothing");
        JoyFolder again = JoyFolder.open(new FileJoyFs(folderDir));
        check(StrandedCopy.copyForward(again, stranded, Placement.What.EXPORT, "export") == 0,
                "nor after the folder is opened afresh");
        check(filesIn(folderDir).size() == 2, "still two files");

        // a file moved elsewhere in the folder by the person still counts as held
        String moved = "My shelf/Dust moved.mp4";
        new File(folderDir, "My shelf").mkdirs();
        check(new File(folderDir, dust).renameTo(new File(folderDir, moved)), "(test) move the copy");
        JoyFolder moved3 = JoyFolder.open(new FileJoyFs(folderDir));
        check(StrandedCopy.copyForward(moved3, stranded, Placement.What.EXPORT, "export") == 0,
                "a copy the person moved inside the folder is found by its contents");

        // a different file under a name that is taken gets a free name, nothing is written over
        File stranded2 = temp("stranded-app2");
        byte[] other = bytes(9, 4000);
        write(new File(stranded2, "Dust 2.sprite.png"), other);
        JoyFolder jf2 = JoyFolder.open(new FileJoyFs(folderDir));
        check(StrandedCopy.copyForward(jf2, stranded2, Placement.What.EXPORT, "export") == 1, "a different file with a taken name is copied");
        int same = 0;
        for (String g : filesIn(folderDir)) {
            if (g.contains("Dust 2.sprite")) {
                byte[] t = Files.readAllBytes(new File(folderDir, g).toPath());
                if (Arrays.equals(t, b) || Arrays.equals(t, other)) same++;
            }
        }
        check(same == 2, "both versions survive under different names");

        // nothing to do
        check(StrandedCopy.copyForward(jf, new File(stranded, "no-such"), Placement.What.EXPORT, "export") == 0, "a missing folder is nothing");
        check(StrandedCopy.copyForward(jf, null, Placement.What.EXPORT, "export") == 0, "null is nothing");

        System.out.println(passes + " pass, " + fails + " fail");
        System.exit(fails == 0 ? 0 : 1);
    }
}
