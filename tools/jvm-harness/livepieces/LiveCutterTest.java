import cc.joycreator.remote.LiveCutter;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The camera's film cut short for browsers. See run-livepieces.sh.
 * With two folders it cuts a real take again: java LiveCutterTest <folder with init.mp4 and seg-N.m4s> <out folder>,
 * with -Dt1 and -Dt2 as the two tracks' time bases.
 */
public class LiveCutterTest {
    static int passes, fails;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL: " + what); }
    }

    static final class P { int number; byte[] data; long ms; }
    static final class S { int track; long us; boolean whole; byte[] data; int ticks; long at; }

    public static void main(String[] a) throws Exception {
        if (a.length == 2) { recut(new File(a[0]), new File(a[1])); return; }
        try {
            all();
        } catch (Throwable t) {
            check(false, "stopped by " + t);
        }
        System.out.println((fails == 0 ? "PASS" : "FAIL") + " LiveCutterTest " + passes + "/" + (passes + fails));
        System.exit(fails == 0 ? 0 : 1);
    }

    static byte[] picture(int n) { return new byte[]{0, 0, 0, 1, 0x65, (byte) n, 7, 0, 0, 1, 0x41, (byte) n}; }

    /** Sound every 21.333 ms and 30 pictures a second, a whole one every two seconds, by one clock, as our recorders give them (AUD-rec). */
    static List<P> film(int seconds, long soundFrom, boolean sound) {
        List<P> got = new ArrayList<>();
        LiveCutter c = cutter(got, true);
        long nextSound = 9_000_000 + soundFrom;
        for (int i = 0; i < seconds * 30; i++) {
            long us = 9_000_000 + i * 1_000_000L / 30;
            for (; sound && nextSound <= us; nextSound += 21_333)
                c.add(0, ByteBuffer.wrap(new byte[]{1, 2, 3}), nextSound, false);
            c.add(1, ByteBuffer.wrap(picture(i)), us, i % 60 == 0);
        }
        return got;
    }

    static LiveCutter cutter(List<P> got, boolean sound) {
        byte[] s = trak(1, "soun", 48000), v = trak(sound ? 2 : 1, "vide", 90000);
        byte[] moov = sound ? box("moov", box("mvhd", new byte[20]), s, v) : box("moov", v);
        return new LiveCutter(join(box("ftyp", new byte[8]), moov), (n, d, ms) -> {
            P p = new P(); p.number = n; p.data = d; p.ms = ms; got.add(p);
        });
    }

    static void all() {
        List<P> f = film(6, 0, true);
        check(f.size() >= 11 && f.size() <= 13, "six seconds make about twelve pieces, not two (" + f.size() + ")");
        check(f.get(0).ms <= 270, "the first is a quarter of a second (" + f.get(0).ms + ")");
        boolean counted = true, short_ = true;
        long sum = 0;
        for (int i = 0; i < f.size(); i++) {
            counted &= f.get(i).number == i + 1;
            short_ &= f.get(i).ms <= 540;
            sum += f.get(i).ms;
        }
        check(counted && short_, "they count up by one and none is longer than half a second");
        List<S> all = new ArrayList<>();
        boolean ledByWhole = true;
        for (P p : f) {
            List<S> in = read(p.data);
            List<S> v = only(in, 2);
            for (int i = 1; i < v.size(); i++) ledByWhole &= !v.get(i).whole;
            all.addAll(in);
        }
        check(ledByWhole, "a whole picture always leads its piece");
        List<S> v = only(all, 2), s = only(all, 1);
        check(v.get(0).at == 0 && s.get(0).at == 0, "both begin at nought, like the file");
        check(joined(v) && joined(s), "every sample ends where the next begins, across pieces too");
        check(Math.abs(v.get(v.size() - 1).at / 90.0 - sum) < 60, "their lengths are the film's length");
        check(Arrays.equals(v.get(3).data, new byte[]{0, 0, 0, 3, 0x65, 3, 7, 0, 0, 0, 2, 0x41, 3}), "marks became lengths");
        check(Arrays.equals(s.get(9).data, new byte[]{1, 2, 3}), "sound is untouched");
        check(v.get(0).whole && !v.get(1).whole && v.get(60).whole && s.get(5).whole, "whole pictures are told from changes");
        check(v.size() >= 160 && inOrder(v), "no picture is lost or moved");

        f = film(3, 700_000, true);
        check(!only(read(f.get(0).data), 1).isEmpty(), "a microphone 0.7 s late is waited for");
        check(near(only(read(f.get(0).data), 1).get(0).at, 700), "and its sound stands 0.7 s in, where it was heard");
        for (long from : new long[]{12_000, 60_000, -5_000, -50_000}) {
            all.clear();
            for (P p : film(3, from, true)) all.addAll(only(read(p.data), 1));
            long first = from >= 0 ? from : from + 21_333 * ((-from + 21_332) / 21_333);     // the first bit heard after the first picture
            check(near(all.get(0).at, first / 1000.0) && joined(all), "sound " + from / 1000 + " ms from the first picture stays there (" + all.get(0).at / 48 + " ms)");
        }
        f = film(4, 0, false);
        check(f.size() > 3 && f.get(0).ms >= 1500 && f.get(0).ms < 1600, "one that never comes is not (" + f.get(0).ms + ")");

        List<P> got = new ArrayList<>();
        LiveCutter c = cutter(got, false);
        for (int i = 0; i < 60; i++) c.add(0, ByteBuffer.wrap(picture(i)), i * 33_333L, i == 0);
        check(got.size() >= 3 && got.get(0).ms <= 270, "a take without a microphone waits for nothing");
        got.clear();
        c = cutter(got, true);
        for (int i = 0, k = 0; i < 120; i++) {      // a busy phone: the sound's times are uneven too
            for (; k * 21_333L < i * 33_333L; k++) c.add(0, ByteBuffer.wrap(new byte[]{1}), k * 21_333L + (k * k % 11) * 1_900L, false);
            c.add(1, ByteBuffer.wrap(picture(i)), i * 33_333L, i % 60 == 0);
        }
        all.clear();
        for (P p : got) all.addAll(only(read(p.data), 1));
        check(joined(all) && all.size() > 150, "sound at uneven times leaves no holes between pieces");
        boolean even = true;
        for (S x : all) even &= x.ticks == 1024;
        check(even, "and each bit lasts as long as it really does");
        got.clear();
        c = cutter(got, true);
        for (int i = 0, k = 0; i < 180; i++) {      // nothing from the microphone between 2 s and 3 s
            for (; k * 21_333L < i * 33_333L; k++) if (k < 94 || k > 140) c.add(0, ByteBuffer.wrap(new byte[]{1}), k * 21_333L, false);
            c.add(1, ByteBuffer.wrap(picture(i)), i * 33_333L, i % 60 == 0);
        }
        List<S> gone = new ArrayList<>();
        for (P p : got) gone.addAll(only(read(p.data), 1));
        check(joined(gone) && Math.abs(gone.get(94).at - 141 * 1024) < 40, "after a real gap sound is where it belongs (" + gone.get(94).at + ")");

        got.clear();
        c = cutter(got, false);
        for (int i = 0; i < 60; i++) c.add(0, ByteBuffer.wrap(picture(i)), i * 33_333L + (i * i % 7) * 4_000L, i == 0);
        all.clear();
        for (P p : got) all.addAll(read(p.data));
        check(joined(all) && all.size() > 40, "pictures at uneven times keep them");
        c.add(5, ByteBuffer.wrap(picture(1)), 0, true);
        check(true, "an unknown track does no harm");

        got.clear();
        c = cutter(got, true);
        c.add(1, ByteBuffer.wrap(picture(0)), 0, true);
        for (int i = 0; i < 500; i++) c.add(0, ByteBuffer.wrap(new byte[]{1}), i * 21_333L, false);
        check(got.size() >= 4, "sound alone does not pile up");
        byte[] ready = {0, 0, 0, 3, 0x65, 1, 2};
        got.clear();
        c = cutter(got, false);
        for (int i = 0; i < 20; i++) c.add(0, ByteBuffer.wrap(ready), i * 33_333L, i == 0);
        check(Arrays.equals(read(got.get(0).data).get(0).data, ready), "a picture that has lengths keeps them");
    }

    static boolean near(long ticks, double ms) { return Math.abs(ticks / 48.0 - ms) < 1; }

    static boolean joined(List<S> l) {
        for (int i = 1; i < l.size(); i++) if (Math.abs(l.get(i - 1).at + l.get(i - 1).ticks - l.get(i).at) > 1) return false;
        return true;
    }

    static boolean inOrder(List<S> v) {
        for (int i = 0; i < v.size(); i++) if (v.get(i).data[5] != (byte) i) return false;
        return true;
    }

    static List<S> only(List<S> l, int track) {
        List<S> o = new ArrayList<>();
        for (S s : l) if (s.track == track) o.add(s);
        return o;
    }

    // ---- reading a piece ----

    /** The phone's pieces, and those of other tools, which may leave out what every sample has in common. */
    static List<S> read(byte[] b) {
        List<S> out = new ArrayList<>();
        ByteBuffer d = ByteBuffer.wrap(b);
        int moof = 0;
        while (!kind(b, moof).equals("moof")) moof += d.getInt(moof);
        for (int at = moof + 8; at < moof + d.getInt(moof); at += d.getInt(at)) {
            if (!kind(b, at).equals("traf")) continue;
            int track = 0, ticks = 0, size = 0, how = 0;
            long base = 0;
            for (int i = at + 8; i < at + d.getInt(at); i += d.getInt(i)) {
                int flags = d.getInt(i + 8) & 0xffffff;
                if (kind(b, i).equals("tfhd")) {
                    track = d.getInt(i + 12);
                    int o = i + 16 + ((flags & 1) != 0 ? 8 : 0) + ((flags & 2) != 0 ? 4 : 0);
                    if ((flags & 8) != 0) { ticks = d.getInt(o); o += 4; }
                    if ((flags & 16) != 0) { size = d.getInt(o); o += 4; }
                    if ((flags & 32) != 0) how = d.getInt(o);
                }
                if (kind(b, i).equals("tfdt")) base = b[i + 8] == 1 ? d.getLong(i + 12) : d.getInt(i + 12);
                if (!kind(b, i).equals("trun")) continue;
                int o = i + 20, from = moof + d.getInt(i + 16), first = how;
                if ((flags & 4) != 0) { first = d.getInt(o); o += 4; }
                for (int k = 0; k < d.getInt(i + 12); k++) {
                    S s = new S();
                    s.track = track;
                    s.at = base;
                    int f = k == 0 ? first : how;
                    s.ticks = ticks;
                    int n = size;
                    if ((flags & 0x100) != 0) { s.ticks = d.getInt(o); o += 4; }
                    if ((flags & 0x200) != 0) { n = d.getInt(o); o += 4; }
                    if ((flags & 0x400) != 0) { f = d.getInt(o); o += 4; }
                    if ((flags & 0x800) != 0) o += 4;
                    s.whole = (f & 0x10000) == 0;
                    s.data = Arrays.copyOfRange(b, from, from + n);
                    base += s.ticks;
                    from += n;
                    out.add(s);
                }
            }
        }
        return out;
    }

    static void recut(File in, File to) throws Exception {
        byte[] header = Files.readAllBytes(new File(in, "init.mp4").toPath());
        to.mkdirs();
        Files.write(new File(to, "init.mp4").toPath(), header);
        List<Long> ms = new ArrayList<>();
        LiveCutter c = new LiveCutter(header, (n, d, l) -> {
            ms.add(l);
            try { Files.write(new File(to, "seg-" + n + ".m4s").toPath(), d); } catch (Exception e) { throw new RuntimeException(e); }
        });
        File[] files = in.listFiles((d, n) -> n.endsWith(".m4s"));
        Arrays.sort(files, (x, y) -> num(x) - num(y));
        int uneven = Integer.getInteger("uneven", 0), k = 0;
        for (File f : files) {
            List<S> all = read(Files.readAllBytes(f.toPath()));
            all.sort((x, y) -> Long.compare(x.at * Integer.getInteger("t" + y.track), y.at * Integer.getInteger("t" + x.track)));
            for (S s : all) c.add(s.track - 1, ByteBuffer.wrap(s.data), s.at * 1_000_000L / Integer.getInteger("t" + s.track) + (s.track == 2 ? k++ * k % 11 * uneven : 0), s.whole);
        }
        System.out.println(ms.size() + " pieces, lengths " + ms);
    }

    static int num(File f) { return Integer.parseInt(f.getName().replaceAll("\\D", "").replaceAll("4$", "")); }

    static String kind(byte[] b, int at) { return new String(b, at + 4, 4, StandardCharsets.US_ASCII); }

    // ---- making a header ----

    static byte[] trak(int id, String kind, int perSecond) {
        ByteBuffer tkhd = ByteBuffer.allocate(84).putInt(0).putInt(0).putInt(0).putInt(id);
        ByteBuffer mdhd = ByteBuffer.allocate(24).putInt(0).putInt(0).putInt(0).putInt(perSecond);
        ByteBuffer hdlr = ByteBuffer.allocate(25).putInt(0).putInt(0).put(kind.getBytes(StandardCharsets.US_ASCII));
        ByteBuffer entry = ByteBuffer.allocate(28).putInt(24, 48000 << 16);
        byte[] table = kind.equals("soun") ? box("minf", box("stbl", box("stsd", new byte[]{0, 0, 0, 0, 0, 0, 0, 1}, box("mp4a", entry.array())))) : new byte[0];
        return box("trak", box("tkhd", tkhd.array()), box("mdia", box("mdhd", mdhd.array()), box("hdlr", hdlr.array()), table));
    }

    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) o.write(p, 0, p.length);
        return o.toByteArray();
    }

    static byte[] box(String name, byte[]... parts) {
        byte[] in = join(parts);
        return join(ByteBuffer.allocate(8).putInt(in.length + 8).put(name.getBytes(StandardCharsets.US_ASCII)).array(), in);
    }
}
