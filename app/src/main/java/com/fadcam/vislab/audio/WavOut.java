package com.fadcam.vislab.audio;

import androidx.annotation.NonNull;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** A mono 16-bit WAV file written a little at a time, however long it is. */
final class WavOut {

    interface Synth {
        void render(short[] out, int offset, int frames);
    }

    private WavOut() { }

    static void write(@NonNull File dest, int rate, long frames, @NonNull Synth s) throws IOException {
        if (frames * 2 > Integer.MAX_VALUE - 64) throw new IOException("too long");
        int bytes = (int) (frames * 2);
        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(dest))) {
            ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            h.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + bytes).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII))
                    .putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16)
                    .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(bytes);
            o.write(h.array());
            short[] pcm = new short[1024];
            ByteBuffer b = ByteBuffer.allocate(pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (long at = 0; at < frames; at += pcm.length) {
                int n = (int) Math.min(pcm.length, frames - at);
                s.render(pcm, 0, n);
                b.clear();
                for (int i = 0; i < n; i++) b.putShort(pcm[i]);
                o.write(b.array(), 0, n * 2);
            }
        }
    }
}
