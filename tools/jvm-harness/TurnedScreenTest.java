import com.fadcam.fadrec.Mp4Rotation;
import com.fadcam.fadrec.TurnedScreen;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.Arrays;

/** A screen turning while it is recorded: captured at full size, laid sideways, the file tagged to play upright. */
public class TurnedScreenTest {
    static int fails = 0;
    static float[] use(float[] m, float u, float v) { return new float[] {m[0] * u + m[4] * v + m[12], m[1] * u + m[5] * v + m[13]}; }
    static void check(String n, boolean ok) { System.out.println((ok ? "ok   " : "FAIL ") + n); if (!ok) fails++; }

    public static void main(String[] a) throws Exception {
        // Shape.
        check("upright file, wide screen: sideways", TurnedScreen.sideways(1088, 1920, 2400, 1080));
        check("upright file, tall screen: not sideways", !TurnedScreen.sideways(1088, 1920, 1080, 2400));
        check("wide file, tall screen: sideways", TurnedScreen.sideways(1920, 1088, 1080, 2400));
        check("square screen: never sideways", !TurnedScreen.sideways(1088, 1920, 1000, 1000));

        // Captured at the file's own pixels in the screen's shape: nothing lost.
        int[] c = TurnedScreen.captureSize(1088, 1920, 2400, 1080);
        check("wide screen into an upright file is captured at 1920x1088", c[0] == 1920 && c[1] == 1088);
        check("same pixel count as the file (the old way kept 1088x612: a third)", c[0] * c[1] == 1088 * 1920);
        int[] u = TurnedScreen.captureSize(1088, 1920, 1080, 2400);
        check("upright screen keeps the file size", u[0] == 1088 && u[1] == 1920);

        // Filled: captured in the screen's own shape, just big enough to cover the film, and the middle of it is filmed.
        int[] fill = TurnedScreen.captureSize(1088, 1920, 1080, 2400, true);
        check("filled: as wide as the film, taller than it: " + Arrays.toString(fill), fill[0] == 1088 && fill[1] == 2418);
        float[] m = TurnedScreen.filmTurn(1088, 1920, fill, false);
        float cut = (1f - 1920f / 2418f) / 2f;
        check("filled: the film begins where the cut ends", near(use(m, 0f, 0f), 0f, cut) && near(use(m, 1f, 1f), 1f, 1f - cut));
        check("filled: the middle stays the middle", near(use(m, 0.5f, 0.5f), 0.5f, 0.5f));
        int[] turned = TurnedScreen.captureSize(1088, 1920, 2400, 1080, true);
        check("filled and turned: " + Arrays.toString(turned), turned[0] == 2418 && turned[1] == 1088);
        float[] tm = TurnedScreen.filmTurn(1088, 1920, turned, true);
        // The file's left edge is the screen's top; along it the screen runs from cut to cut.
        check("filled and turned: laid sideways, cut at the screen's sides", near(use(tm, 0f, 0f), cut, 1f) && near(use(tm, 1f, 1f), 1f - cut, 0f));
        int[] wide = TurnedScreen.captureSize(1088, 1920, 1600, 2560, true);
        check("a wider screen is cut at its sides: " + Arrays.toString(wide), wide[0] == 1200 && wide[1] == 1920);
        check("not filled: the film's own size, as ever", Arrays.equals(TurnedScreen.captureSize(1088, 1920, 1080, 2400, false), new int[]{1088, 1920}));
        int[] own = TurnedScreen.captureSize(1088, 2400, 1080, 2400, true);
        check("the screen's own shape: nothing is cut", own[0] == 1088 && own[1] == 2400 && TurnedScreen.filmTurn(1088, 2400, own, false) == null);

        // The turn: a quarter anticlockwise in the file, so a 90 tag shows it upright.
        float[] tl = TurnedScreen.turn(0f, 1f), tr = TurnedScreen.turn(1f, 1f), bl = TurnedScreen.turn(0f, 0f), br = TurnedScreen.turn(1f, 0f);
        check("file top-left shows the screen's top-right", near(tl, 1f, 1f));
        check("file top-right shows the screen's bottom-right", near(tr, 1f, 0f));
        check("file bottom-left shows the screen's top-left", near(bl, 0f, 1f));
        check("file bottom-right shows the screen's bottom-left", near(br, 0f, 0f));
        // Played with the 90 tag (turned a quarter clockwise), the file's left edge becomes the top: the screen's top.
        // File left edge (u = 0) samples screen v = 1 (its top) along its whole length.
        check("the file's left edge is the screen's top edge", near(TurnedScreen.turn(0f, 0.3f), 0.3f, 1f));

        // The stamp is laid down with it: the corner that is top-left as watched lies bottom-left in the file.
        float[] corners = {-1f, 1f, 1f, 1f, -1f, -1f, 1f, -1f};
        TurnedScreen.layDown(corners);
        check("the stamp's corners lie where the screen's do", java.util.Arrays.equals(corners, new float[] {-1f, -1f, -1f, 1f, 1f, -1f, 1f, 1f}));

        // Tally: the tag follows where most of the time went.
        TurnedScreen.Tally t = new TurnedScreen.Tally();
        t.at(0, false);
        t.at(10_000, true);
        check("10 s upright then 30 s sideways: tagged 90", t.savedTurn(40_000) == 90);
        TurnedScreen.Tally t2 = new TurnedScreen.Tally();
        t2.at(0, true);
        t2.at(5_000, false);
        check("5 s sideways then 20 s upright: no tag", t2.savedTurn(25_000) == 0);
        TurnedScreen.Tally t3 = new TurnedScreen.Tally();
        t3.at(0, false);
        check("never turned: no tag", t3.savedTurn(60_000) == 0);
        TurnedScreen.Tally t4 = new TurnedScreen.Tally();
        t4.at(0, true);
        t4.savedTurn(10_000);
        t4.restart(10_000);
        t4.at(12_000, false);
        check("a new segment counts only its own time (2 s sideways, 8 s upright)", t4.savedTurn(20_000) == 0
                && t4.sidewaysMs() == 2_000 && t4.uprightMs() == 8_000);

        // The rotation tag written into a real file layout.
        for (int version = 0; version <= 1; version++) {
            File f = File.createTempFile("turned", ".mp4");
            Files.write(f.toPath(), mp4(version, false));
            try (RandomAccessFile r = new RandomAccessFile(f, "rw"); FileChannel ch = r.getChannel()) {
                check("v" + version + ": reads untagged as 0", Mp4Rotation.rotation(ch) == 0);
                long before = ch.size();
                check("v" + version + ": one picture track written (the sound track left alone)", Mp4Rotation.setRotation(ch, 90) == 1);
                check("v" + version + ": reads back 90", Mp4Rotation.rotation(ch) == 90);
                check("v" + version + ": the file size is unchanged", ch.size() == before);
            }
            byte[] after = Files.readAllBytes(f.toPath());
            byte[] expect = mp4(version, false);
            int diff = 0;
            for (int i = 0; i < after.length; i++) if (after[i] != expect[i]) diff++;
            check("v" + version + ": only matrix bytes changed (" + diff + " bytes)", diff > 0 && diff <= 36);
            f.delete();
        }
        File big = File.createTempFile("turned64", ".mp4");
        Files.write(big.toPath(), mp4(0, true));
        try (RandomAccessFile r = new RandomAccessFile(big, "rw"); FileChannel ch = r.getChannel()) {
            check("a 64-bit sized media box before the index is walked past", Mp4Rotation.setRotation(ch, 90) == 1
                    && Mp4Rotation.rotation(ch) == 90);
        }
        big.delete();
        File two = File.createTempFile("turned2", ".mp4");
        Files.write(two.toPath(), mp4(0, false));
        try (java.io.FileInputStream in = new java.io.FileInputStream(two);
             RandomAccessFile w = new RandomAccessFile(two, "rw")) {   // not an appending stream: it would write at the end
            check("read through one channel, written through another (a file descriptor's way)",
                    Mp4Rotation.setRotation(in.getChannel(), w.getChannel(), 90) == 1);
        }
        try (RandomAccessFile r = new RandomAccessFile(two, "r"); FileChannel ch = r.getChannel()) {
            check("... and it reads back 90 with the size kept", Mp4Rotation.rotation(ch) == 90 && ch.size() == mp4(0, false).length);
        }
        two.delete();
        File junk = File.createTempFile("junk", ".mp4");
        Files.write(junk.toPath(), "not a video at all, just words".getBytes("UTF-8"));
        try (RandomAccessFile r = new RandomAccessFile(junk, "rw"); FileChannel ch = r.getChannel()) {
            check("not an MP4: nothing written", Mp4Rotation.setRotation(ch, 90) == 0);
        }
        junk.delete();
        check("the 90 matrix is Android's own (0,1,-1,0)", Arrays.equals(Mp4Rotation.matrix(90),
                new int[] {0, 0x10000, 0, -0x10000, 0, 0, 0, 0, 0x40000000}));

        System.out.println(fails == 0 ? "PASS" : "FAILED " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }

    static boolean near(float[] p, float x, float y) { return Math.abs(p[0] - x) < 1e-6 && Math.abs(p[1] - y) < 1e-6; }

    /** A minimal MP4: ftyp, mdat, moov { mvhd, trak(sound), trak(picture) } with an identity matrix. */
    static byte[] mp4(int tkhdVersion, boolean bigMdat) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(box("ftyp", "isom\0\0\0\0isom".getBytes("ISO-8859-1")));
        byte[] media = new byte[300];
        Arrays.fill(media, (byte) 7);
        if (bigMdat) {
            ByteBuffer b = ByteBuffer.allocate(16 + media.length);
            b.putInt(1).put("mdat".getBytes("ISO-8859-1")).putLong(16 + media.length).put(media);
            o.write(b.array());
        } else {
            o.write(box("mdat", media));
        }
        byte[] mvhd = box("mvhd", new byte[100]);
        byte[] sound = box("trak", cat(tkhd(tkhdVersion), box("mdia", cat(box("mdhd", new byte[24]), hdlr("soun")))));
        byte[] picture = box("trak", cat(tkhd(tkhdVersion), box("mdia", cat(box("mdhd", new byte[24]), hdlr("vide")))));
        o.write(box("moov", cat(mvhd, sound, picture)));
        return o.toByteArray();
    }

    static byte[] tkhd(int version) {
        int pre = version == 1 ? 36 : 24;   // version/flags .. duration
        ByteBuffer b = ByteBuffer.allocate(pre + 16 + 36 + 8);
        b.put((byte) version).put(new byte[3]);
        b.position(pre + 16);
        for (int v : Mp4Rotation.matrix(0)) b.putInt(v);
        b.putInt(1088 << 16).putInt(1920 << 16);
        return box("tkhd", b.array());
    }

    static byte[] hdlr(String type) throws Exception {
        ByteBuffer b = ByteBuffer.allocate(24);
        b.putInt(0).putInt(0).put(type.getBytes("ISO-8859-1"));
        return box("hdlr", b.array());
    }

    static byte[] box(String type, byte[] body) {
        ByteBuffer b = ByteBuffer.allocate(8 + body.length);
        b.putInt(8 + body.length);
        for (char ch : type.toCharArray()) b.put((byte) ch);
        b.put(body);
        return b.array();
    }

    static byte[] cat(byte[]... parts) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) o.write(p);
        return o.toByteArray();
    }
}
