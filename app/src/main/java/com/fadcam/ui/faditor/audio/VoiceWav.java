package com.fadcam.ui.faditor.audio;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * The voice recorder's sound file: a WAV, 16 bit, one side. Its head is written before the first sound and says "to the end
 * of the file", so a file whose end was never written (the app killed, the phone full) can still be played; {@link #mend}
 * puts the true length in. Plain Java: {@code VoiceTakeTest} on the PC.
 */
public final class VoiceWav {
    private VoiceWav() {}

    public static final int HEAD = 44;
    private static final int BREATH_MS = 100;

    /** The head of a file with that many bytes of sound; a negative number: not known yet. */
    public static byte[] head(long dataBytes, int rate) {
        long data = dataBytes < 0 ? Integer.MAX_VALUE - HEAD : Math.min(dataBytes, 0xFFFFFFFFL - HEAD);
        ByteBuffer b = ByteBuffer.allocate(HEAD).order(ByteOrder.LITTLE_ENDIAN);
        b.put(ascii("RIFF")).putInt((int) (data + HEAD - 8)).put(ascii("WAVEfmt ")).putInt(16);
        b.putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        b.put(ascii("data")).putInt((int) data);
        return b.array();
    }

    private static byte[] ascii(String s) { return s.getBytes(StandardCharsets.US_ASCII); }

    /** How long the sound in it is, by the size of the file. */
    public static long ms(File wav, int rate) { return Math.max(0, wav.length() - HEAD) / 2 * 1000 / rate; }

    /**
     * How much of the first {@code ms} may be left out because nobody speaks yet; a click or the room's own noise is not
     * speech. It ends a breath before the first word.
     */
    public static long quietMs(File wav, int rate, long ms) {
        final int block = rate / 50, least = 4;   // 20 ms, and 80 ms of voice at once
        byte[] b = new byte[block * 2];
        int loud = 0;
        try (RandomAccessFile f = new RandomAccessFile(wav, "r")) {
            f.seek(HEAD);
            for (long at = 0; at + 20 <= ms && f.length() - f.getFilePointer() >= b.length; at += 20) {
                f.readFully(b);
                double sum = 0;
                for (int i = 0; i < b.length; i += 2) {
                    int v = (short) ((b[i] & 255) | (b[i + 1] << 8));
                    sum += (double) v * v;
                }
                loud = Math.sqrt(sum / block) > 330 ? loud + 1 : 0;   // -40 dB
                if (loud >= least) return Math.max(0, at + 20 - least * 20 - BREATH_MS);
            }
        } catch (IOException e) {
            return 0;
        }
        return ms;
    }

    /** Writes the head anew from what is there. Those bytes lie in the file already, so it needs no room. */
    public static void mend(File wav, int rate) throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(wav, "rw")) {
            long data = Math.max(0, f.length() - HEAD) / 2 * 2;
            f.seek(0);
            f.write(head(data, rate));
        }
    }
}
