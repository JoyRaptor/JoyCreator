package com.fadcam.ui.capture.voice;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.List;

/**
 * LIB-v1/v2: a recording as ONE sound file. A take is pieces of part files played in order ({@link VoiceTake#plan()});
 * sharing it, playing it in the app's player, sending it to Studio and listing it in the Library all need one plain
 * WAV, so each change of the take writes one next to its parts. Its name is the recording's, unless the person
 * renamed it in the Library: then the one already there keeps its new name. Plain java.io, PC-tested.
 */
public final class VoiceBounce {

    private VoiceBounce() {}

    /** The one sound file of the recording in {@code dir}: the one already there, else "folder name.wav". */
    public static File fileIn(File dir) {
        String[] names = dir.list();
        if (names != null) {
            java.util.Arrays.sort(names);
            for (String n : names) if (isBounceName(n)) return new File(dir, n);
        }
        return new File(dir, dir.getName() + ".wav");
    }

    /** A .wav in a recording's folder that is not one of its parts. */
    public static boolean isBounceName(String name) {
        return name != null && name.toLowerCase(java.util.Locale.ROOT).endsWith(".wav") && !VoiceParts.isPart(name);
    }

    /**
     * Writes the take as one 16-bit mono WAV at the parts' rate. A crash leaves the old file or the new one (written to
     * "name.tmp" first). An empty take writes nothing and returns false.
     */
    public static boolean write(VoiceStore store, VoiceTake take, File to) throws IOException {
        List<VoiceSegment> plan = take.plan();
        if (plan.isEmpty()) return false;
        int rate = 0;
        for (VoiceSegment s : plan) {
            rate = rateOf(store.resolve(s.file));
            if (rate > 0) break;
        }
        if (rate <= 0) return false;
        File tmp = new File(to.getParentFile(), to.getName() + ".tmp");
        long data = 0;
        try (OutputStream out = new java.io.BufferedOutputStream(new FileOutputStream(tmp), 256 * 1024)) {
            out.write(header(rate, 0));                          // the length is put right once known
            byte[] buf = new byte[64 * 1024];
            for (VoiceSegment s : plan) {
                File part = store.resolve(s.file);
                try (RandomAccessFile in = new RandomAccessFile(part, "r")) {
                    long from = VoiceParts.WAV_HEADER + bytesAt(s.inMs, rate);
                    long upto = Math.min(in.length(), VoiceParts.WAV_HEADER + bytesAt(s.outMs, rate));
                    in.seek(from);
                    long left = Math.max(0, upto - from);
                    while (left > 0) {
                        int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                        if (n <= 0) break;
                        out.write(buf, 0, n);
                        left -= n;
                        data += n;
                    }
                }
            }
        }
        try (RandomAccessFile fix = new RandomAccessFile(tmp, "rw")) {
            fix.seek(0);
            fix.write(header(rate, data));
        }
        if (!tmp.renameTo(to)) {
            // Windows (the PC tests) will not rename over a file; Android does.
            if (!to.delete() || !tmp.renameTo(to)) throw new IOException("could not save " + to);
        }
        return true;
    }

    /** Byte offset of {@code ms} into 16-bit mono PCM at {@code rate}, on a whole sample. */
    static long bytesAt(long ms, int rate) {
        return (ms * rate / 1000L) * 2L;
    }

    /** The sample rate a WAV's header says, 0 when it cannot be read. */
    static int rateOf(File wav) {
        try (RandomAccessFile f = new RandomAccessFile(wav, "r")) {
            if (f.length() < VoiceParts.WAV_HEADER) return 0;
            f.seek(24);
            int b0 = f.read(), b1 = f.read(), b2 = f.read(), b3 = f.read();
            return b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
        } catch (IOException e) {
            return 0;
        }
    }

    /** A plain 44-byte WAV header, as Studio's VoiceoverRecorder writes it. */
    static byte[] header(int rate, long dataBytes) {
        byte[] h = new byte[VoiceParts.WAV_HEADER];
        put(h, 0, "RIFF");
        le32(h, 4, 36 + dataBytes);
        put(h, 8, "WAVE");
        put(h, 12, "fmt ");
        le32(h, 16, 16);
        h[20] = 1;                // PCM
        h[22] = 1;                // mono
        le32(h, 24, rate);
        le32(h, 28, rate * 2L);   // bytes a second
        h[32] = 2;                // bytes a sample
        h[34] = 16;               // bits
        put(h, 36, "data");
        le32(h, 40, dataBytes);
        return h;
    }

    private static void put(byte[] h, int at, String s) {
        for (int i = 0; i < 4; i++) h[at + i] = (byte) s.charAt(i);
    }

    private static void le32(byte[] h, int at, long v) {
        for (int i = 0; i < 4; i++) h[at + i] = (byte) (v >>> (8 * i));
    }
}
