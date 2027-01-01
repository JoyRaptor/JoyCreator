package androidx.media3.transformer;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STU-latesound: a film whose sound begins later than its picture, through the export's real sound path as in {@link ExportHolesTest}.
 * The pieces' times come as the app gets them: out of an MP4's own tables (Mp4AudioTimes; the late start stands there as an "empty" entry
 * of the edit list, as FFmpeg writes it), or from Android's reader, which gives the true ones.
 */
public final class LateSoundTest {
    static final double MAY = 25;
    static int pass, fail;

    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    interface Part { void to(DataOutputStream o) throws IOException; }

    static byte[] box(String type, Part... parts) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        for (Part p : parts) p.to(o);
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        DataOutputStream a = new DataOutputStream(all);
        a.writeInt(b.size() + 8);
        a.write(type.getBytes(StandardCharsets.US_ASCII));
        a.write(b.toByteArray());
        return all.toByteArray();
    }

    /**
     * An MP4's tables for sound pieces at these times, us. Its clock counts 48,000 a second in the sound and 1000 in the film.
     * @param emptyMs the late start, as an empty entry; 0 = none. @param lead samples of the encoder's run-up that are not played
     */
    static File mp4(long[] us, long emptyMs, int lead, boolean large) throws IOException {
        long[] at = new long[us.length];
        for (int i = 0; i < us.length; i++) at[i] = Math.round((us[i] - us[0]) * 48 / 1000.0);
        byte[] elst = box("elst", o -> {
            o.writeInt(large ? 0x01000000 : 0);
            o.writeInt(emptyMs > 0 ? 2 : 1);
            if (emptyMs > 0) { if (large) { o.writeLong(emptyMs); o.writeLong(-1); } else { o.writeInt((int) emptyMs); o.writeInt(-1); } o.writeInt(0x10000); }
            if (large) { o.writeLong(60_000); o.writeLong(lead); } else { o.writeInt(60_000); o.writeInt(lead); }
            o.writeInt(0x10000);
        });
        byte[] stts = box("stts", o -> {
            o.writeInt(0);
            o.writeInt(at.length);
            for (int i = 0; i < at.length; i++) { o.writeInt(1); o.writeInt((int) (i + 1 < at.length ? at[i + 1] - at[i] : 1024)); }
        });
        byte[] mdhd = box("mdhd", o -> { o.writeInt(0); o.writeInt(0); o.writeInt(0); o.writeInt(48_000); o.writeInt(60 * 48_000); o.writeInt(0); });
        byte[] hdlr = box("hdlr", o -> { o.writeInt(0); o.writeInt(0); o.writeBytes("soun"); o.write(new byte[13]); });
        byte[] stbl = box("stbl", o -> o.write(stts)), minf = box("minf", o -> o.write(stbl));
        byte[] mdia = box("mdia", o -> { o.write(mdhd); o.write(hdlr); o.write(minf); });
        byte[] edts = box("edts", o -> o.write(elst)), trak = box("trak", o -> { o.write(edts); o.write(mdia); });
        byte[] mvhd = box("mvhd", o -> {
            if (large) { o.writeInt(0x01000000); o.writeLong(0); o.writeLong(0); o.writeInt(1000); o.writeLong(60_000); }
            else { o.writeInt(0); o.writeInt(0); o.writeInt(0); o.writeInt(1000); o.writeInt(60_000); }
            o.write(new byte[80]);
        });
        byte[] moov = box("moov", o -> { o.write(mvhd); o.write(trak); });
        File f = File.createTempFile("latesound", ".mp4");
        f.deleteOnExit();
        Files.write(f.toPath(), moov);
        return f;
    }

    static long[] read(File f) throws Exception {
        Method m = Class.forName("com.fadcam.ui.faditor.export.Mp4AudioTimes").getDeclaredMethod("read", File.class);
        m.setAccessible(true);
        return (long[]) m.invoke(null, f);
    }

    /** The sound begins at {@code x} s. @param table its times out of the file's tables, or true as Android's reader gives them */
    static ExportHolesTest.Source late(double x, ExportHolesTest.Lost lost, boolean table) {
        long late = Math.round(x * 1000) * 1000;
        ExportHolesTest.Source s = new ExportHolesTest.Source("") {
            long[] known;
            @Override long[] times() {
                long[] t = super.times();
                if (!table) return t;
                try {
                    if (known == null) known = read(mp4(t, late / 1000, 0, x > 1));
                    return known;
                } catch (Exception e) { throw new AssertionError(e); }
            }
        };
        for (int i = 0; ; i++) {
            long at = late + i * 1024L * 1_000_000L / 48_000;
            if (at >= 60_000_000L - 21_334) break;
            if (i >= 8 && lost.at((late + (i - i % 8) * 1024L * 1_000_000L / 48_000) / 1e6)) {
                int next = (int) Math.ceil(at / 1e6);
                if (next <= 60 && next * 1e6 < at + 21_334) s.gone[next] = true;     // the click went with it
                continue;
            }
            s.pts.add(at);
            s.from.add((int) Math.round(at * 48 / 1000.0));
        }
        for (int i = 1; i < 60 && i * 1_000_000L < late; i++) s.gone[i] = true;
        return s;
    }

    static void film(String how, double speed, ExportHolesTest.Cut... cuts) throws Exception {
        double at = 0;
        List<Double> want = new ArrayList<>();
        // Media3 keeps the silence at the very start of a row as long as it is in the file, whatever the speed (HoleFill.firstOfRow): played
        // faster, what should be heard by then is not heard, and all after it is on time. Told in the line, not hidden.
        double silent = speed > 1 ? cuts[0].s.pts.get(0) / 1000.0 - cuts[0].in : 0;
        int lost = 0;
        for (ExportHolesTest.Cut c : cuts) {
            for (int i = 1; i < c.s.seconds; i++) if (i * 1000 >= c.in && i * 1000 < c.out && c.s.has(i)) {
                if (at + (i * 1000 - c.in) / speed < silent) lost++; else want.add(at + (i * 1000 - c.in) / speed);
            }
            at += (c.out - c.in) / speed;
        }
        short[] x = ExportHolesTest.exported(speed, false, cuts);
        List<Double> got = ExportHolesTest.clicks(x, 48_000);
        double most = 0;
        int n = Math.min(got.size(), want.size());
        for (int i = 0; i < n; i++) if (Math.abs(got.get(i) - want.get(i)) > Math.abs(most)) most = got.get(i) - want.get(i);
        check(got.size() == want.size() && Math.abs(most) <= MAY && Math.abs(x.length / 48.0 - at) < 30,
                String.format(Locale.US, "%s, speed %.1f: %d of %d clicks, most %+.0f ms off, %.3f s of %.3f%s", how, speed, got.size(), want.size(), most, x.length / 48_000.0, at / 1000,
                        lost == 0 ? "" : ", " + lost + " not heard at the start (as Media3 begins a row)"));
    }

    public static void main(String[] a) throws Exception {
        ExportHolesTest.Lost none = t -> false, small = t -> t % 2 >= 0.3 && t % 2 < 0.47;
        ExportHolesTest.Source whole = ExportHolesTest.source("", 0, 1, 0, none);
        for (boolean table : new boolean[]{true, false}) for (double x : new double[]{0, 0.06, 0.17, 0.34, 2.5}) for (ExportHolesTest.Lost l : new ExportHolesTest.Lost[]{none, small}) {
            ExportHolesTest.Source s = late(x, l, table);
            String who = String.format(Locale.US, "sound %.2f s late%s, times by %s: ", x, l == none ? "" : " and with holes", table ? "the file's tables" : "Android's reader");
            for (double speed : new double[]{0.5, 1, 1.5}) {
                film(who + "one clip", speed, ExportHolesTest.of(s, 0, 60_000));
                film(who + "its start, then another clip", speed, new ExportHolesTest.Cut(s, 0, 20_500), new ExportHolesTest.Cut(whole, 30_500, 60_000));
                film(who + "after another clip", speed, new ExportHolesTest.Cut(whole, 0, 9_500), new ExportHolesTest.Cut(s, 0, 60_000));
            }
            film(who + "cut out 20.5 to 30.5 s", 1, ExportHolesTest.of(s, 0, 20_500, 30_500, 60_000));
            film(who + "two clips that begin later than it", 1, ExportHolesTest.of(s, 5_000, 20_500, 30_500, 60_000));
        }
        // the tables alone
        long[] even = new long[100];
        for (int i = 0; i < even.length; i++) even[i] = i * 1024L * 1_000_000L / 48_000;
        for (boolean large : new boolean[]{false, true}) {
            check(read(mp4(even, 0, 0, large))[0] == 0, "no late start: the first piece at 0");
            check(read(mp4(even, 0, 1024, large))[0] == -21_333, "the encoder's run-up of 21 ms alone: the first piece at -21 ms, as it was");
            check(read(mp4(even, 0, 2112, large))[0] == -44_000, "the encoder's run-up of 44 ms alone: the first piece at -44 ms, as it was");
            long first = read(mp4(even, 500, 1024, large))[0];
            check(Math.abs(first - (500_000 - 21_333)) < 50, "half a second late and a run-up of 21 ms: the first piece at 478.7 ms: " + first / 1000.0);
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}