package com.fadcam.ui.faditor.export;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.util.DurableCache;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Silence as a file: what a sound lane plays while it has nothing. */
final class SilentSound {

    /** A longer silence is laid as several of these. */
    static final long LENGTH_MS = 60_000L;

    private static final int RATE = 44_100, BYTES_A_SAMPLE = 2, HEAD = 44;
    private static final int DATA = (int) (RATE * BYTES_A_SAMPLE * LENGTH_MS / 1000);

    private SilentSound() {}

    /**
     * The file, made when it is not there yet; null when the phone has no room for it. It lies where Android does not
     * clean up: a long export runs just when room is short, and one lost this file in the middle of its sound.
     */
    @Nullable
    static synchronized File file(@NonNull Context context) {
        File dir = DurableCache.dir(context, "export_silence");
        File ready = new File(dir, "silence_60s.wav");
        if (ready.length() == HEAD + DATA) return ready;   // a cut-off one is made again
        File half = new File(dir, "silence_60s." + android.os.Process.myPid() + ".part");
        dir.mkdirs();
        try (RandomAccessFile out = new RandomAccessFile(half, "rw")) {
            out.write(head());
            out.setLength(HEAD + DATA);   // the rest of it is zeros, and zeros are silence
        } catch (IOException e) {
            FLog.e("SilentSound", "no room for a silent sound", e);
            half.delete();
            return null;
        }
        if (half.renameTo(ready) || ready.delete() && half.renameTo(ready)) return ready;
        half.delete();
        return null;
    }

    /** One channel of 16 bits. */
    @NonNull
    private static byte[] head() {
        return ByteBuffer.allocate(HEAD).order(ByteOrder.LITTLE_ENDIAN)
                .put(word("RIFF")).putInt(HEAD - 8 + DATA).put(word("WAVE"))
                .put(word("fmt ")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * BYTES_A_SAMPLE).putShort((short) BYTES_A_SAMPLE).putShort((short) (8 * BYTES_A_SAMPLE))
                .put(word("data")).putInt(DATA)
                .array();
    }

    @NonNull private static byte[] word(@NonNull String four) { return four.getBytes(StandardCharsets.US_ASCII); }
}
