package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.EOFException;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * Presentation times of every sample in a progressive MP4's SOUND track, straight from its
 * sample table (mdhd timescale, stts durations, edts/elst start) - no sample data is read.
 *
 * <p>Why not MediaExtractor: its {@code advance()} reads each sample's bytes, so walking the
 * 48-min lecture's 129,380 audio frames took 18 s on the Note 20 (2026-09-25). The table holds
 * the same times in a few hundred KB. Returns null for anything it does not fully understand
 * (fragmented files, no sound track), and the caller falls back to MediaExtractor.</p>
 */
final class Mp4AudioTimes {

    private Mp4AudioTimes() { }

    /** Sample times in microseconds, ascending; null when not a plain MP4 with a sound track. */
    @Nullable
    static long[] read(@NonNull java.io.File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            return read(in.getChannel());
        } catch (IOException ignored) {
            return null;
        }
    }

    /** The same of a film that is open: a picked one has no path. */
    @Nullable
    static long[] read(@NonNull FileChannel film) {
        At f = new At(film);
        try {
            long[] moov = find(f, 0, film.size(), "moov");
            if (moov == null) return null;
            long pos = moov[0];
            while (pos + 8 <= moov[1]) {
                long[] box = header(f, pos, moov[1]);
                if (box == null) return null;
                if ("trak".equals(type(f, pos))) {
                    long[] times = soundTrack(f, box[0], box[1], movieScale(f, moov));
                    if (times != null) return times;
                }
                pos = box[1];
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return null;
    }

    /** What the lengths in an edit list are counted in, a second; 0 when the film does not say. */
    private static long movieScale(At f, long[] moov) throws IOException {
        long[] mvhd = find(f, moov[0], moov[1], "mvhd");
        if (mvhd == null) return 0;
        f.seek(mvhd[0]);
        int version = f.readUnsignedByte();
        f.seek(mvhd[0] + (version == 1 ? 20 : 12));
        return f.readInt() & 0xFFFFFFFFL;
    }

    @Nullable
    private static long[] soundTrack(At f, long start, long end, long movieScale) throws IOException {
        long[] mdia = find(f, start, end, "mdia");
        if (mdia == null) return null;
        long[] hdlr = find(f, mdia[0], mdia[1], "hdlr");
        if (hdlr == null) return null;
        f.seek(hdlr[0] + 8);   // version/flags, pre_defined
        byte[] h = new byte[4];
        f.readFully(h);
        if (!"soun".equals(new String(h, java.nio.charset.StandardCharsets.US_ASCII))) return null;

        long[] mdhd = find(f, mdia[0], mdia[1], "mdhd");
        if (mdhd == null) return null;
        f.seek(mdhd[0]);
        int version = f.readUnsignedByte();
        f.seek(mdhd[0] + (version == 1 ? 20 : 12));
        long timescale = f.readInt() & 0xFFFFFFFFL;
        if (timescale <= 0) return null;

        // Edit list: the media time presentation starts at (AAC priming, typically), and before it, as "empty" entries, how much
        // later than the film the sound begins. Left out until 2027-01-01: every such film's times were that much too early.
        long mediaStart = 0, empty = 0;
        long[] edts = find(f, start, end, "edts");
        long[] elst = edts == null ? null : find(f, edts[0], edts[1], "elst");
        if (elst != null) {
            f.seek(elst[0]);
            int ev = f.readUnsignedByte();
            f.seek(elst[0] + 4);
            long entries = f.readInt() & 0xFFFFFFFFL;
            for (long i = 0; i < entries; i++) {
                long mediaTime, length;
                if (ev == 1) {
                    length = f.readLong();
                    mediaTime = f.readLong();
                } else {
                    length = f.readInt() & 0xFFFFFFFFL;
                    mediaTime = f.readInt();      // signed: -1 = empty edit
                }
                if (mediaTime == -1) empty += length;
                f.readInt();                      // media rate
                if (mediaTime >= 0) {
                    mediaStart = mediaTime;
                    break;
                }
            }
        }

        long[] minf = find(f, mdia[0], mdia[1], "minf");
        long[] stbl = minf == null ? null : find(f, minf[0], minf[1], "stbl");
        long[] stts = stbl == null ? null : find(f, stbl[0], stbl[1], "stts");
        if (stts == null) return null;
        f.seek(stts[0] + 4);
        long entries = f.readInt() & 0xFFFFFFFFL;
        if (entries <= 0 || entries * 8 > stts[1] - stts[0]) return null;
        byte[] table = new byte[(int) (entries * 8)];
        f.readFully(table);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(table);
        long total = 0;
        for (long i = 0; i < entries; i++) {
            total += b.getInt(8 * (int) i) & 0xFFFFFFFFL;
        }
        if (total <= 0 || total > 50_000_000L) return null;
        long late = empty <= 0 || movieScale <= 0 ? 0 : empty * 1_000_000L / movieScale;
        long[] out = new long[(int) total];
        long t = 0;
        int n = 0;
        for (int i = 0; i < entries; i++) {
            long count = b.getInt(8 * i) & 0xFFFFFFFFL;
            long delta = b.getInt(8 * i + 4) & 0xFFFFFFFFL;
            for (long k = 0; k < count; k++) {
                out[n++] = late + (t - mediaStart) * 1_000_000L / timescale;
                t += delta;
            }
        }
        return out;
    }

    /** Payload [start, end) of the first child box of {@code want} in [from, to). */
    @Nullable
    private static long[] find(At f, long from, long to, String want)
            throws IOException {
        long pos = from;
        while (pos + 8 <= to) {
            long[] box = header(f, pos, to);
            if (box == null) return null;
            if (want.equals(type(f, pos))) return box;
            pos = box[1];
        }
        return null;
    }

    /** {payload start, box end} of the box at {@code pos}. */
    @Nullable
    private static long[] header(At f, long pos, long limit) throws IOException {
        f.seek(pos);
        long size = f.readInt() & 0xFFFFFFFFL;
        long payload = pos + 8;
        if (size == 1) {
            f.seek(pos + 8);
            size = f.readLong();
            payload = pos + 16;
        } else if (size == 0) {
            size = limit - pos;
        }
        if (size < payload - pos || pos + size > limit) return null;
        return new long[]{payload, pos + size};
    }

    private static String type(At f, long pos) throws IOException {
        f.seek(pos + 4);
        byte[] t = new byte[4];
        f.readFully(t);
        return new String(t, java.nio.charset.StandardCharsets.US_ASCII);
    }

    /** A place in the film, and what stands there. */
    private static final class At {
        private final FileChannel film;
        private long pos;

        At(FileChannel film) { this.film = film; }

        void seek(long to) { pos = to; }

        void readFully(byte[] to) throws IOException {
            ByteBuffer b = ByteBuffer.wrap(to);
            while (b.hasRemaining()) {
                int n = film.read(b, pos);
                if (n < 0) throw new EOFException();
                pos += n;
            }
        }

        private ByteBuffer next(int bytes) throws IOException {
            byte[] b = new byte[bytes];
            readFully(b);
            return ByteBuffer.wrap(b);
        }

        int readUnsignedByte() throws IOException { return next(1).get() & 0xFF; }

        int readInt() throws IOException { return next(4).getInt(); }

        long readLong() throws IOException { return next(8).getLong(); }
    }
}
