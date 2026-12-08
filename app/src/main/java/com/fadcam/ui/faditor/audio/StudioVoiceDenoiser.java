package com.fadcam.ui.faditor.audio;

import android.os.CancellationSignal;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;

/**
 * Studio Voice's neural speech cleaner, run over a raw 48 kHz float file in place.
 *
 * Not FFmpeg's arnndn: FFmpegKit 6.0's copy reads stack memory it never wrote, and on the Note 9
 * the AAC encoder leaves values there that stall it, so the clip only got quieter (STU-VOICE 12-07).
 * The native library is the same maths with every buffer zeroed; on the phone it matches desktop
 * FFmpeg's arnndn to within 5e-7. Same framing: 480-sample frames and one frame of delay.
 */
final class StudioVoiceDenoiser {
    static final int FRAME = 480;
    private static final int CHUNK_FRAMES = FRAME * 100; // one second of audio per native call

    static { System.loadLibrary("studio_voice"); }

    private static native long nativeCreate(String model, int channels, float mix);
    private static native int nativeProcess(long handle, float[] samples, int frames);
    private static native void nativeFree(long handle);

    interface Progress { void at(long framesDone, long framesTotal); }

    /** Cleans interleaved float samples in {@code raw}; a trailing partial frame is padded with silence. */
    static void processFile(File raw, int channels, File model, float mix, CancellationSignal cancel,
                            Progress progress) throws IOException {
        long handle = nativeCreate(model.getPath(), channels, mix);
        if (handle == 0) throw new IOException("Cannot load the speech model");
        try (RandomAccessFile file = new RandomAccessFile(raw, "rw"); FileChannel channel = file.getChannel()) {
            int frameBytes = 4 * channels;
            long frames = file.length() / frameBytes;
            long padded = (frames + FRAME - 1) / FRAME * FRAME;
            file.setLength(padded * frameBytes);
            ByteBuffer bytes = ByteBuffer.allocateDirect(CHUNK_FRAMES * frameBytes).order(ByteOrder.LITTLE_ENDIAN);
            float[] samples = new float[CHUNK_FRAMES * channels];
            for (long done = 0; done < padded; ) {
                cancel.throwIfCanceled();
                int count = (int) Math.min(CHUNK_FRAMES, padded - done);
                long position = done * frameBytes;
                bytes.clear().limit(count * frameBytes);
                while (bytes.hasRemaining()) {
                    if (channel.read(bytes, position + bytes.position()) < 0) throw new IOException("Short audio file");
                }
                bytes.flip();
                bytes.asFloatBuffer().get(samples, 0, count * channels);
                if (nativeProcess(handle, samples, count) != 0) throw new IOException("Speech cleaner failed");
                bytes.clear();
                bytes.asFloatBuffer().put(samples, 0, count * channels);
                bytes.limit(count * frameBytes);
                while (bytes.hasRemaining()) channel.write(bytes, position + bytes.position());
                done += count;
                if (progress != null) progress.at(done, padded);
            }
            channel.force(false);
        } finally {
            nativeFree(handle);
        }
    }

    private StudioVoiceDenoiser() {}
}
