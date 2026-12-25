package com.fadcam.ui.faditor.util;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.Arrays;

/**
 * An MP3 that can be cut to the moment. An MP3 has no list of where each moment is. With one bitrate all through that is no
 * matter: it is worked out. With a bitrate that changes, players guess: from 100 rough marks in its head, or, without those,
 * as if the first bitrate held all through. Then a cut lands beside where it was made, and the stated length can be far off,
 * so the end of a talk is out of reach (W1-P014, 12-25). Such a song is brought in as an M4A holding the very same sound,
 * piece by piece, with an exact list. Nothing is encoded again.
 *
 * <p>Pure: streams and files, no phone needed.</p>
 */
public final class ExactMp3 {

    public interface Source { @NonNull InputStream open() throws IOException; }

    /** Layer III in kbit/s: MPEG 1, then MPEG 2 and 2.5. */
    private static final int[][] KBITS = {
            {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320},
            {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160}};
    private static final int[] RATES = {44100, 48000, 32000};
    /** About a second of sound in each run of the list; a phone adds up a run's sizes for every piece it reads. */
    private static final int RUN = 38;

    private ExactMp3() {}

    /** Whether this is an MP3 whose moments, or whose length, can only be guessed. */
    public static boolean needed(@NonNull Source from) throws IOException {
        try (Walk w = new Walk(from.open())) {
            boolean varies = false;
            int kbits = -1;
            while (w.next()) {
                if (w.odd) return false;
                varies |= kbits >= 0 && kbits != w.kbits;
                kbits = w.kbits;
                // the head's own count is the length players believe; a second song behind the first is not in it
                if (varies && w.frames > 40) return true;
            }
            return varies || w.stated > 0 && w.frames > w.stated + 40;
        }
    }

    /** Writes the sound into {@code to}, an M4A. Its length in ms; 0, and no file, when it is not an MP3 of one kind all through. */
    public static long write(@NonNull Source from, @NonNull File to) throws IOException {
        boolean whole = false;
        try (Walk w = new Walk(from.open()); RandomAccessFile out = new RandomAccessFile(to, "rw")) {
            out.setLength(0);
            out.write(box("ftyp", bytes("M4A "), n4(0), bytes("M4A "), bytes("isom")));
            long mdat = out.getFilePointer(), at = mdat + 8;
            out.write(box("mdat"));
            int[] sizes = new int[8192];
            long[] runs = new long[1024];
            int n = 0;
            byte[] hold = new byte[1 << 16];
            int held = 0;
            while (w.next()) {
                if (w.odd) return 0;
                if (n % RUN == 0) {
                    if (n / RUN == runs.length) runs = Arrays.copyOf(runs, runs.length * 2);
                    runs[n / RUN] = at;
                }
                if (n == sizes.length) sizes = Arrays.copyOf(sizes, n * 2);
                sizes[n++] = w.size;
                if (held + w.size > hold.length) { out.write(hold, 0, held); held = 0; }
                System.arraycopy(w.buf, w.at, hold, held, w.size);
                held += w.size;
                at += w.size;
            }
            if (n == 0 || at - mdat > 0xffffffffL) return 0;
            out.write(hold, 0, held);
            out.write(moov(w, sizes, runs, n));
            out.seek(mdat);
            out.writeInt((int) (at - mdat));
            if (out.length() < at) throw new IOException("the copy came out short");
            whole = true;
            return (long) n * w.samples * 1000 / w.rate;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            if (!whole) to.delete();
        }
    }

    /** From one piece of sound to the next. */
    private static final class Walk implements Closeable {
        private final InputStream in;
        byte[] buf = new byte[1 << 16];
        private int end;
        /** The piece: where in {@link #buf}, how long, at what bitrate. */
        int at, size, kbits;
        /** Of the whole song, from its first piece. */
        int rate, channels, samples;
        /** Pieces so far, and how many the song's head says there are (0 = it does not say). */
        long frames, stated;
        /** Another rate from here on: no one list can hold it. */
        boolean odd;
        private boolean gone;

        Walk(InputStream in) { this.in = in; }

        boolean next() throws IOException {
            at += size;
            size = 0;
            while (true) {
                if (!room(4)) return false;
                if (buf[at] == 'I' && buf[at + 1] == 'D' && buf[at + 2] == '3' && room(10)) {   // a title, a cover; also of a song joined on
                    skip(10 + ((buf[at + 6] & 0x7f) << 21 | (buf[at + 7] & 0x7f) << 14 | (buf[at + 8] & 0x7f) << 7 | buf[at + 9] & 0x7f)
                            + ((buf[at + 5] & 0x10) != 0 ? 10 : 0));
                    continue;
                }
                int len = length(at);
                boolean real = len > 0 && room(len)
                        && (!room(len + 4) || length(at + len) > 0 || !gone && frames > 0 || tag(at + len));
                gone = !real;
                if (!real) { at++; continue; }
                size = len;
                read(at);
                if (frames == 0 && stated == 0 && head(at, len)) { at += len; size = 0; continue; }
                frames++;
                return true;
            }
        }

        /** What follows the last piece in many files. */
        private boolean tag(int p) {
            return buf[p] == 'T' && buf[p + 1] == 'A' && buf[p + 2] == 'G' || buf[p] == 'A' && buf[p + 1] == 'P' && buf[p + 2] == 'E'
                    || buf[p] == 'I' && buf[p + 1] == 'D' && buf[p + 2] == '3';
        }

        /** The length of the piece that starts here; 0 when none does. */
        private int length(int p) {
            int a = buf[p] & 0xff, b = buf[p + 1] & 0xff, c = buf[p + 2] & 0xff;
            int version = b >> 3 & 3, k = c >> 4, r = c >> 2 & 3;
            if (a != 0xff || (b & 0xe0) != 0xe0 || version == 1 || (b >> 1 & 3) != 1 || k == 0 || k == 15 || r == 3) return 0;
            int hz = RATES[r] >> (version == 3 ? 0 : version == 2 ? 1 : 2);
            return (version == 3 ? 144_000 : 72_000) * KBITS[version == 3 ? 0 : 1][k] / hz + (c >> 1 & 1);
        }

        private void read(int p) {
            int version = buf[p + 1] >> 3 & 3, r = buf[p + 2] >> 2 & 3;
            int hz = RATES[r] >> (version == 3 ? 0 : version == 2 ? 1 : 2);
            kbits = KBITS[version == 3 ? 0 : 1][buf[p + 2] >> 4 & 15];
            if (rate == 0) {
                rate = hz;
                samples = version == 3 ? 1152 : 576;
                channels = (buf[p + 3] >> 6 & 3) == 3 ? 1 : 2;
            }
            odd |= hz != rate;
        }

        /** The first piece of many songs holds no sound but says how long the song is. */
        private boolean head(int p, int len) {
            int side = p + 4 + (samples == 1152 ? channels == 1 ? 17 : 32 : channels == 1 ? 9 : 17);
            if (len > side - p + 12 && (is(side, "Xing") || is(side, "Info"))) {
                stated = (buf[side + 7] & 1) != 0 ? n4(side + 8) : -1;
                return true;
            }
            if (len > 54 && is(p + 36, "VBRI")) {
                stated = n4(p + 50);
                return true;
            }
            return false;
        }

        private boolean is(int p, String s) {
            for (int i = 0; i < 4; i++) if (buf[p + i] != s.charAt(i)) return false;
            return true;
        }

        private long n4(int p) {
            return (buf[p] & 0xffL) << 24 | (buf[p + 1] & 0xff) << 16 | (buf[p + 2] & 0xff) << 8 | buf[p + 3] & 0xff;
        }

        /** True when that many bytes from {@link #at} on are there. */
        private boolean room(int n) throws IOException {
            if (end - at >= n) return true;
            System.arraycopy(buf, at, buf, 0, end - at);
            end -= at;
            at = 0;
            while (end < n) {
                int got = in.read(buf, end, buf.length - end);
                if (got < 0) return false;
                end += got;
            }
            return true;
        }

        private void skip(int n) throws IOException {
            int here = Math.min(n, end - at);
            at += here;
            for (long left = n - here; left > 0; ) {
                at = end = 0;
                int got = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (got < 0) return;
                left -= got;
            }
        }

        @Override public void close() throws IOException { in.close(); }
    }

    // ── the list ─────────────────────────────────────────────────────────────────────────────────────────────────

    private static byte[] moov(Walk w, int[] sizes, long[] runs, int n) throws IOException {
        long units = (long) n * w.samples, ms = units * 1000 / w.rate;
        byte[] matrix = join(n4(0x10000), new byte[12], n4(0x10000), new byte[12], n4(0x40000000));
        long total = 0;
        int most = 0;
        for (int i = 0; i < n; i++) { total += sizes[i]; most = Math.max(most, sizes[i]); }
        int bits = (int) Math.min(Integer.MAX_VALUE, total * 8 * w.rate / units);
        byte[] esds = box("esds", n4(0), new byte[]{3, 21, 0, 0, 0}, new byte[]{4, 13, 0x6b, 0x15}, new byte[]{0, (byte) (most >> 8), (byte) most},
                n4(Math.max(bits, 320_000)), n4(bits), new byte[]{6, 1, 2});
        byte[] mp4a = box("mp4a", new byte[]{0, 0, 0, 0, 0, 0, 0, 1}, new byte[8], new byte[]{0, (byte) w.channels, 0, 16}, n4(0),
                n4((long) w.rate << 16), esds);
        int whole = n / RUN, rest = n % RUN, chunks = whole + (rest > 0 ? 1 : 0);
        ByteArrayOutputStream size = new ByteArrayOutputStream(n * 4), place = new ByteArrayOutputStream(chunks * 8);
        DataOutputStream s = new DataOutputStream(size), p = new DataOutputStream(place);
        for (int i = 0; i < n; i++) s.writeInt(sizes[i]);
        for (int i = 0; i < chunks; i++) p.writeLong(runs[i]);
        byte[] runLengths = whole > 0 && rest > 0 ? join(n4(2), n4(1), n4(RUN), n4(1), n4(whole + 1), n4(rest), n4(1))
                : join(n4(1), n4(1), n4(whole > 0 ? RUN : rest), n4(1));
        byte[] stbl = box("stbl",
                box("stsd", n4(0), n4(1), mp4a),
                box("stts", n4(0), n4(1), n4(n), n4(w.samples)),
                box("stsc", n4(0), runLengths),
                box("stsz", n4(0), n4(0), n4(n), size.toByteArray()),
                box("co64", n4(0), n4(chunks), place.toByteArray()));
        byte[] minf = box("minf", box("smhd", n4(0), n4(0)), box("dinf", box("dref", n4(0), n4(1), box("url ", n4(1)))), stbl);
        byte[] mdia = box("mdia",
                box("mdhd", n4(0x01000000), new byte[16], n4(w.rate), n8(units), new byte[]{0x55, (byte) 0xc4, 0, 0}),
                box("hdlr", n4(0), n4(0), bytes("soun"), new byte[12], bytes("Sound"), new byte[1]), minf);
        byte[] tkhd = box("tkhd", n4(0x01000003), new byte[16], n4(1), n4(0), n8(ms), new byte[8], new byte[]{0, 0, 0, 0, 1, 0, 0, 0}, matrix, new byte[8]);
        byte[] mvhd = box("mvhd", n4(0x01000000), new byte[16], n4(1000), n8(ms), n4(0x10000), new byte[]{1, 0}, new byte[10], matrix, new byte[24], n4(2));
        return box("moov", mvhd, box("trak", tkhd, mdia));
    }

    private static byte[] box(String name, byte[]... in) {
        byte[] body = join(in);
        return join(n4(body.length + 8), bytes(name), body);
    }

    private static byte[] join(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        byte[] out = new byte[n];
        n = 0;
        for (byte[] p : parts) { System.arraycopy(p, 0, out, n, p.length); n += p.length; }
        return out;
    }

    private static byte[] bytes(String s) { return s.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1); }

    private static byte[] n4(long v) { return new byte[]{(byte) (v >> 24), (byte) (v >> 16), (byte) (v >> 8), (byte) v}; }

    private static byte[] n8(long v) { return join(n4(v >> 32), n4(v)); }
}
