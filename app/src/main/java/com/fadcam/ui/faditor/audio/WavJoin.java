package com.fadcam.ui.faditor.audio;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.List;

/**
 * P073: reads and joins plain PCM WAV files (what the phone's speech engine writes), so a long voiceover spoken in
 * pieces becomes one clip, and its length is known exactly at any sample rate (the recorder's own
 * size-arithmetic only holds for 44.1 kHz mono). Pure Java: tested by {@code tools/jvm-harness/run-voiceover.sh}.
 */
public final class WavJoin {

    private WavJoin() {}

    /** A WAV's format and where its sound starts. */
    public static final class Info {
        public final int channels;
        public final int sampleRate;
        public final int bitsPerSample;
        /** Byte offset of the sound in the file. */
        public final long dataStart;
        /** Bytes of sound. */
        public final long dataBytes;

        Info(int channels, int sampleRate, int bitsPerSample, long dataStart, long dataBytes) {
            this.channels = channels;
            this.sampleRate = sampleRate;
            this.bitsPerSample = bitsPerSample;
            this.dataStart = dataStart;
            this.dataBytes = dataBytes;
        }

        int bytesPerSecond() {
            return sampleRate * channels * Math.max(1, bitsPerSample / 8);
        }

        public long durationMs() {
            int bps = bytesPerSecond();
            return bps <= 0 ? 0 : dataBytes * 1000L / bps;
        }

        boolean sameFormat(Info o) {
            return channels == o.channels && sampleRate == o.sampleRate && bitsPerSample == o.bitsPerSample;
        }
    }

    /** The file's format, walking its chunks (extra chunks such as LIST are skipped). Throws when it isn't PCM WAV. */
    public static Info read(File f) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] h = new byte[12];
            r.readFully(h);
            if (!tag(h, 0, "RIFF") || !tag(h, 8, "WAVE")) throw new IOException("not a WAV file: " + f.getName());
            int channels = 0, rate = 0, bits = 0;
            boolean fmt = false;
            long len = r.length();
            while (r.getFilePointer() + 8 <= len) {
                byte[] c = new byte[8];
                r.readFully(c);
                long size = le32(c, 4) & 0xFFFFFFFFL;
                long body = r.getFilePointer();
                if (tag(c, 0, "fmt ")) {
                    byte[] b = new byte[16];
                    r.readFully(b);
                    if (le16(b, 0) != 1) throw new IOException("not plain PCM: " + f.getName());
                    channels = le16(b, 2);
                    rate = le32(b, 4);
                    bits = le16(b, 14);
                    fmt = true;
                } else if (tag(c, 0, "data")) {
                    if (!fmt) throw new IOException("sound before its format: " + f.getName());
                    // a streaming writer may leave the size at 0 or too big: trust the file's real length
                    long bytes = size == 0 || body + size > len ? len - body : size;
                    return new Info(channels, rate, bits, body, bytes);
                }
                r.seek(body + size + (size & 1));
            }
            throw new IOException("no sound in " + f.getName());
        }
    }

    /** One WAV holding {@code parts}' sound end to end. They must share one format (one speech engine writes them). */
    public static Info join(List<File> parts, File out) throws IOException {
        if (parts.isEmpty()) throw new IOException("nothing to join");
        Info first = read(parts.get(0));
        long total = 0;
        Info[] infos = new Info[parts.size()];
        for (int i = 0; i < parts.size(); i++) {
            infos[i] = read(parts.get(i));
            if (!infos[i].sameFormat(first)) throw new IOException("the pieces differ in format");
            total += infos[i].dataBytes;
        }
        try (OutputStream o = new FileOutputStream(out)) {
            o.write(header(first.channels, first.sampleRate, first.bitsPerSample, total));
            byte[] buf = new byte[64 * 1024];
            for (int i = 0; i < parts.size(); i++) {
                try (RandomAccessFile r = new RandomAccessFile(parts.get(i), "r")) {
                    r.seek(infos[i].dataStart);
                    long left = infos[i].dataBytes;
                    while (left > 0) {
                        int n = r.read(buf, 0, (int) Math.min(buf.length, left));
                        if (n <= 0) break;
                        o.write(buf, 0, n);
                        left -= n;
                    }
                }
            }
        }
        return new Info(first.channels, first.sampleRate, first.bitsPerSample, 44, total);
    }

    /** A 44-byte PCM WAV header. */
    public static byte[] header(int channels, int rate, int bits, long dataBytes) {
        byte[] h = new byte[44];
        put(h, 0, "RIFF");
        le32(h, 4, (int) (36 + dataBytes));
        put(h, 8, "WAVE");
        put(h, 12, "fmt ");
        le32(h, 16, 16);
        le16(h, 20, 1);
        le16(h, 22, channels);
        le32(h, 24, rate);
        le32(h, 28, rate * channels * bits / 8);
        le16(h, 32, channels * bits / 8);
        le16(h, 34, bits);
        put(h, 36, "data");
        le32(h, 40, (int) dataBytes);
        return h;
    }

    private static boolean tag(byte[] b, int at, String t) {
        for (int i = 0; i < 4; i++) if (b[at + i] != t.charAt(i)) return false;
        return true;
    }

    private static void put(byte[] b, int at, String t) {
        for (int i = 0; i < 4; i++) b[at + i] = (byte) t.charAt(i);
    }

    private static int le16(byte[] b, int at) {
        return (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8;
    }

    private static int le32(byte[] b, int at) {
        return (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | (b[at + 3] & 0xFF) << 24;
    }

    private static void le16(byte[] b, int at, int v) {
        b[at] = (byte) v;
        b[at + 1] = (byte) (v >> 8);
    }

    private static void le32(byte[] b, int at, int v) {
        for (int i = 0; i < 4; i++) b[at + i] = (byte) (v >> (8 * i));
    }
}
