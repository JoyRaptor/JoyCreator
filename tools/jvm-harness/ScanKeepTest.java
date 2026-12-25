import cc.joycreator.scan.ScanFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/** No scan is lost without a word: two in one second, no folder, a full phone. */
public final class ScanKeepTest {
    private static final String WHEN = "20261225_101112";
    private static int pass, fail;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    private static boolean picture(OutputStream o) throws IOException {
        o.write(new byte[]{1, 2, 3});
        return true;
    }

    /** A phone that has no room for the file whose name ends so. */
    private static ScanFolder full(String end) {
        return new ScanFolder() {
            @Override protected OutputStream open(File f) throws IOException {
                if (!f.getName().endsWith(end)) return super.open(f);
                return new FileOutputStream(f) {
                    @Override public void write(byte[] b) throws IOException {
                        super.write(b, 0, 1);
                        throw new IOException("No space left on device");
                    }
                };
            }
        };
    }

    private static boolean refuses(ScanFolder f, File home, ScanFolder.Picture p) {
        try {
            return f.keep(home, WHEN, "words", "QR_CODE", p) == null;
        } catch (IOException e) {
            return true;
        }
    }

    private static boolean empty(File home) {
        String[] in = home.list();
        return in == null || in.length == 0;
    }

    public static void main(String[] a) throws Exception {
        File top = Files.createTempDirectory("scans").toFile(), home = new File(top, "MiniApps/QRScanner");
        ScanFolder f = new ScanFolder();
        File[] all = new File[3];
        for (int i = 0; i < 3; i++) {
            try {
                all[i] = f.keep(home, WHEN, "words " + i, "QR_CODE", ScanKeepTest::picture);
            } catch (IOException lost) { }
        }
        check("the first is named by its time", all[0] != null && all[0].getName().equals(WHEN));
        check("a second and a third of the same second have a name of their own",
                all[1] != null && all[1].getName().equals(WHEN + "_2") && all[2] != null && all[2].getName().equals(WHEN + "_3"));
        boolean own = true, plain = true, seen = true;
        for (int i = 0; i < 3; i++) {
            File j = new File(all[i] == null ? home : all[i], "metadata.json");
            String s = j.exists() ? new String(Files.readAllBytes(j.toPath()), StandardCharsets.UTF_8) : "";
            own &= s.contains("\"words " + i + "\"");
            plain &= s.contains("\"timestamp\":\"" + WHEN + "\"");
            seen &= new File(j.getParentFile(), "FadCam_MiniApps_QRScanner_" + WHEN + ".jpg").length() == 3;
        }
        check("each has its own words", own);
        check("their time is read as before", plain);
        check("and the picture is named as before", seen);

        File none = new File(top, "none");
        check("no room for the words: it is said", refuses(full(".json"), none, ScanKeepTest::picture));
        check("and nothing half is left", empty(none));
        none = new File(top, "none2");
        check("no room for the picture: it is said", refuses(full(".jpg"), none, ScanKeepTest::picture));
        check("and nothing half is left of that", empty(none));
        none = new File(top, "none3");
        check("a picture that will not be written: it is said", refuses(f, none, o -> false) && empty(none));

        File file = new File(top, "file");
        Files.write(file.toPath(), new byte[]{1});
        check("a file where the folder should be: it is said", refuses(f, new File(file, "QRScanner"), ScanKeepTest::picture));

        delete(top);
        System.out.println("ScanKeepTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static void delete(File f) {
        File[] in = f.listFiles();
        if (in != null) Arrays.stream(in).forEach(ScanKeepTest::delete);
        f.delete();
    }
}
