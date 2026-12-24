package com.fadcam.ui.faditor.waveform;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.channels.FileChannel;

/**
 * 16-bit little-endian samples in a file of any length, read by index without loading them: the file is mapped a piece at
 * a time and the two pieces last used are kept (a reader standing on a border needs both). Mapping it whole ran out of
 * room in a 32-bit process, so songs over 101 minutes were refused and their looks stood still (12-24). No file stays open.
 * Plain Java, any thread.
 */
final class MappedShorts {
    /** Samples in a piece: 64 MB, 25 minutes at 22050 Hz. */
    static final int PIECE = 1 << 25;

    private static final class Piece {
        final int at;
        final ShortBuffer samples;

        Piece(int at, ShortBuffer samples) {
            this.at = at;
            this.samples = samples;
        }
    }

    private final File file;
    private final int from;
    final int count;
    private volatile Piece last, before;

    /** The samples of {@code file} after its first {@code from} bytes. Throws when the first piece cannot be read. */
    MappedShorts(File file, int from) throws IOException {
        this.file = file;
        this.from = from;
        count = (int) Math.min(Integer.MAX_VALUE, Math.max(0, file.length() - from) / 2);
        if (count > 0) last = map(0);
    }

    /** The sample at {@code i}, which must be inside; 0 when the file has gone since. */
    short get(int i) {
        int at = i / PIECE;
        Piece p = last;
        if (p.at != at) {
            Piece q = before;
            if (q == null || q.at != at) {
                try {
                    q = map(at);
                } catch (IOException | RuntimeException e) {
                    return 0;
                }
            }
            before = p;
            last = p = q;
        }
        return p.samples.get(i - at * PIECE);
    }

    private Piece map(int at) throws IOException {
        long start = (long) at * PIECE;
        try (RandomAccessFile f = new RandomAccessFile(file, "r"); FileChannel ch = f.getChannel()) {
            ByteBuffer b = ch.map(FileChannel.MapMode.READ_ONLY, from + start * 2, Math.min(PIECE, count - start) * 2);
            return new Piece(at, b.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer());
        }
    }
}
