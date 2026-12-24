import android.net.Uri;

import com.fadcam.media.OldTakeTimes;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.oldfilm.FilmSwap;
import com.fadcam.ui.faditor.oldfilm.FixedCopy;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * AUD-old, the unlucky ways: a film cut into many pieces, with words and clean sound on it, as a picture in picture, in two
 * projects, stopped halfway, no room, cut short, killed, and files of all sorts. See run-oldfilm.sh; the film is the one the
 * phone test uses, written by the old writer.
 */
public final class OldFilmTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static byte[] old;
    static final Uri WAS = Uri.parse("file:///sdcard/Joy Creator/screen.mp4"), NOW = Uri.parse("file:///data/projects/1/assets/x.mp4"), OTHER = Uri.parse("file:///sdcard/other.mp4");

    static FixedCopy.Film film(byte[] b, long says, IOException breaks) {
        return new FixedCopy.Film() {
            @Override public long size() { return says; }
            @Override public InputStream open() {
                return new InputStream() {
                    final InputStream in = new ByteArrayInputStream(b);
                    int given;
                    @Override public int read() throws IOException { return in.read(); }
                    @Override public int read(byte[] x, int at, int n) throws IOException {
                        if (breaks != null && given > b.length / 2) throw breaks;
                        int got = in.read(x, at, Math.min(n, 4096));
                        given += got;
                        return got;
                    }
                };
            }
        };
    }

    static List<String> in(Path d) throws IOException { List<String> l = new ArrayList<>(); try (java.util.stream.Stream<Path> s = Files.list(d)) { s.forEach(p -> l.add(p.getFileName().toString())); } return l; }

    static void copies() throws Exception {
        Path d = Files.createTempDirectory("oldfilm");
        long room = 1L << 40;
        byte[] before = old.clone();
        List<Integer> said = new ArrayList<>();
        File a = d.resolve("p1/assets/a.mp4").toFile(), b = d.resolve("p2/assets/b.mp4").toFile();
        check(FixedCopy.make(film(old, old.length, null), a, room, () -> true, said::add) == FixedCopy.End.DONE && OldTakeTimes.look(a) == null, "a copy is made and is right");
        check(FixedCopy.make(film(old, old.length, null), b, room, () -> true, p -> { }) == FixedCopy.End.DONE && Arrays.equals(Files.readAllBytes(a.toPath()), Files.readAllBytes(b.toPath())), "in a second project too, the same");
        check(Arrays.equals(before, old) && Files.size(a.toPath()) == old.length, "the recording is only read");
        boolean rises = true;
        for (int i = 1; i < said.size(); i++) rises &= said.get(i) > said.get(i - 1);
        check(rises && said.get(said.size() - 1) == 100 && said.size() > 10, "it says how far it is (" + said.size() + " times)");
        check(in(a.getParentFile().toPath()).equals(Arrays.asList("a.mp4")), "nothing else is left");

        Path e = d.resolve("e");
        File to = e.resolve("x.mp4").toFile();
        int[] asked = {0};
        check(FixedCopy.make(film(old, old.length, null), to, room, () -> ++asked[0] < 12, p -> { }) == FixedCopy.End.STOPPED && in(e).isEmpty(), "stopped halfway, nothing is left");
        check(FixedCopy.make(film(old, old.length, null), to, old.length + (70L << 20), () -> true, p -> { }) == FixedCopy.End.DONE, "room for the copy and the version the preview plays is enough");
        to.delete();
        check(FixedCopy.make(film(old, 2_000_000_000L, null), to, 3_000_000_000L, () -> true, p -> { }) == FixedCopy.End.NO_ROOM && in(e).isEmpty(), "room for one of the two is not, and it is said before anything is written");
        check(FixedCopy.make(film(old, old.length, new IOException("the card is gone")), to, room, () -> true, p -> { }) == FixedCopy.End.FAILED && in(e).isEmpty(), "a film that stops being readable leaves nothing");
        check(FixedCopy.make(film(Arrays.copyOf(old, old.length - 5000), old.length, null), to, room, () -> true, p -> { }) == FixedCopy.End.FAILED && in(e).isEmpty(), "one that arrives short does not count");
        check(FixedCopy.make(film(new byte[9000], 9000, null), to, room, () -> true, p -> { }) == FixedCopy.End.FAILED && in(e).isEmpty(), "nor one that is no such film");
        File dead = e.resolve("dead.mp4.half").toFile(), busy = e.resolve("busy.mp4.half").toFile();
        Files.write(dead.toPath(), new byte[100]);
        Files.write(busy.toPath(), new byte[100]);
        dead.setLastModified(System.currentTimeMillis() - 3_600_000);
        FixedCopy.make(film(old, old.length, null), to, room, () -> true, p -> { });
        check(!dead.exists() && busy.exists() && to.exists(), "what a killed app left is swept away; one being made is not");
    }

    static Clip piece(Uri u, long in, long out, String id) {
        Clip c = new Clip(id, u, in, out, 30_000, 1f, false, 1f, 0, false, false, "none", 0f, 0f, 1f, 1f);
        c.setDisplayName("Screen " + id);
        return c;
    }

    static void swaps() {
        Timeline t = new Timeline();
        List<Clip> were = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Clip c = i % 7 == 3 ? piece(OTHER, 0, 5_000, "o" + i) : piece(WAS, i * 700L, i * 700L + 700, "p" + i);
            if (i == 5) {
                Transcript words = new Transcript();
                words.words.add(new TranscriptWord("hello", 3_600, 3_900));
                c.addTranscript(new com.fadcam.ui.faditor.transcript.NamedTranscript("Mine", "vosk", words));
                c.setCleanSoundFile("/data/clean/x.wav");
                c.setCleanSoundKind("noise");
                c.getRemovedSpans();
            }
            t.addClip(c);
            were.add(c);
        }
        Clip pip = piece(WAS, 0, 4_000, "pip"), over = piece(OTHER, 0, 4_000, "over");
        t.addOverlayClip(pip);
        t.addOverlayClip(over);
        FilmSwap s = FilmSwap.of(t, WAS, NOW);
        s.apply();
        boolean all = true, places = true;
        for (int i = 0; i < 40; i++) {
            Clip now = t.getClip(i), was = were.get(i);
            all &= now.getSourceUri().equals(i % 7 == 3 ? OTHER : NOW);
            places &= now.getId().equals(was.getId()) && now.getInPointMs() == was.getInPointMs() && now.getOutPointMs() == was.getOutPointMs() && was.getDisplayName().equals(now.getDisplayName());
        }
        check(t.getClipCount() == 40 && all, "a film cut into 34 pieces: every one plays the fixed copy, and no other");
        check(places, "each in its place, with its cut and its name");
        Clip five = t.getClip(5);
        check(five.getActiveNamedTranscript() != null && five.getActiveNamedTranscript().transcript.words.size() == 1 && "/data/clean/x.wav".equals(five.getCleanSoundFile()) && "noise".equals(five.getCleanSoundKind()), "its words and its clean sound stay");
        check(t.getOverlayClips().size() == 2 && t.getOverlayClips().get(0).getSourceUri().equals(NOW) && t.getOverlayClips().get(1) == over, "as a picture in picture too, and what lies over what stays");
        s.back();
        boolean back = t.getOverlayClips().get(0) == pip && t.getClipCount() == 40;
        for (int i = 0; i < 40; i++) back &= t.getClip(i) == were.get(i);
        check(back, "one Undo gives back the very pieces that were there");
        s.apply();
        check(t.getClip(0).getSourceUri().equals(NOW) && t.getOverlayClips().get(0).getSourceUri().equals(NOW), "and Redo");
        check(FilmSwap.of(t, WAS, NOW) == null, "nothing to do when the film is not there any more");
    }

    static void files() throws Exception {
        Path p = Files.createTempFile("f", ".mp4");
        Random r = new Random(1);
        int threw = 0, taken = 0;
        for (int k = 0; k < 3000; k++) {        // a file gone bad in one to twenty places
            byte[] b = old.clone();
            for (int i = 0, n = 1 + r.nextInt(20); i < n; i++) b[k % 3 == 0 ? r.nextInt(900) : r.nextInt(b.length)] = (byte) r.nextInt(256);
            Files.write(p, b);
            try { if (OldTakeTimes.look(p.toFile()) != null) taken++; } catch (RuntimeException | OutOfMemoryError e) { threw++; }
        }
        check(threw == 0, "three thousand spoilt files are looked at without a fault (" + threw + " threw, " + taken + " still whole enough)");
        ByteBuffer big = ByteBuffer.allocate(64);
        big.putInt(16).putInt(0x66747970).putLong(0).putInt(1).putInt(0x6d6f6f76).putLong(900L << 20);
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(p.toFile(), "rw")) { f.setLength(0); f.write(big.array()); f.setLength(1L << 30); }
        long before = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        check(OldTakeTimes.look(p.toFile()) == null && Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() - before < 40L << 20, "somebody else's film with a table of 900 MB is not read into memory");
        Files.delete(p);
    }

    public static void main(String[] args) throws Exception {
        old = Files.readAllBytes(new File("app/src/androidTest/assets/oldfilm/still_screen_before_1224.mp4").toPath());
        copies();
        swaps();
        files();
        System.out.println("OldFilmTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
