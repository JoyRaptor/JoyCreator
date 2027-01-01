package com.fadcam.ui.faditor.export;

import android.media.MediaCodec;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.transformer.Codec;
import androidx.media3.transformer.ExportException;

import com.fadcam.FLog;

import java.nio.ByteBuffer;

/**
 * Debug builds, tests only (STU-exportretry): a video encoder that stops at a given picture exactly as the cloud
 * emulator's did: asked for its next output, it throws what media3's DefaultCodec makes of MediaCodec's
 * IllegalStateException (a video encoder's ERROR_CODE_ENCODING_FAILED).
 */
final class StoppingEncoder implements Codec {
    private final Codec real;
    private final int stopsAt;
    private int given;

    StoppingEncoder(@NonNull Codec real, int stopsAt) {
        this.real = real;
        this.stopsAt = stopsAt;
    }

    private void stopHere() throws ExportException {
        if (given < stopsAt) return;
        FLog.w("StoppingEncoder", "the test's encoder stops at picture " + given);
        throw ExportException.createForCodec(new IllegalStateException("the test's encoder stopped"),
                ExportException.ERROR_CODE_ENCODING_FAILED,
                new ExportException.CodecInfo(real.getConfigurationFormat().toString(), true, false, real.getName()));
    }

    @Nullable @Override public ByteBuffer getOutputBuffer() throws ExportException { stopHere(); return real.getOutputBuffer(); }
    @Nullable @Override public MediaCodec.BufferInfo getOutputBufferInfo() throws ExportException { stopHere(); return real.getOutputBufferInfo(); }

    @Override public void releaseOutputBuffer(boolean render) throws ExportException { given++; real.releaseOutputBuffer(render); }
    @Override public void releaseOutputBuffer(long renderPresentationTimeUs) throws ExportException { given++; real.releaseOutputBuffer(renderPresentationTimeUs); }

    @Override public Format getConfigurationFormat() { return real.getConfigurationFormat(); }
    @Override public String getName() { return real.getName(); }
    @Override public Surface getInputSurface() { return real.getInputSurface(); }
    @Override public int getMaxPendingFrameCount() { return real.getMaxPendingFrameCount(); }
    @Override public boolean maybeDequeueInputBuffer(DecoderInputBuffer b) throws ExportException { return real.maybeDequeueInputBuffer(b); }
    @Override public void queueInputBuffer(DecoderInputBuffer b) throws ExportException { real.queueInputBuffer(b); }
    @Override public void signalEndOfInputStream() throws ExportException { real.signalEndOfInputStream(); }
    @Override public Format getInputFormat() throws ExportException { return real.getInputFormat(); }
    @Nullable @Override public Format getOutputFormat() throws ExportException { return real.getOutputFormat(); }
    @Override public boolean isEnded() { return real.isEnded(); }
    @Override public void release() { real.release(); }
}
