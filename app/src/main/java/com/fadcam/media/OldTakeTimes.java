package com.fadcam.media;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * Screen recordings made before 2026-12-24 (AUD-old): our film writer guessed how long the last picture of each piece of the
 * film stood, so on a still screen pictures stand up to a second and a half from where they were seen. The guess is known (the
 * length of the picture before), and the next piece begins where the guess ended, so the true times can be worked out again.
 * A film counts as one of those only if that writer, given the times worked out here, would have written every number in it.
 *
 * <p>How late such a film's sound is cannot be known. Plain Java.</p>
 */
public final class OldTakeTimes {
    private OldTakeTimes() { }

    /** What is wrong with a film: how far its worst picture stands from its true place, and how many are more than 40 ms off. */
    public static final class Found {
        public final long worstMs;
        public final int moved, pictures;

        Found(long worstMs, int moved, int pictures) {
            this.worstMs = worstMs;
            this.moved = moved;
            this.pictures = pictures;
        }
    }

    private static final class Piece {
        long tfdtAt, start;
        boolean longTime;
        int count, step, lengthsAt;      // where the first length stands in the box, and how far to the next
        long trunAt;
        long[] lengths;
    }

    private static final class Film {
        int track, perSecond;
        final List<Piece> pieces = new ArrayList<>();
        long[][] times;     // the true ones, in ticks
    }

    /** Null when nothing is wrong with it, or it is not one of ours. */
    public static Found look(File f) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            return look(r.getChannel());
        }
    }

    /** The same for a film that is not a file of ours: Android hands it over open, and may not let its path be opened again. */
    public static Found look(FileChannel r) throws IOException {
        Film film = read(r);
        return film == null ? null : found(film);
    }

    private static Found found(Film film) {
        long worst = 0;
        int moved = 0, n = 0;
        for (int k = 0; k < film.pieces.size(); k++) {
            long at = film.pieces.get(k).start;
            for (int i = 0; i < film.times[k].length; i++, n++) {
                long off = Math.abs(film.times[k][i] - at) * 1000 / film.perSecond;
                worst = Math.max(worst, off);
                if (off > 40) moved++;
                at += film.pieces.get(k).lengths[i];
            }
        }
        return new Found(worst, moved, n);
    }

    /** Puts every picture of {@code copy} where it was seen. The file keeps its size; only numbers in it change. */
    public static boolean repair(File copy) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(copy, "rw")) {
            Film film = read(r.getChannel());
            if (film == null) return false;
            for (int k = 0; k < film.pieces.size(); k++) {
                Piece p = film.pieces.get(k);
                long[] t = film.times[k];
                r.seek(p.tfdtAt);
                if (p.longTime) r.writeLong(t[0]); else r.writeInt((int) t[0]);
                for (int i = 0; i < t.length; i++) {
                    long next = i + 1 < t.length ? t[i + 1] : k + 1 < film.times.length ? film.times[k + 1][0] : t[i] + p.lengths[i];
                    r.seek(p.trunAt + p.lengthsAt + (long) i * p.step);
                    r.writeInt((int) Math.max(1, next - t[i]));
                }
            }
            return true;
        }
    }

    // ── reading ──

    private static boolean fill(FileChannel r, byte[] into, int n, long at) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(into, 0, n);
        while (b.hasRemaining()) {
            int got = r.read(b, at + b.position());
            if (got <= 0) return false;
        }
        return true;
    }

    /** Our header is a few hundred bytes and a piece's a few thousand; other people's may be as long as their films. */
    private static final int MOST = 4 << 20;

    private static Film whole(FileChannel r) throws IOException {
        long size = r.size();
        Film film = null;
        byte[] head = new byte[16];
        for (long at = 0; at + 8 <= size; ) {
            if (!fill(r, head, 8, at)) break;
            ByteBuffer b = ByteBuffer.wrap(head);
            long n = b.getInt(0) & 0xFFFFFFFFL;
            int kind = b.getInt(4);
            if (n == 1) { if (!fill(r, head, 16, at)) break; n = b.getLong(8); }
            if (n == 0) n = size - at;
            if (n < 8 || at + n > size) break;       // cut off by a crash: what is whole is read
            if (kind == MOOV || kind == MOOF) {
                if (n > MOST) return null;
                byte[] box = new byte[(int) n];
                if (!fill(r, box, box.length, at)) break;
                if (kind == MOOV) film = pictures(ByteBuffer.wrap(box));
                else if (film == null) return null;
                else if (!piece(film, ByteBuffer.wrap(box), at)) return null;
            }
            at += n;
        }
        if (film == null || film.pieces.size() < 2) return null;
        work(film);
        return written(film) ? film : null;
    }

    private static Film read(FileChannel r) throws IOException {
        try {
            return whole(r);
        } catch (IndexOutOfBoundsException | NegativeArraySizeException e) {
            return null;        // a file in a bad way, and none of our making
        }
    }

    private static final int MOOV = 0x6d6f6f76, MOOF = 0x6d6f6f66, TRAK = 0x7472616b, TKHD = 0x746b6864, MDIA = 0x6d646961, MDHD = 0x6d646864,
            HDLR = 0x68646c72, VIDE = 0x76696465, TRAF = 0x74726166, TFHD = 0x74666864, TFDT = 0x74666474, TRUN = 0x7472756e;

    private static int in(ByteBuffer b, int from, int to, int kind, int after) {
        for (int i = from; i + 8 <= to; ) {
            int n = b.getInt(i);
            if (n < 8 || i + n > to) return -1;
            if (i > after && b.getInt(i + 4) == kind) return i;
            i += n;
        }
        return -1;
    }

    private static Film pictures(ByteBuffer b) {
        for (int t = in(b, 8, b.limit(), TRAK, -1); t >= 0; t = in(b, 8, b.limit(), TRAK, t)) {
            int end = t + b.getInt(t), id = in(b, t + 8, end, TKHD, -1), m = in(b, t + 8, end, MDIA, -1);
            if (id < 0 || m < 0) continue;
            int me = m + b.getInt(m), time = in(b, m + 8, me, MDHD, -1), what = in(b, m + 8, me, HDLR, -1);
            if (time < 0 || what < 0 || b.getInt(what + 16) != VIDE) continue;
            Film f = new Film();
            f.track = b.getInt(id + (b.get(id + 8) == 1 ? 28 : 20));
            f.perSecond = b.getInt(time + (b.get(time + 8) == 1 ? 28 : 20));
            return f.perSecond > 0 ? f : null;
        }
        return null;
    }

    /** False when it is laid out as our writer never did. */
    private static boolean piece(Film film, ByteBuffer b, long at) {
        for (int t = in(b, 8, b.limit(), TRAF, -1); t >= 0; t = in(b, 8, b.limit(), TRAF, t)) {
            int end = t + b.getInt(t), h = in(b, t + 8, end, TFHD, -1), d = in(b, t + 8, end, TFDT, -1), u = in(b, t + 8, end, TRUN, -1);
            if (h < 0 || d < 0 || u < 0) return false;
            if (b.getInt(h + 12) != film.track) continue;
            int flags = b.getInt(u + 8) & 0xFFFFFF;
            if ((flags & 0x100) == 0 || (flags & 0x800) != 0 || in(b, t + 8, end, TRUN, u) >= 0) return false;
            Piece p = new Piece();
            p.longTime = b.get(d + 8) == 1;
            p.tfdtAt = at + d + 12;
            p.start = p.longTime ? b.getLong(d + 12) : b.getInt(d + 12) & 0xFFFFFFFFL;
            p.count = b.getInt(u + 12);
            p.trunAt = at + u;
            p.lengthsAt = 16 + ((flags & 1) != 0 ? 4 : 0) + ((flags & 4) != 0 ? 4 : 0);
            p.step = 4 * Integer.bitCount(flags & 0xF00);
            if (p.count <= 0 || u + p.lengthsAt + (long) p.count * p.step > end) return false;
            p.lengths = new long[p.count];
            for (int i = 0; i < p.count; i++) p.lengths[i] = b.getInt(u + p.lengthsAt + i * p.step) & 0xFFFFFFFFL;
            film.pieces.add(p);
            return true;
        }
        return true;    // a piece with sound only
    }

    // ── working it out ──

    /** The next piece begins at its last picture plus the length of the one before that. */
    private static void work(Film film) {
        int n = film.pieces.size();
        film.times = new long[n][];
        long done = 0, before = -1;     // how many pictures there are up to here, and the last one's time
        for (int k = 0; k < n; k++) {
            Piece p = film.pieces.get(k);
            long[] t = new long[p.count];
            for (int i = 1; i < p.count; i++) t[i] = t[i - 1] + p.lengths[i - 1];
            long whole = t[p.count - 1], last;
            if (k + 1 < n) {
                long next = film.pieces.get(k + 1).start;
                if (done + p.count < 3) last = next;       // with two pictures it had nothing to guess from, and put nothing
                else if (p.count > 1) last = next - (t[p.count - 1] - t[p.count - 2]);
                else last = (next + before) / 2;
            } else last = Math.max(p.start, before + 1) + whole;      // nothing follows the last piece: it stays where it was put
            for (int i = 0; i < p.count; i++) t[i] += last - whole;
            film.times[k] = t;
            done += p.count;
            before = last;
        }
    }

    /** Whether the old writer would have written exactly this film for these times. */
    private static boolean written(Film film) {
        long before = -1, earlier = -1, done = 0;
        for (int k = 0; k < film.pieces.size(); k++) {
            Piece p = film.pieces.get(k);
            long[] t = film.times[k];
            long begins = k == 0 ? 0 : done < 3 ? before : 2 * before - earlier;
            if (Math.abs(p.start - begins) > 2 || k == 0 && Math.abs(t[0]) > 2) return false;
            // the last length of a piece is the one before it, and that is the guess
            if (Math.abs(p.lengths[p.count - 1] - (p.count > 2 ? p.lengths[p.count - 2] : 0)) > 1) return false;
            done += p.count;
            for (long x : t) {
                if (x <= before) return false;
                earlier = before;
                before = x;
            }
        }
        return true;
    }
}
