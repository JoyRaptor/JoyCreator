import android.content.Context;
import android.net.Uri;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.extractor.ChunkIndex;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;
import com.arthenica.ffmpegkit.FFmpegKit;
import com.fadcam.FLog;

import cc.joycreator.film.FlatCopies;
import cc.joycreator.film.RawFilm;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Opening a long raw recording in Studio: nothing scans it on the caller's (main) thread, and the background copy is
 * made once and never half. The real classes of cc.joycreator.film.
 */
public class RawFilmTest {
    static int failed = 0;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("fmp4open").toFile();
        Context.root = root;
        Context context = new Context();

        // --- the open ---
        File rec = new File(root, "rec.mp4");
        Files.write(rec.toPath(), recording(3, 1));
        RawFilm factory = new RawFilm(context);
        MediaSource source = factory.source(MediaItem.fromUri(Uri.fromFile(rec)));
        // Written after the call: only a scan made later, when the player loads, can know these two
        Files.write(rec.toPath(), fragments(2, 1), StandardOpenOption.APPEND);
        SeekMap map = load(source);
        check("source() does not scan: the index has the 5 fragments there at load time, got "
                + (map instanceof ChunkIndex ? ((ChunkIndex) map).length : -1), map instanceof ChunkIndex && ((ChunkIndex) map).length == 5);
        check("seekable, 10 s long", map.isSeekable() && map.getDurationUs() == 10_000_000L);
        ChunkIndex index = (ChunkIndex) map;
        check("fragment 1 starts where its moof does, at 2 s", index.offsets[1] == index.offsets[0] + index.sizes[0]
                && index.timesUs[1] == 2_000_000L);

        // --- the logs ---
        File big = new File(root, "long.mp4");
        Files.write(big.toPath(), recording(1574, 1));
        FLog.lines.clear();
        map = load(factory.source(MediaItem.fromUri(Uri.fromFile(big))));
        check("1,574 fragments indexed", ((ChunkIndex) map).length == 1574);
        check("a long recording's open writes a few log lines, got " + FLog.lines.size(), FLog.lines.size() <= 5);

        // --- the background copy ---
        File remuxed = new File(root, "files/faditor/remuxed");
        remuxed.mkdirs();
        File dead = new File(remuxed, "killed.part.mp4");
        Files.write(dead.toPath(), new byte[1000]);
        dead.setLastModified(System.currentTimeMillis() - 3_600_000L);
        FlatCopies remuxer = new FlatCopies(context);
        check("a recording needs a copy, a film that is one already does not", FlatCopies.needed(big) && !FlatCopies.needed(flatFile(root)));
        long time = big.lastModified();
        byte[] film = Files.readAllBytes(big.toPath());
        Files.write(big.toPath(), new byte[film.length]);
        big.setLastModified(time);
        check("its opening is read once, not at every question", FlatCopies.needed(big));
        Files.write(big.toPath(), film);
        big.setLastModified(time);
        check("not one that is gone, or not a film", !FlatCopies.needed(new File(root, "nope.mp4")) && !FlatCopies.needed(root) && !FlatCopies.needed(null));

        File out = remuxer.place(big);
        check("a half-done copy of a killed app is cleared away", !dead.exists());

        // A copy cut short after its moov went in must not be taken for the finished one
        byte[] whole = flat((int) big.length());
        Files.write(out.toPath(), java.util.Arrays.copyOf(whole, (int) (whole.length * 0.95)));
        out.setLastModified(System.currentTimeMillis() + 5000);
        check("a cut-short copy is not used", !remuxer.ready(big));
        Files.deleteIfExists(out.toPath());

        AtomicInteger runs = new AtomicInteger();
        CountDownLatch started = new CountDownLatch(1), go = new CountDownLatch(1);
        FFmpegKit.ffmpeg = to -> {
            runs.incrementAndGet();
            try {
                Files.write(to.toPath(), new byte[500]);
                started.countDown();
                go.await(10, TimeUnit.SECONDS);
                Files.write(to.toPath(), whole);
            } catch (Exception e) { return 1; }
            return 0;
        };
        CountDownLatch both = new CountDownLatch(2);
        AtomicInteger good = new AtomicInteger();
        FlatCopies.Asker cb = new FlatCopies.Asker() {
            @Override public void copied(File copy) { if (copy != null) good.incrementAndGet(); both.countDown(); }
            @Override public void percent(int p) {}
        };
        remuxer.ask(big, cb);
        started.await(10, TimeUnit.SECONDS);
        check("while it is being made the copy is not used", !out.exists() && !remuxer.ready(big));
        new FlatCopies(context).ask(big, cb);
        File[] sync = new File[1];
        Thread export = new Thread(() -> sync[0] = new FlatCopies(context).make(big));
        export.start();
        Thread.sleep(300);
        go.countDown();
        both.await(10, TimeUnit.SECONDS);
        export.join(10_000);
        check("three askers, one copy made, got " + runs.get(), runs.get() == 1);
        check("all three got it", good.get() == 2 && out.equals(sync[0]) && remuxer.ready(big));

        File other = new File(root, "other.mp4");
        Files.write(other.toPath(), recording(4, 1));
        FFmpegKit.ffmpeg = to -> {
            try { Files.write(to.toPath(), new byte[500]); } catch (IOException e) { /* reported by the check */ }
            return 255;
        };
        check("a failed copy leaves nothing behind", remuxer.make(other) == null
                && !remuxer.place(other).exists() && remuxed.listFiles().length == 1);

        check("the room a copy takes is found by its film", remuxer.bytes(Uri.fromFile(big)) == whole.length
                && remuxer.bytes(Uri.fromFile(other)) == 0 && remuxer.bytes(null) == 0);
        File old = new File(remuxed, "old-remuxed-1.mp4"), half = new File(remuxed, "x.part.mp4");
        Files.write(old.toPath(), new byte[10]);
        Files.write(half.toPath(), new byte[10]);
        old.setLastModified(System.currentTimeMillis() - 31L * 86_400_000L);
        check("a month old goes, a half being made and this week's stay", remuxer.tidy(30, 1L << 40) == 1 && !old.exists() && half.exists() && out.exists());
        check("over the room given, the oldest go", remuxer.tidy(30, 100) == 1 && !out.exists() && half.exists());

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    static File flatFile(File root) throws IOException {
        File f = new File(root, "flat.mp4");
        Files.write(f.toPath(), flat(5000));
        return f;
    }

    /** Runs the source the way the player's loading thread does. */
    static SeekMap load(MediaSource source) throws Exception {
        SeekMap[] got = new SeekMap[1];
        Throwable[] threw = new Throwable[1];
        Thread t = new Thread(() -> {
            try {
                Extractor e = ((ProgressiveMediaSource) source).extractors.createExtractors()[0];
                e.init(new ExtractorOutput() {
                    @Override public TrackOutput track(int id, int type) { return null; }
                    @Override public void endTracks() {}
                    @Override public void seekMap(SeekMap m) { got[0] = m; }
                });
                e.read(null, new PositionHolder());
            } catch (Throwable x) { threw[0] = x; }
        }, "loader");
        t.start();
        t.join();
        if (threw[0] != null) throw new RuntimeException(threw[0]);
        return got[0];
    }

    // ---- a small fragmented recording: one video track, 2 s fragments of 60 samples ----

    static byte[] recording(int count, int mdatFill) throws IOException {
        byte[] mdhd = box("mdhd", ints(0, 0, 0, 90000, 0, 0));
        byte[] hdlr = box("hdlr", ints(0, 0, 0x76696465, 0, 0, 0, 0));
        byte[] moov = box("moov", box("mvhd", ints(0, 0, 0, 1000, 0)), box("trak", box("mdia", mdhd, hdlr)));
        return join(box("ftyp", ints(0x69736F6D, 0)), moov, fragments(count, mdatFill));
    }

    static byte[] fragments(int count, int mdatFill) throws IOException {
        int[] trun = new int[2 + 1 + 60];
        trun[0] = 0x000101;   // data offset + sample durations
        trun[1] = 60;
        for (int i = 0; i < 60; i++) trun[3 + i] = 3000;
        byte[] moof = box("moof", box("mfhd", ints(0, 1)), box("traf", box("tfhd", ints(0, 1)), box("trun", ints(trun))));
        byte[] one = join(moof, box("mdat", new byte[256 * mdatFill]));
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (int i = 0; i < count; i++) all.write(one);
        return all.toByteArray();
    }

    /** A finished faststart copy: moov first, then all the media. */
    static byte[] flat(int length) throws IOException {
        byte[] head = join(box("ftyp", ints(0x69736F6D, 0)), box("moov", box("mvhd", ints(0, 0, 0, 1000, 0))));
        return join(head, box("mdat", new byte[length - head.length - 8]));
    }

    static byte[] box(String type, byte[]... parts) throws IOException {
        byte[] body = join(parts);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(8 + body.length);
        d.writeBytes(type);
        d.write(body);
        return b.toByteArray();
    }

    static byte[] ints(int... v) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(b);
        for (int x : v) d.writeInt(x);
        return b.toByteArray();
    }

    static byte[] join(byte[]... parts) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (byte[] p : parts) b.write(p);
        return b.toByteArray();
    }
}
