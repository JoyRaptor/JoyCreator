package com.fadcam.media;

import android.media.MediaCodec;
import android.media.MediaFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.nio.ByteBuffer;

/**
 * Takes what an encoder has made, on a thread of its own, as soon as it is there. The recorder before this one emptied both
 * of its encoders whenever the camera gave a picture: when pictures came slowly the sound waited for them, and what still
 * waited at the end of the take was lost.
 */
final class EncoderOut extends Thread {

    interface Into {
        void format(@NonNull MediaFormat format);

        /** @param data from its position to its limit; good until this returns */
        void piece(@NonNull ByteBuffer data, @NonNull MediaCodec.BufferInfo info);
    }

    private static final String TAG = "EncoderOut";
    private static final long LOOK_US = 100_000;

    private final MediaCodec from;
    private final Into into;
    @Nullable private final Runnable died;
    private volatile boolean enough;

    EncoderOut(@NonNull String name, @NonNull MediaCodec from, @NonNull Into into) { this(name, from, into, null); }

    /** @param died told once, on this thread, when the encoder breaks in the middle of its work; it only hands the news on */
    EncoderOut(@NonNull String name, @NonNull MediaCodec from, @NonNull Into into, @Nullable Runnable died) {
        super(name);
        this.from = from;
        this.into = into;
        this.died = died;
    }

    @Override public void run() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (!enough) {
            try {
                if (one(info)) return;
            } catch (IllegalStateException e) {
                if (e instanceof MediaCodec.CodecException && ((MediaCodec.CodecException) e).isTransient()) continue;
                if (enough) return;
                FLog.e(TAG, getName() + ": the encoder gives no more", e);
                try {
                    if (died != null) died.run();
                } catch (RuntimeException said) {
                    FLog.w(TAG, getName() + ": nobody could be told", said);
                }
                return;
            }
        }
    }

    /** True after the last piece. */
    private boolean one(MediaCodec.BufferInfo info) {
        int i = from.dequeueOutputBuffer(info, LOOK_US);
        if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) into.format(from.getOutputFormat());
        if (i < 0) return false;
        try {
            ByteBuffer data = from.getOutputBuffer(i);
            boolean setup = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;    // the format has it already
            if (data != null && info.size > 0 && !setup) {
                data.limit(info.offset + info.size).position(info.offset);
                into.piece(data, info);
            }
        } catch (RuntimeException e) {      // one piece lost is not the take lost
            FLog.e(TAG, getName() + ": a piece could not be kept", e);
        } finally {
            from.releaseOutputBuffer(i, false);
        }
        return (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
    }

    /** Waits for the last piece, which the encoder was asked for, but no longer than this; then it ends without. */
    void finish(long ms) {
        if (wait(this, ms)) return;
        FLog.w(TAG, getName() + ": no last piece after " + ms + " ms");
        enough = true;
        wait(this, 1000);
    }

    /** Whether it has ended in that time. Whoever stops a take may be interrupted, and the film still has to be whole. */
    static boolean wait(@NonNull Thread t, long ms) {
        boolean broken = false;
        long end = System.nanoTime() + ms * 1_000_000L;
        for (long left = ms; t.isAlive() && left > 0; left = (end - System.nanoTime()) / 1_000_000L) {
            try {
                t.join(left);
            } catch (InterruptedException e) {
                broken = true;
            }
        }
        if (broken) Thread.currentThread().interrupt();
        return !t.isAlive();
    }
}
