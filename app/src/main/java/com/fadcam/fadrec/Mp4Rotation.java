package com.fadcam.fadrec;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * Writes the rotation tag of a finished MP4's picture track in place (the 3x3 matrix in its track header), the same
 * tag Android's own muxer writes for setOrientationHint. Used when a screen recording turned out to be sideways for
 * most of its length ({@link TurnedScreen}). Pure Java (it runs in the JVM harness); only the 36 matrix bytes change.
 */
public final class Mp4Rotation {
    private Mp4Rotation() {}

    /** The track-header matrix for a turn of 0, 90, 180 or 270 degrees clockwise (16.16 and 2.30 fixed point). */
    public static int[] matrix(int degrees) {
        int one = 0x10000, w = 0x40000000;
        switch (((degrees % 360) + 360) % 360) {
            case 90: return new int[] {0, one, 0, -one, 0, 0, 0, 0, w};
            case 180: return new int[] {-one, 0, 0, 0, -one, 0, 0, 0, w};
            case 270: return new int[] {0, -one, 0, one, 0, 0, 0, 0, w};
            default: return new int[] {one, 0, 0, 0, one, 0, 0, 0, w};
        }
    }

    /**
     * Sets the rotation of every picture track ('vide' handler) in the file.
     * @return how many track headers were written (0: no picture track or not an MP4 this understands; nothing written)
     */
    public static int setRotation(FileChannel ch, int degrees) throws IOException {
        return setRotation(ch, ch, degrees);
    }

    /**
     * The same, reading through one channel and writing through another (a file descriptor gives a read-only and a
     * write-only channel, one from each stream).
     */
    public static int setRotation(FileChannel ch, FileChannel out, int degrees) throws IOException {
        long size = ch.size();
        long[] moov = find(ch, 0, size, "moov");
        if (moov == null) return 0;
        int written = 0;
        long pos = moov[0];
        while (pos + 8 <= moov[1]) {
            long[] box = header(ch, pos, moov[1]);
            if (box == null) break;
            if ("trak".equals(type(ch, pos))) {
                if (isPicture(ch, box[0], box[1])) {
                    long[] tkhd = find(ch, box[0], box[1], "tkhd");
                    if (tkhd != null && writeMatrix(ch, out, tkhd[0], tkhd[1], degrees)) written++;
                }
            }
            pos = box[1];
        }
        return written;
    }

    /** Reads the rotation of the first picture track: 0, 90, 180, 270, or -1 when there is none or it is not a turn. */
    public static int rotation(FileChannel ch) throws IOException {
        long[] moov = find(ch, 0, ch.size(), "moov");
        if (moov == null) return -1;
        long pos = moov[0];
        while (pos + 8 <= moov[1]) {
            long[] box = header(ch, pos, moov[1]);
            if (box == null) break;
            if ("trak".equals(type(ch, pos)) && isPicture(ch, box[0], box[1])) {
                long[] tkhd = find(ch, box[0], box[1], "tkhd");
                if (tkhd == null) return -1;
                ByteBuffer b = read(ch, matrixAt(ch, tkhd[0]), 36);
                int a = b.getInt(0), bb = b.getInt(4);
                if (a == 0x10000 && bb == 0) return 0;
                if (a == 0 && bb == 0x10000) return 90;
                if (a == -0x10000 && bb == 0) return 180;
                if (a == 0 && bb == -0x10000) return 270;
                return -1;
            }
            pos = box[1];
        }
        return -1;
    }

    private static boolean isPicture(FileChannel ch, long from, long to) throws IOException {
        long[] mdia = find(ch, from, to, "mdia");
        if (mdia == null) return false;
        long[] hdlr = find(ch, mdia[0], mdia[1], "hdlr");
        if (hdlr == null || hdlr[1] - hdlr[0] < 12) return false;
        ByteBuffer b = read(ch, hdlr[0] + 8, 4);   // version/flags(4), pre_defined(4), handler type(4)
        return b.get(0) == 'v' && b.get(1) == 'i' && b.get(2) == 'd' && b.get(3) == 'e';
    }

    private static long matrixAt(FileChannel ch, long body) throws IOException {
        int version = read(ch, body, 1).get(0);
        // v0: version/flags 4, creation 4, modification 4, track id 4, reserved 4, duration 4, then 16 more bytes
        // (reserved 8, layer 2, group 2, volume 2, reserved 2); v1 has 8-byte times and duration.
        return body + (version == 1 ? 52 : 40);
    }

    private static boolean writeMatrix(FileChannel ch, FileChannel out, long body, long end, int degrees)
            throws IOException {
        long at = matrixAt(ch, body);
        if (at + 36 > end) return false;
        ByteBuffer b = ByteBuffer.allocate(36);
        for (int v : matrix(degrees)) b.putInt(v);
        b.flip();
        while (b.hasRemaining()) {
            if (out.write(b, at + b.position()) <= 0) return false;
        }
        return true;
    }

    /** The first child box of this type in [from, to): {bodyStart, end}, or null. */
    private static long[] find(FileChannel ch, long from, long to, String want) throws IOException {
        long pos = from;
        while (pos + 8 <= to) {
            long[] box = header(ch, pos, to);
            if (box == null) return null;
            if (want.equals(type(ch, pos))) return box;
            pos = box[1];
        }
        return null;
    }

    /** The box at pos: {bodyStart, end}, or null if its size does not fit. */
    private static long[] header(FileChannel ch, long pos, long limit) throws IOException {
        ByteBuffer b = read(ch, pos, 8);
        long size = b.getInt(0) & 0xffffffffL;
        long body = pos + 8;
        if (size == 1) {
            if (pos + 16 > limit) return null;
            size = read(ch, pos + 8, 8).getLong(0);
            body = pos + 16;
        } else if (size == 0) {
            size = limit - pos;   // to the end of its parent
        }
        long end = pos + size;
        if (size < body - pos || end > limit) return null;
        return new long[] {body, end};
    }

    private static String type(FileChannel ch, long pos) throws IOException {
        ByteBuffer b = read(ch, pos + 4, 4);
        return new String(new char[] {(char) b.get(0), (char) b.get(1), (char) b.get(2), (char) b.get(3)});
    }

    private static ByteBuffer read(FileChannel ch, long pos, int n) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(n);
        while (b.hasRemaining()) {
            int r = ch.read(b, pos + b.position());
            if (r < 0) throw new IOException("the file ends early");
        }
        b.flip();
        return b;
    }
}
