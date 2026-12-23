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

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/** Writes down the finished mix, sample by sample, on its way into the sound encoder: what {@link SoundFile} is made from. */
final class MixTap implements Codec {

    /** Where it goes, and what it is: 16-bit samples, low byte first. */
    static final class Mix {
        final File file;
        volatile int rate, channels;
        @Nullable volatile IOException failed;

        Mix(@NonNull File file) { this.file = file; }

        boolean whole() { return failed == null && rate > 0 && channels > 0 && file.length() > 0; }
    }

    private final Codec to;
    private final Mix mix;
    @Nullable private FileChannel out;

    MixTap(@NonNull Codec to, @NonNull Mix mix, int rate, int channels) {
        this.to = to;
        this.mix = mix;
        mix.rate = rate;
        mix.channels = channels;
        try {
            out = new FileOutputStream(mix.file).getChannel();
        } catch (IOException e) {
            fail(e);
        }
    }

    private void fail(IOException e) {
        FLog.e("MixTap", "the mix cannot be written down", e);
        mix.failed = e;
        shut();
    }

    private void shut() {
        FileChannel c = out;
        out = null;
        if (c != null) try { c.close(); } catch (IOException e) { mix.failed = e; }
    }

    @Override public void queueInputBuffer(@NonNull DecoderInputBuffer b) throws ExportException {
        ByteBuffer d = b.data;
        if (out != null && d != null && !b.isEndOfStream()) {
            ByteBuffer x = d.duplicate();
            try {
                while (x.hasRemaining()) out.write(x);
            } catch (IOException e) {
                fail(e);
            }
        }
        if (b.isEndOfStream()) shut();
        to.queueInputBuffer(b);
    }

    @Override public void release() {
        shut();
        to.release();
    }

    @Override public boolean maybeDequeueInputBuffer(@NonNull DecoderInputBuffer b) throws ExportException { return to.maybeDequeueInputBuffer(b); }
    @Nullable @Override public ByteBuffer getOutputBuffer() throws ExportException { return to.getOutputBuffer(); }
    @Nullable @Override public MediaCodec.BufferInfo getOutputBufferInfo() throws ExportException { return to.getOutputBufferInfo(); }
    @Override public void releaseOutputBuffer(boolean render) throws ExportException { to.releaseOutputBuffer(render); }
    @Override public void releaseOutputBuffer(long renderUs) throws ExportException { to.releaseOutputBuffer(renderUs); }
    @Override public boolean isEnded() { return to.isEnded(); }
    @Override public Format getConfigurationFormat() { return to.getConfigurationFormat(); }
    @Override public String getName() { return to.getName(); }
    @Override public Surface getInputSurface() { return to.getInputSurface(); }
    @Override public int getMaxPendingFrameCount() { return to.getMaxPendingFrameCount(); }
    @Override public void signalEndOfInputStream() throws ExportException { to.signalEndOfInputStream(); }
    @Override public Format getInputFormat() throws ExportException { return to.getInputFormat(); }
    @Nullable @Override public Format getOutputFormat() throws ExportException { return to.getOutputFormat(); }
}
