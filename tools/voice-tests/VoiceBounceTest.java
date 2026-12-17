import com.fadcam.ui.capture.voice.VoiceBounce;
import com.fadcam.ui.capture.voice.VoiceParts;
import com.fadcam.ui.capture.voice.VoiceSegment;
import com.fadcam.ui.capture.voice.VoiceStore;
import com.fadcam.ui.capture.voice.VoiceTake;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * LIB-v1/v2: a voice recording becomes ONE sound file (share, our player, Studio, the Library), and the Library leaves
 * its pieces out. Before 12-17 neither existed: a recording was only part-001.wav, part-002.wav... and voice.json, and
 * the Library listed every one of them.
 */
public final class VoiceBounceTest {
    private static int passed, failed;
    private static final int RATE = 8000;   // 8 samples a ms

    public static void main(String[] args) throws Exception {
        bouncesThePlanInOrder();
        punchInPlaysTheNewPiece();
        renamedSoundFileKeepsItsName();
        libraryHidesPieces();
        System.out.println("VoiceBounceTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void bouncesThePlanInOrder() throws Exception {
        File dir = Files.createTempDirectory("bounce").toFile();
        VoiceStore store = new VoiceStore(dir);
        wav(new File(dir, "part-001.wav"), 1000, 100);    // 100 ms of value 1000
        wav(new File(dir, "part-002.wav"), 2000, 100);
        VoiceTake take = new VoiceTake(Arrays.asList(
                new VoiceSegment("part-001.wav", 0, 100), new VoiceSegment("part-002.wav", 0, 100)));
        File out = VoiceBounce.fileIn(dir);
        check(out.getName().equals(dir.getName() + ".wav"), "the sound file is named after the recording: " + out.getName());
        check(VoiceBounce.write(store, take, out), "a take with sound writes a file");
        short[] s = samples(out);
        check(s.length == 2 * 100 * RATE / 1000, "200 ms of samples: " + s.length);
        check(s[0] == 1000 && s[799] == 1000 && s[800] == 2000 && s[s.length - 1] == 2000, "part 1 then part 2");
        check(rate(out) == RATE, "the parts' rate: " + rate(out));
        check(!new File(dir, out.getName() + ".tmp").exists(), "no temp left behind");
        check(!VoiceBounce.write(store, VoiceTake.EMPTY, out), "an empty take writes nothing");
    }

    static void punchInPlaysTheNewPiece() throws Exception {
        File dir = Files.createTempDirectory("bounce").toFile();
        VoiceStore store = new VoiceStore(dir);
        wav(new File(dir, "part-001.wav"), 1000, 300);
        wav(new File(dir, "part-002.wav"), 3000, 100);
        VoiceTake take = new VoiceTake(Arrays.asList(new VoiceSegment("part-001.wav", 0, 300)))
                .overwriteFrom(100, "part-002.wav", 100);
        File out = VoiceBounce.fileIn(dir);
        VoiceBounce.write(store, take, out);
        short[] s = samples(out);
        check(s.length == 300 * RATE / 1000, "300 ms, the length the take plays: " + s.length);
        check(s[799] == 1000 && s[800] == 3000 && s[1599] == 3000 && s[1600] == 1000,
                "old sound, the punch-in, then the old sound after it");
    }

    static void renamedSoundFileKeepsItsName() throws Exception {
        File dir = Files.createTempDirectory("bounce").toFile();
        wav(new File(dir, "part-001.wav"), 1, 10);
        new File(dir, VoiceParts.JSON).createNewFile();
        new FileOutputStream(new File(dir, "Kitchen idea.wav")).close();
        check(VoiceBounce.fileIn(dir).getName().equals("Kitchen idea.wav"),
                "renamed in the Library: written again under that name, never a second copy");
        check(!VoiceBounce.isBounceName("part-001.wav") && VoiceBounce.isBounceName("Voice recording 2026.wav"),
                "a part is never the sound file");
    }

    static void libraryHidesPieces() {
        List<String> paths = Arrays.asList(
                "Recordings/Voice recording 1/part-001.wav",
                "Recordings/Voice recording 1/part-002.wav",
                "Recordings/Voice recording 1/voice.json",
                "Recordings/Voice recording 1/Voice recording 1.wav",
                "Music/part-001.wav",
                "Recordings/clip.mp4");
        Set<String> hide = VoiceParts.hiddenInLibrary(paths);
        check(hide.size() == 3, "the two parts and voice.json are left out: " + hide);
        check(!hide.contains("Recordings/Voice recording 1/Voice recording 1.wav"), "the one sound file shows");
        check(!hide.contains("Music/part-001.wav"), "a part-001.wav with no voice.json beside it is a file like any other");
        check(VoiceParts.isPart("part-012.wav") && !VoiceParts.isPart("part-ab.wav") && !VoiceParts.isPart("part-.wav"),
                "part names");
    }

    // ---------------------------------------------------------------- helpers

    private static void wav(File f, int value, int ms) throws IOException {
        int n = ms * RATE / 1000;
        byte[] b = new byte[44 + 2 * n];
        System.arraycopy(header(RATE, 2L * n), 0, b, 0, 44);
        for (int i = 0; i < n; i++) {
            b[44 + 2 * i] = (byte) value;
            b[45 + 2 * i] = (byte) (value >> 8);
        }
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
    }

    private static byte[] header(int rate, long data) {
        byte[] h = new byte[44];
        h[24] = (byte) rate; h[25] = (byte) (rate >> 8); h[26] = (byte) (rate >> 16);
        h[40] = (byte) data; h[41] = (byte) (data >> 8); h[42] = (byte) (data >> 16);
        return h;
    }

    private static short[] samples(File f) throws IOException {
        byte[] b = Files.readAllBytes(f.toPath());
        int data = (b[40] & 0xff) | (b[41] & 0xff) << 8 | (b[42] & 0xff) << 16 | (b[43] & 0xff) << 24;
        check(data == b.length - 44, "the header's length matches the file: " + data + " vs " + (b.length - 44));
        short[] s = new short[(b.length - 44) / 2];
        for (int i = 0; i < s.length; i++) s[i] = (short) ((b[44 + 2 * i] & 0xff) | (b[45 + 2 * i] << 8));
        return s;
    }

    private static int rate(File f) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            r.seek(24);
            return r.read() | r.read() << 8 | r.read() << 16 | r.read() << 24;
        }
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "  ok   " : "  FAIL ") + what);
    }
}
