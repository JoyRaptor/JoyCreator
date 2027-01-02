package cc.joycreator.film;

import com.fadcam.FLog;

import java.io.File;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The kept index: a second open never reads the fragments, a changed file is never answered from an old index. */
public class PieceShelfTest {
    static int failed = 0;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    static int scans() {
        int n = 0;
        synchronized (FLog.lines) { for (String s : FLog.lines) if (s.startsWith("Index scanned")) n++; }
        return n;
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 0) { real(new File(a[0])); return; }
        File root = Files.createTempDirectory("fmp4index").toFile();
        File kept = new File(root, "kept");
        File rec = new File(root, "rec.mp4");
        java.lang.reflect.Method make = Class.forName("RawFilmTest").getDeclaredMethod("recording", int.class, int.class);
        make.setAccessible(true);
        byte[] bytes = (byte[]) make.invoke(null, 1574, 4);
        Files.write(rec.toPath(), bytes);

        PieceShelf first = new PieceShelf(kept);
        List<FilmPieces> got = new ArrayList<>();
        List<Thread> players = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Thread t = new Thread(() -> {
                try {
                    FilmPieces x = first.of(rec);
                    synchronized (got) { got.add(x); }
                } catch (InterruptedIOException e) { throw new RuntimeException(e); }
            });
            players.add(t);
            t.start();
        }
        for (Thread t : players) t.join();
        check("three players at once share one scan, got " + scans(),
                scans() == 1 && got.size() == 3 && got.get(0) == got.get(1) && got.get(1) == got.get(2));
        FilmPieces index = got.get(0);
        check("Joy Creator's own recordings were always measured right", OldFilmLength.from(index) == null);
        check("1,574 fragments, 3148 s", index.count == 1574 && index.durationUs == 3_148_000_000L);

        // The app was closed and the fragments are unreadable now: only the kept index can answer
        long modified = rec.lastModified();
        Files.write(rec.toPath(), new byte[bytes.length]);
        rec.setLastModified(modified);
        FilmPieces again = new PieceShelf(kept).of(rec);
        boolean same = again != null && again.durationUs == index.durationUs && again.ticks == index.ticks
                && Arrays.equals(again.at, index.at) && Arrays.equals(again.bytes, index.bytes)
                && Arrays.equals(again.startUs, index.startUs) && Arrays.equals(again.lengthUs, index.lengthUs);
        check("the next run opens from the kept index, every entry the same", same && scans() == 1);

        Files.write(rec.toPath(), bytes);
        rec.setLastModified(modified + 60_000);
        check("a file with another time is scanned again", new PieceShelf(kept).of(rec).count == 1574
                && scans() == 2);

        for (File f : kept.listFiles()) {
            byte[] b = Files.readAllBytes(f.toPath());
            Files.write(f.toPath(), java.util.Arrays.copyOf(b, b.length / 2));
        }
        check("a damaged kept index is scanned again", new PieceShelf(kept).of(rec).count == 1574
                && scans() == 3);
        check("no half-written index left", kept.listFiles((d, n) -> n.endsWith(".tmp")).length == 0);

        Boolean[] stopped = new Boolean[1];
        Thread gone = new Thread(() -> {
            Thread.currentThread().interrupt();
            try { new PieceShelf(new File(root, "other")).of(rec); stopped[0] = false; }
            catch (InterruptedIOException e) { stopped[0] = true; }
        });
        gone.start();
        gone.join();
        check("a player that is closed stops waiting", Boolean.TRUE.equals(stopped[0]));
        check("a missing file has no index", first.of(new File(root, "nope.mp4")) == null);

        // Files from ffmpeg, OBS: the frames' length is named once, 1.9 s a fragment (Note 9, 12-23: 34 s were cut off)
        Files.write(rec.toPath(), named(100, 8, 0, false));
        check("a length named by the fragment", length(rec) == 190_000_000L);
        Files.write(rec.toPath(), named(100, 0, 3000, false));
        check("a length named by the track", length(rec) == 190_000_000L);
        check("a film the old index thought longer was never cut (200 s, really 190)",
                OldFilmLength.from(PieceScan.of(rec)) == null);
        Files.write(rec.toPath(), named(100, 0, 6000, false));   // 3.8 s a fragment, guessed at 2 s: 380 s cut to 200
        FilmPieces was = new PieceShelf(new File(root, "third")).of(rec);
        FilmPieces is = new PieceShelf(new File(root, "third")).of(rec);
        OldFilmLength cut = OldFilmLength.from(was), keptCut = OldFilmLength.from(is);
        check("a cut film is known by its old length, from the kept index too", was != is && cut != null && keptCut != null
                && cut.oldMs == 200_000 && keptCut.oldMs == 200_000 && keptCut.trueMs == 380_000);
        check("only that exact length counts as cut", cut.cut(200_000) && !cut.cut(199_000) && !cut.cut(380_000));
        Files.write(rec.toPath(), named(100, 8, 0, true));
        FilmPieces timed = PieceScan.of(rec);
        check("a fragment's own start time wins over the sum: " + timed.startUs[99],
                timed.startUs[99] == 198_000_000L && timed.lengthUs[98] == 2_000_000L
                        && timed.durationUs == 199_900_000L);

        // Sound first and the picture's track numbered 7: its own times count, not the sound's
        Files.write(rec.toPath(), numbered());
        check("a track is known by its number, not by its place: " + length(rec), length(rec) == 2_000_000L);
        Files.write(rec.toPath(), turns());
        FilmPieces t = PieceScan.of(rec);
        check("sound and picture in pieces of their own: 3 pictures of 1 s, each with the sound before it, got " + t.count + ", " + t.durationUs,
                t.count == 3 && t.durationUs == 3_000_000L && t.startUs[2] == 2_000_000L && t.at[1] == t.at[0] + t.bytes[0]);
        check("the last sound goes on after the last picture: " + tail(rec), tail(rec) == 3_500_000L);
        Files.write(rec.toPath(), Arrays.copyOf(bytes, bytes.length - 500));
        check("a recording cut short keeps its pieces", PieceScan.of(rec).count == 1574 && PieceScan.of(rec).complete);
        Files.write(rec.toPath(), new byte[0]);
        check("an empty file has none", PieceScan.of(rec).count == 0);

        // CAP-lengthlie: a take stopped on the first picture of a piece. Media3 lists that picture as 0 long, for both our recorders.
        for (boolean soundFirst : new boolean[]{true, false}) {
            String o = soundFirst ? " (sound first)" : " (picture first)";
            lasts(rec, "one last picture, a little sound" + o, stopped(soundFirst, 1, 5.9, 0.2), 6_100_000L);
            lasts(rec, "one last picture, sound that came late" + o, stopped(soundFirst, 1, 0.3, 5.9), 6_200_000L);
            lasts(rec, "one last picture, sound that ended long before" + o, stopped(soundFirst, 1, 0, 2.816), 6_000_000L);
            lasts(rec, "one last picture, no sound" + o, stopped(soundFirst, 1, 0, 0), 6_000_000L);
            lasts(rec, "several last pictures, as before" + o, stopped(soundFirst, 30, 5.9, 1.2), 6_966_666L);
        }
        // a list kept by a build that measured it wrong is not believed
        File older = new File(root, "older");
        Files.write(rec.toPath(), stopped(true, 1, 5.9, 0.2));
        new PieceShelf(older).of(rec);
        int before = scans();
        for (File f : older.listFiles()) {
            byte[] b = Files.readAllBytes(f.toPath());
            b[3] = b[b.length - 1] = 0x35;      // "FM45"
            Files.write(f.toPath(), b);
        }
        check("a list kept before the mend is read anew", new PieceShelf(older).of(rec).durationUs == 6_100_000L && scans() == before + 1);

        // A film an old build cut (3.8 s a piece, guessed at 2 s) that also stopped on one picture: put back to its real end
        Files.write(rec.toPath(), stopped(true, 1, 5.9, 0.2, 5700));      // 3 pieces of 3.8 s and a picture at 11.4 s
        check("the end that is put back is the film's own: " + length(rec) / 1000 + " ms", length(rec) == 11_400_000L);

        // CAP-lengthback: what the app said of such a film before the mend is the mark of a clip it cut
        Files.write(rec.toPath(), stopped(true, 1, 4, 0.2));              // said 4.1 s (0.2 s by the picture's clock)
        FilmPieces took = PieceScan.of(rec);
        OldFilmLength back = OldFilmLength.from(took);
        check("a clip cut by the short reading is known", back != null && back.cut(4106) && back.trueMs == took.durationUs / 1000);
        check("one trimmed by hand, and one at its film's end, are not", back != null && !back.cut(4000) && !back.cut(back.trueMs));
        check("nor one that runs past its film's end, or was brought there by a true cut: there is no end to put back", back != null
                && !back.cut(back.trueMs + 2000) && !back.cut(TwoReadings.agreed(back.trueMs, back.trueMs + 80, true, 300)));
        OldFilmLength listed = OldFilmLength.from(new PieceShelf(kept).of(rec));
        listed = OldFilmLength.from(new PieceShelf(kept).of(rec));         // the second from the kept list
        check("it is kept with the list", listed != null && listed.cut(4106) && listed.trueMs == back.trueMs);
        Files.write(rec.toPath(), stopped(true, 1, 0, 0));
        check("a silent take read too long, and one with several last pictures, were cut by nobody", OldFilmLength.from(PieceScan.of(rec)) == null);

        // Two readings before a clip is cut: right, wrong, none, late, and a film somebody is writing
        long now = 1_000_000;
        long[] rest = {500, now - 60_000}, fresh = {500, now - 2000}, more = {900, now - 60_000};
        boolean quiet = TwoReadings.quiet(rest, rest, now);
        check("both say the same: cut to the longer", quiet && TwoReadings.agreed(6000, 6100, quiet, 300) == 6100);
        check("the second says another length: nothing", TwoReadings.agreed(4100, 6100, quiet, 300) == 0);
        check("the second has no answer: nothing", TwoReadings.agreed(4100, -1, quiet, 300) == 0 && TwoReadings.agreed(4100, 0, quiet, 300) == 0);
        check("the first has none: nothing", TwoReadings.agreed(0, 6100, quiet, 300) == 0);
        check("the answer comes late: nothing", TwoReadings.agreed(6000, 6100, quiet, 15_001) == 0);
        check("the film grew, was just written, or is gone: nothing", !TwoReadings.quiet(rest, more, now) && !TwoReadings.quiet(fresh, fresh, now)
                && !TwoReadings.quiet(null, rest, now) && !TwoReadings.quiet(rest, null, now) && TwoReadings.agreed(6000, 6100, false, 300) == 0);

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    /** Every one of these films has its last piece from 6 s. */
    static void lasts(File rec, String what, byte[] film, long us) throws Exception {
        Files.write(rec.toPath(), film);
        FilmPieces x = PieceScan.of(rec);
        long from = x.startUs[x.count - 1];
        OldFilmLength back = OldFilmLength.from(x);
        check(what + ": " + x.durationUs / 1000 + " ms, really " + us / 1000 + "; its last piece from " + from / 1000,
                Math.abs(x.durationUs - us) <= 40 && from == 6_000_000L && (back == null || !back.cut(us / 1000)));
    }

    /** Three pieces of 2 s of picture, then one of {@code pictures} (the last lists 0) with the sound that was still to come. */
    static byte[] stopped(boolean soundFirst, int pictures, double soundAt, double soundLasts) throws Exception {
        return stopped(soundFirst, pictures, soundAt, soundLasts, 3000);
    }

    /** The same with pictures of another length, in 90,000ths of a second. */
    static byte[] stopped(boolean soundFirst, int pictures, double soundAt, double soundLasts, int frame) throws Exception {
        byte[] film = numbered();
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        all.write(film, 0, 16 + java.nio.ByteBuffer.wrap(film).getInt(16));   // ftyp, moov
        for (int i = 0; i < 4; i++) {
            int n = i < 3 ? 60 : pictures;
            int[] run = new int[2 + n];
            run[0] = 0x100;
            run[1] = n;
            for (int k = 0; k < n; k++) run[2 + k] = i == 3 && k == n - 1 ? 0 : frame;
            byte[] picture = box("traf", box("tfhd", ints(0, 7)), box("tfdt", ints(0, i * 60 * frame)), box("trun", ints(run)));
            byte[] sound = i < 3 || soundLasts == 0 ? new byte[0] : box("traf", box("tfhd", ints(0, 3)),
                    box("tfdt", ints(0, (int) Math.round(soundAt * 48000))), box("trun", ints(0x100, 1, (int) Math.round(soundLasts * 48000))));
            all.write(box("moof", box("mfhd", ints(0, 1)), soundFirst ? sound : picture, soundFirst ? picture : sound));
            all.write(box("mdat", new byte[64]));
        }
        return all.toByteArray();
    }

    static long length(File f) { return PieceScan.of(f).durationUs; }

    /** 57 frames of 3000 / 90000 s a fragment, in two runs, no length beside the frames; {@code timed}: starts 2 s apart. */
    static byte[] named(int count, int tfhdFlags, int trexFrame, boolean timed) throws Exception {
        byte[] head = (byte[]) call("recording", new Class<?>[]{int.class, int.class}, 0, 1);
        if (trexFrame > 0) {   // moov is the last box: put mvex inside it
            byte[] mvex = box("mvex", box("trex", ints(0, 1, 1, trexFrame, 0, 0)));
            int moov = 16, size = head.length - moov + mvex.length;
            byte[] more = java.util.Arrays.copyOf(head, head.length + mvex.length);
            System.arraycopy(mvex, 0, more, head.length, mvex.length);
            java.nio.ByteBuffer.wrap(more).putInt(moov, size);
            head = more;
        }
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        all.write(head);
        for (int i = 0; i < count; i++) {
            byte[] tfhd = tfhdFlags == 0 ? box("tfhd", ints(0, 1)) : box("tfhd", ints(tfhdFlags, 1, 3000));
            byte[] tfdt = timed ? box("tfdt", ints(1 << 24, 0, i * 180000)) : new byte[0];
            all.write(box("moof", box("mfhd", ints(0, 1)), box("traf", tfhd, tfdt, box("trun", ints(0, 40)), box("trun", ints(0, 17)))));
            all.write(box("mdat", new byte[64]));
        }
        return all.toByteArray();
    }

    /** Sound and picture in turns, a second each, as ffmpeg writes for the web. */
    static byte[] turns() throws Exception {
        byte[] film = numbered();
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        all.write(film, 0, 16 + java.nio.ByteBuffer.wrap(film).getInt(16));   // ftyp, moov
        for (int i = 0; i < 3; i++) for (int track : new int[]{3, 7}) {
            int second = track == 3 ? 48000 : 90000;
            all.write(box("moof", box("mfhd", ints(0, 1)), box("traf", box("tfhd", ints(8, track, second / 30)),
                    box("tfdt", ints(0, i * second)), box("trun", ints(0, 30)))));
            all.write(box("mdat", new byte[64]));
        }
        return all.toByteArray();
    }

    static long tail(File rec) throws Exception {
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        all.write(turns());
        all.write(box("moof", box("mfhd", ints(0, 1)), box("traf", box("tfhd", ints(8, 3, 800)), box("tfdt", ints(0, 144000)), box("trun", ints(0, 30)))));
        Files.write(rec.toPath(), all.toByteArray());
        return length(rec);
    }

    /** One piece: 2 s of picture in track 7, a little more of sound in track 3, which comes first. */
    static byte[] numbered() throws Exception {
        byte[] sound = box("trak", box("tkhd", ints(0, 0, 0, 3)), box("mdia",
                box("mdhd", ints(0, 0, 0, 48000, 0, 0)), box("hdlr", ints(0, 0, 0x736F756E, 0, 0, 0, 0))));
        byte[] picture = box("trak", box("tkhd", ints(0, 0, 0, 7)), box("mdia",
                box("mdhd", ints(0, 0, 0, 90000, 0, 0)), box("hdlr", ints(0, 0, 0x76696465, 0, 0, 0, 0))));
        byte[] moof = box("moof", box("mfhd", ints(0, 1)), box("traf", box("tfhd", ints(8, 3, 1024)), box("trun", ints(0, 94))),
                box("traf", box("tfhd", ints(8, 7, 3000)), box("trun", ints(0, 60))));
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        for (byte[] b : new byte[][]{box("ftyp", ints(0x69736F6D, 0)), box("moov", sound, picture), moof, box("mdat", new byte[64])}) all.write(b);
        return all.toByteArray();
    }

    static byte[] box(String type, byte[]... parts) throws Exception {
        return (byte[]) call("box", new Class<?>[]{String.class, byte[][].class}, type, parts);
    }

    static byte[] ints(int... v) throws Exception { return (byte[]) call("ints", new Class<?>[]{int[].class}, (Object) v); }

    static Object call(String name, Class<?>[] types, Object... args) throws Exception {
        java.lang.reflect.Method m = Class.forName("RawFilmTest").getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(null, args);
    }

    /** By hand, on a real recording: prints the index so two versions of the scanner can be compared. */
    static void real(File f) throws Exception {
        long t = System.nanoTime();
        FilmPieces x = PieceScan.of(f);
        System.err.println((System.nanoTime() - t) / 1000000 + " ms");
        System.out.println(x.count + " " + x.durationUs + " " + x.ticks + " " + x.oldDurationUs + " " + x.shortUs);
        for (int i = 0; i < x.count; i++) System.out.println(x.at[i] + " " + x.bytes[i] + " " + x.startUs[i] + " " + x.lengthUs[i]);
    }
}
