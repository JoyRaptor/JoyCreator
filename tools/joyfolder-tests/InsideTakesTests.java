import com.fadcam.joyfolder.InsideTakes;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/** Which files count as takes that an uninstall would delete (FR2-d). */
public final class InsideTakesTests {
    static int ok, bad;

    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAIL " + what + ": " + got + ", not " + want); }
    }

    static void put(File base, String rel, int size) throws Exception {
        File f = new File(base, rel);
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), new byte[size]);
    }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("inside").toFile(), now = new File(root, "Joy Creator"), old = new File(root, "FadCam");
        List<File> both = Arrays.asList(now, old);
        is("no folders", InsideTakes.list(both).size(), 0);
        put(now, "Camera/Back/a.mp4", 10);
        put(old, "Camera/Back/b.mp4", 20);
        put(old, "loose.mp4", 30);
        put(old, "FadShot/Selfie/c.jpg", 1);
        put(old, "Faditor/Converted/d.mp4", 2);
        is("films and photos in both folders", InsideTakes.list(both).size(), 5);
        is("their room", InsideTakes.bytes(InsideTakes.list(both)), 63L);
        put(old, "Camera/Back/temp_e.mp4", 5);
        put(old, "Camera/Back/empty.mp4", 0);
        put(old, "Camera/Back/.hidden.mp4", 5);
        put(old, "Camera/Back/notes.db", 5);
        put(old, "Forensics/Snapshots/f.jpg", 5);
        is("half made, empty, hidden, other files and Smart Detection's pictures are left out", InsideTakes.list(both).size(), 5);
        System.out.println("InsideTakes " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
