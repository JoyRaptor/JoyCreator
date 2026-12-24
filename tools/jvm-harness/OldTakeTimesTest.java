package androidx.media3.muxer;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;

import com.fadcam.media.OldTakeTimes;
import com.google.common.collect.ImmutableList;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** AUD-old: films written by the film writer as it was until 2026-12-24, put right. Compiled with that writer, and with today's (NEW). */
public final class OldTakeTimesTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static File film(long[] pictures, long[] sounds, boolean header) throws Exception {
        File f = File.createTempFile("old", ".mp4");
        f.deleteOnExit();
        try (FileOutputStream o = new FileOutputStream(f)) {
            FragmentedMp4Writer w = new FragmentedMp4Writer(s -> {
                if (s.isInitSegment && !header) return;
                ByteBuffer all = s.payload.duplicate();
                all.clear();
                byte[] x = new byte[all.remaining()];
                all.get(x);
                try { o.write(x); } catch (java.io.IOException e) { throw new RuntimeException(e); }
            }, new MetadataCollector(), AnnexBToAvccConverter.DEFAULT, 2000, true);
            // sound first, as our recorders add them
            Track a = sounds.length == 0 ? null : w.addTrack(1, new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setSampleRate(48000).setChannelCount(1)
                    .setInitializationData(ImmutableList.of(new byte[]{0x11, (byte) 0x88})).build());
            Track v = w.addTrack(2, new Format.Builder().setSampleMimeType(MimeTypes.VIDEO_MP4V).setWidth(64).setHeight(64)
                    .setInitializationData(ImmutableList.of(new byte[]{0, 0, 1, (byte) 0xB0, 1})).build());
            long key = Long.MIN_VALUE / 2;
            for (int i = 0, k = 0; i < pictures.length || k < sounds.length; ) {
                ByteBuffer data = ByteBuffer.wrap(new byte[]{1, 2, 3, 4, 5, 6, 7, 8});
                if (k >= sounds.length || i < pictures.length && pictures[i] <= sounds[k]) {
                    boolean isKey = pictures[i] - key >= 1_000_000;
                    if (isKey) key = pictures[i];
                    w.writeSampleData(v, data, new BufferInfo(pictures[i++], 8, isKey ? C.BUFFER_FLAG_KEY_FRAME : 0));
                } else w.writeSampleData(a, data, new BufferInfo(sounds[k++], 8, C.BUFFER_FLAG_KEY_FRAME));
            }
            w.close();
        }
        return f;
    }

    /** Where a film's pictures stand, by where its pieces say they begin, and by adding the lengths up. */
    static List<List<Long>> times(File f) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(f.toPath()));
        List<Long> said = new ArrayList<>(), summed = new ArrayList<>();
        long sum = 0;
        for (int i = 0; i + 8 <= b.limit(); i += b.getInt(i)) {
            if (b.getInt(i + 4) != 0x6d6f6f66) continue;
            for (int t = i + 8; t < i + b.getInt(i); t += b.getInt(t)) {
                if (b.getInt(t + 4) != 0x74726166) continue;
                int te = t + b.getInt(t), h = FragmentTimesTest.find(b, t + 8, te, "tfhd"), d = FragmentTimesTest.find(b, t + 8, te, "tfdt"), u = FragmentTimesTest.find(b, t + 8, te, "trun");
                if (b.getInt(h + 12) != 2) continue;
                long at = b.get(d + 8) == 1 ? b.getLong(d + 12) : b.getInt(d + 12);
                int fl = b.getInt(u + 8) & 0xFFFFFF, p = u + 16 + ((fl & 1) != 0 ? 4 : 0) + ((fl & 4) != 0 ? 4 : 0), st = 4 * Integer.bitCount(fl & 0xF00);
                for (int k = 0; k < b.getInt(u + 12); k++, p += st) {
                    said.add(at * 1_000_000 / 90_000);
                    summed.add(sum * 1_000_000 / 90_000);
                    at += b.getInt(p);
                    sum += b.getInt(p);
                }
            }
        }
        return Arrays.asList(said, summed);
    }

    /** The furthest of the first {@code n}, in ms. */
    static double off(long[] put, List<Long> got, int n) {
        if (put.length != got.size()) return 1e6;
        double m = 0;
        for (int i = 0; i < n; i++) m = Math.max(m, Math.abs(put[i] - got.get(i)) / 1000.0);
        return m;
    }

    /** How many pictures stand before the film's last piece: about that one nothing is known. */
    static int known(File f) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(f.toPath()));
        int n = 0, last = 0;
        for (int i = 0; i + 8 <= b.limit(); i += b.getInt(i)) {
            if (b.getInt(i + 4) != 0x6d6f6f66) continue;
            for (int t = i + 8; t < i + b.getInt(i); t += b.getInt(t)) if (b.getInt(t + 4) == 0x74726166 && b.getInt(FragmentTimesTest.find(b, t + 8, t + b.getInt(t), "tfhd") + 12) == 2) {
                last = b.getInt(FragmentTimesTest.find(b, t + 8, t + b.getInt(t), "trun") + 12);
                n += last;
            }
        }
        return n - last;
    }

    public static void main(String[] args) throws Exception {
        boolean today = args.length > 0;
        double before = 0, after = 0, added = 0;
        int seen = 0, size = 0;
        for (int s = 0; s < 30; s++) {
            long[] p = FragmentTimesTest.still(0, 40_000_000, s);
            File f = film(p, FragmentTimesTest.steady(0, 21_333, 1870), true);
            int n = known(f);
            before = Math.max(before, off(p, times(f).get(0), n));
            OldTakeTimes.Found x = OldTakeTimes.look(f);
            if (x != null && x.worstMs > 0) seen++;
            long was = f.length();
            if (!today && OldTakeTimes.repair(f)) {
                if (f.length() != was) size++;
                after = Math.max(after, off(p, times(f).get(0), n));
                added = Math.max(added, off(p, times(f).get(1), n));
                if (OldTakeTimes.look(f) != null) size += 100;
            }
            f.delete();
        }
        if (today) {
            check(before < 0.2 && seen == 0, "films of today's writer are right, and none is taken for an old one (" + before + " ms, " + seen + " taken)");
        } else {
            check(before > 300 && seen == 30, "thirty old films of a still screen are told by their numbers (worst picture " + before + " ms off, " + seen + " of 30)");
            check(after < 0.2 && added < 0.2, "put right, every picture stands where it was seen (" + after + " ms; for a reader that adds up " + added + ")");
            check(size == 0, "the file keeps its size, and is not offered a second time");
        }
        long[] steady = FragmentTimesTest.steady(0, 33_333, 900);
        File f = film(steady, FragmentTimesTest.steady(0, 21_333, 1400), true);
        OldTakeTimes.Found x = OldTakeTimes.look(f);
        check(x == null || x.worstMs < 40 && x.moved == 0, "a film whose pictures come evenly has nothing to put right");
        f = film(FragmentTimesTest.still(0, 40_000_000, 5), new long[0], true);
        check(today == (OldTakeTimes.look(f) == null), "a silent one is told too");
        byte[] whole = Files.readAllBytes(f.toPath());
        Files.write(f.toPath(), Arrays.copyOf(whole, whole.length - 37));
        OldTakeTimes.look(f);
        Files.write(f.toPath(), Arrays.copyOf(whole, 700));
        OldTakeTimes.look(f);
        Files.write(f.toPath(), new byte[5000]);
        check(OldTakeTimes.look(f) == null && !OldTakeTimes.repair(f), "a film cut off, a stump and a file of noughts do no harm");
        System.out.println("OldTakeTimesTest" + (today ? " (today's writer)" : "") + ": " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
