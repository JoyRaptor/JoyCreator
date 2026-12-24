package androidx.media3.muxer;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;

import com.google.common.collect.ImmutableList;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** AUD-rec: every picture and every sound of a take stands in the file where the recorder said, whatever the chunks. */
public final class FragmentTimesTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static final class Read {
        final List<List<Long>> us = Arrays.asList(new ArrayList<>(), new ArrayList<>());
        /** The same for a reader that adds up the lengths and never looks where a piece says it begins: Android's own (12-24). */
        final List<List<Long>> summed = Arrays.asList(new ArrayList<>(), new ArrayList<>());
        final long[] sum = {-1, -1};
        int fragments;
        int blind, seen;      // chunks with sound and no picture; those before the last picture
        final List<Long> said = new ArrayList<>();
    }

    static int find(ByteBuffer b, int from, int to, String type) {
        for (int i = from; i + 8 <= to; ) {
            int size = b.getInt(i);
            if (new String(new byte[]{b.get(i + 4), b.get(i + 5), b.get(i + 6), b.get(i + 7)}).equals(type)) return i;
            i += Math.max(8, size);
        }
        return -1;
    }

    /** The times a player reads: the fragment's own start and the lengths after it. */
    static void read(ByteBuffer b, Read r, int[] scale) {
        int moof = find(b, 0, b.limit(), "moof");
        if (moof < 0) return;
        r.fragments++;
        int end = moof + b.getInt(moof), before = r.us.get(0).size();
        for (int t = moof + 8; t < end; t += b.getInt(t)) {
            if (b.getInt(t + 4) != 0x74726166) continue;   // traf
            int te = t + b.getInt(t), h = find(b, t + 8, te, "tfhd"), d = find(b, t + 8, te, "tfdt"), u = find(b, t + 8, te, "trun");
            int track = b.getInt(h + 12) - 1;
            long at = b.get(d + 8) == 1 ? b.getLong(d + 12) : b.getInt(d + 12) & 0xFFFFFFFFL;
            int flags = b.getInt(u + 8) & 0xFFFFFF, n = b.getInt(u + 12), p = u + 16 + ((flags & 1) != 0 ? 4 : 0) + ((flags & 4) != 0 ? 4 : 0);
            if (r.sum[track] < 0) r.sum[track] = at;
            for (int i = 0; i < n; i++) {
                long len = b.getInt(p);
                long off = 0;
                p += 4 + ((flags & 0x200) != 0 ? 4 : 0) + ((flags & 0x400) != 0 ? 4 : 0);
                if ((flags & 0x800) != 0) { off = b.getInt(p); p += 4; }
                r.us.get(track).add(Math.round((at + off) * 1e6 / scale[track]));
                r.summed.get(track).add(Math.round((r.sum[track] + off) * 1e6 / scale[track]));
                r.sum[track] += len;
                at += len;
            }
        }
        if (r.us.get(0).size() == before) r.blind++; else r.seen = r.blind;
    }

    /** @param pictures and sounds: when, in microseconds; a key picture every second */
    static Read write(long[] pictures, long[] sounds) throws Exception {
        Read r = new Read();
        List<ByteBuffer> all = new ArrayList<>();
        FragmentedMp4Writer w = new FragmentedMp4Writer(s -> {
            if (s.isInitSegment) return;
            all.add(s.payload);
            r.said.add(s.durationMs);
        }, new MetadataCollector(), AnnexBToAvccConverter.DEFAULT, 2000, true);
        Track v = pictures.length == 0 ? null : w.addTrack(1, new Format.Builder().setSampleMimeType(MimeTypes.VIDEO_MP4V).setWidth(64).setHeight(64)
                .setInitializationData(ImmutableList.of(new byte[]{0, 0, 1, (byte) 0xB0, 1})).build());
        Track a = sounds.length == 0 ? null : w.addTrack(2, new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setSampleRate(48000).setChannelCount(1)
                .setInitializationData(ImmutableList.of(new byte[]{0x11, (byte) 0x88})).build());
        int i = 0, k = 0;
        long key = Long.MIN_VALUE / 2;
        while (i < pictures.length || k < sounds.length) {
            boolean picture = k >= sounds.length || i < pictures.length && pictures[i] <= sounds[k];
            ByteBuffer data = ByteBuffer.wrap(new byte[]{1, 2, 3, 4, 5, 6, 7, 8});
            if (picture) {
                boolean isKey = pictures[i] - key >= 1_000_000;
                if (isKey) key = pictures[i];
                w.writeSampleData(v, data, new BufferInfo(pictures[i++], 8, isKey ? C.BUFFER_FLAG_KEY_FRAME : 0));
            } else w.writeSampleData(a, data, new BufferInfo(sounds[k++], 8, C.BUFFER_FLAG_KEY_FRAME));
        }
        w.close();
        int[] scale = v == null ? new int[]{a.videoUnitTimebase(), 1} : new int[]{v.videoUnitTimebase(), a == null ? 1 : a.videoUnitTimebase()};
        for (ByteBuffer b : all) read(b, r, scale);
        return r;
    }

    /** The furthest any of them is from where it was put, in ms; a picture missing is a second. */
    static double off(long[] put, List<Long> got) {
        if (put.length != got.size()) return 1000;
        double m = 0;
        for (int i = 0; i < put.length; i++) m = Math.max(m, Math.abs(put[i] - got.get(i)) / 1000.0);
        return m;
    }

    static long[] steady(long from, long step, int n) {
        long[] x = new long[n];
        for (int i = 0; i < n; i++) x[i] = from + i * step;
        return x;
    }

    /** A still screen: a picture only when something moves. */
    static long[] still(long from, long to, int seed) {
        Random r = new Random(seed);
        List<Long> x = new ArrayList<>();
        for (long t = from; t < to; ) {
            for (int k = 0, n = 1 + r.nextInt(4); k < n; k++, t += 16_667) x.add(t);
            t += 100_000 + r.nextInt(1_400_000);
        }
        long[] out = new long[x.size()];
        for (int i = 0; i < out.length; i++) out[i] = x.get(i);
        return out;
    }

    static final int[] FAN_MS = {
            0, 224, 498, 1057, 1898, 3231, 3849, 4828, 5432, 6115, 6479, 7448, 7785, 8125, 8504, 9495,
            10261, 11499, 12123, 14240, 14522, 15164, 15637, 16593, 17562, 18238, 19880, 20212, 20998, 21349, 22322, 22966,
            24023, 24485, 25127, 25444, 27131, 28139, 29030, 29492, 30365, 30745, 31230, 32030, 32421, 32825, 33804, 34096,
            34437, 35725, 36005, 36911, 37887, 38916, 39040, 39256, 39950, 41398, 42663, 43295, 43927, 44502};

    public static void main(String[] args) throws Exception {
        long[] film = steady(0, 33_333, 900), sound = steady(0, 21_333, 1400);
        Read r = write(film, sound);
        check(r.fragments > 8 && off(film, r.us.get(0)) < 0.2 && off(sound, r.us.get(1)) < 0.2, "a steady film and its sound stand where they were put (" + off(film, r.us.get(0)) + " and " + off(sound, r.us.get(1)) + " ms off, " + r.fragments + " chunks)");
        double worst = 0, worstSound = 0, added = 0, addedSound = 0;
        boolean order = true;
        int blind = 0;
        for (int s = 0; s < 30; s++) {
            long[] p = still(0, 40_000_000, s);
            Read q = write(p, steady(0, 21_333, 1870));
            worst = Math.max(worst, off(p, q.us.get(0)));
            added = Math.max(added, off(p, q.summed.get(0)));
            addedSound = Math.max(addedSound, off(steady(0, 21_333, 1870), q.summed.get(1)));
            worstSound = Math.max(worstSound, off(steady(0, 21_333, 1870), q.us.get(1)));
            for (int i = 1; i < q.us.get(0).size(); i++) order &= q.us.get(0).get(i) > q.us.get(0).get(i - 1);
        }
        check(worst < 0.2, "thirty takes of a still screen: every picture where it was seen (" + worst + " ms off at most)");
        check(worstSound < 0.2, "and every sound where it was heard (" + worstSound + ")");
        check(added < 1, "for a reader that only adds up the lengths too (" + added + " ms off at most)");
        check(addedSound < 1, "and its sound (" + addedSound + ")");
        check(order, "no picture stands before the one before it");
        // A take of the hover widget's test whose picture times stepped back four times, by up to 2.1 s; Android 11's own reader
        // gave up on it once. These are the times the screen gave its pictures.
        long[] fan = new long[FAN_MS.length];
        for (int i = 0; i < fan.length; i++) fan[i] = FAN_MS[i] * 1000L;
        r = write(fan, steady(0, 21_333, 2090));
        boolean back = false;
        for (int i = 1; i < r.us.get(0).size(); i++) back |= r.us.get(0).get(i) <= r.us.get(0).get(i - 1);
        check(!back && off(fan, r.us.get(0)) < 0.2, "the hover widget's film: its picture times never step back, across chunks either (" + off(fan, r.us.get(0)) + " ms off, " + r.fragments + " chunks)");
        for (int i = 0; i < 12; i++) {
            long[] seldom = new long[14];
            for (int k = 1; k < seldom.length; k++) seldom[k] = seldom[k - 1] + 300_000 + (k * 1_734_567L + i * 904_729L) % 5_000_000;
            blind += write(seldom, steady(0, 21_333, (int) (seldom[13] / 21_333) + 30)).seen;
        }
        check(blind == 0, "no chunk without a picture: Android's own reader takes one for the end of the film (" + blind + ")");
        long[] few = {0, 1_000_000, 60_000_000};
        r = write(few, steady(0, 21_333, 2900));
        check(r.fragments >= 6 && off(few, r.us.get(0)) < 0.2, "but the sound does not wait a minute for one (" + r.fragments + " chunks)");
        long[] late = steady(640_000, 21_333, 900);
        r = write(film, late);
        check(off(late, r.us.get(1)) < 0.2, "sound that begins 0.64 s after the picture stays there (" + off(late, r.us.get(1)) + " ms off)");
        r = write(steady(300_000, 33_333, 600), sound);
        check(off(steady(300_000, 33_333, 600), r.us.get(0)) < 0.2, "a picture that begins later does too");
        Random j = new Random(3);
        long[] shaky = steady(0, 33_333, 1800);
        for (int i = 1; i < shaky.length; i++) shaky[i] += j.nextInt(12_000) - 6_000;
        r = write(shaky, steady(0, 21_333, 2800));
        check(off(shaky, r.us.get(0)) < 0.2, "a camera whose pictures come a little unevenly (" + off(shaky, r.us.get(0)) + " ms off)");
        check(off(shaky, r.summed.get(0)) < 1, "and added up (" + off(shaky, r.summed.get(0)) + ")");
        long[] uneven = steady(0, 21_333, 2800);
        for (int i = 1; i < uneven.length; i++) uneven[i] += j.nextInt(4_000) - 2_000;
        r = write(still(0, 59_000_000, 7), uneven);
        check(off(uneven, r.summed.get(1)) < 1 && off(uneven, r.us.get(1)) < 0.2, "sound with uneven times, added up (" + off(uneven, r.summed.get(1)) + ")");
        long hours = 7_200_000_000L;
        r = write(steady(hours, 33_333, 900), steady(hours, 21_333, 1400));
        check(off(steady(hours, 33_333, 900), r.us.get(0)) < 0.2 && off(steady(hours, 21_333, 1400), r.us.get(1)) < 0.2, "two hours into a lecture as well");
        r = write(film, new long[0]);
        check(off(film, r.us.get(0)) < 0.2, "a film without sound");
        r = write(new long[0], sound);
        check(off(sound, r.us.get(0)) < 0.2, "sound without a film");
        long most = 0, sum = 0;
        for (long d : write(film, sound).said) { most = Math.max(most, d); sum += d; }
        check(most < 3_200, "a chunk says how long it is (" + most + " ms at most)");
        System.out.println("FragmentTimesTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
