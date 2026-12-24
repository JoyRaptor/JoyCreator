package com.fadcam.ui.faditor.export;

import android.media.MediaCodec;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.transformer.Codec;
import androidx.media3.transformer.ExportException;

import java.nio.ByteBuffer;

/**
 * An AAC encoder whose sound starts where it should (AUD-late). A phone's encoder puts a run-up of its own in front (2048
 * samples on the Note 9) and stamps that as time 0; Android's muxer writes nothing that tells a player to skip it. So every
 * export's sound sat 43 ms behind its picture, a group's sub-mix, encoded twice, 85 ms, and the last 43 ms were cut off.
 *
 * <p>Here the run-up never reaches the file: the packets it fills are dropped and the rest move up. When the run-up is not a
 * whole number of packets, silence is put in front of the sound so that it becomes one. At the end silence is played in
 * until the last of the sound is out. Everything else goes straight to the real encoder.</p>
 *
 * <p>The last packet dropped is told to {@link First}: a finished film gets it back in front, unplayed ({@link LeadPacket}).</p>
 */
final class OnTimeAudioEncoder implements Codec {
    /** Samples in one AAC packet. */
    static final int PACKET = 1024;

    private final Codec real;
    private final int bytesPerFrame, rate;
    /** Packets to drop, silence owed in front, and silence still owed at the end; frames. */
    private int drop, owedFront;
    private long owedBack, playedBack;
    private final long earlierUs;
    /** Where the sound ends, once the caller has said so. */
    private long endUs = Long.MAX_VALUE;
    private boolean ending, ended;
    private final DecoderInputBuffer mine = new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DISABLED);
    private final MediaCodec.BufferInfo shifted = new MediaCodec.BufferInfo();
    @Nullable private First first;
    @Nullable private byte[] lead;

    /** Hears, once, the first packet that goes into the file and the one dropped just before it. */
    interface First { void at(@NonNull byte[] first, @NonNull byte[] lead); }

    /** @param delay the encoder's run-up in samples ({@link EncoderDelay}); more than 0 */
    OnTimeAudioEncoder(@NonNull Codec real, int delay, int rate, int bytesPerFrame, @Nullable First first) {
        this.real = real;
        this.first = first;
        this.rate = rate;
        this.bytesPerFrame = bytesPerFrame;
        owedFront = (PACKET - delay % PACKET) % PACKET;
        drop = (delay + owedFront) / PACKET;
        owedBack = delay + PACKET;   // and a packet more: an encoder gives out whole ones only
        earlierUs = drop * (long) PACKET * C.MICROS_PER_SECOND / rate;
    }

    @Override public boolean maybeDequeueInputBuffer(@NonNull DecoderInputBuffer b) throws ExportException {
        if (ending) {
            finish();
            return false;
        }
        while (owedFront > 0) {
            if (!real.maybeDequeueInputBuffer(mine)) return false;
            owedFront -= silence(mine, owedFront, 0);
        }
        return real.maybeDequeueInputBuffer(b);
    }

    @Override public void queueInputBuffer(@NonNull DecoderInputBuffer b) throws ExportException {
        if (!b.isEndOfStream()) {
            real.queueInputBuffer(b);
            return;
        }
        // The caller's last, empty buffer carries the first of the silence that pushes the sound's end out.
        ending = true;
        endUs = b.timeUs;
        silenceBehind(b);
        finish();
    }

    /** Whatever silence is still owed, then the end itself, as the encoder has room. */
    private void finish() throws ExportException {
        while (!ended && real.maybeDequeueInputBuffer(mine)) {
            if (owedBack > 0) {
                silenceBehind(mine);
            } else {
                mine.clear();
                mine.timeUs = endUs + playedBack * C.MICROS_PER_SECOND / rate;
                mine.addFlag(C.BUFFER_FLAG_END_OF_STREAM);
                if (mine.data != null) mine.data.position(0).limit(0);
                ended = true;
                real.queueInputBuffer(mine);
            }
        }
    }

    /** A buffer more of the silence behind the sound, at its own time: all of it at one time left the last packets without any. */
    private void silenceBehind(DecoderInputBuffer b) throws ExportException {
        int n = silence(b, owedBack, endUs + playedBack * C.MICROS_PER_SECOND / rate);
        owedBack -= n;
        playedBack += n;
    }

    private int silence(DecoderInputBuffer b, long frames, long timeUs) throws ExportException {
        ByteBuffer d = b.data;
        b.clear();   // its flags, and the buffer's limits
        int n = (int) Math.min(frames, d.capacity() / bytesPerFrame);
        d.clear();
        for (int i = n * bytesPerFrame; i > 0; i--) d.put((byte) 0);
        d.flip();
        b.timeUs = timeUs;
        real.queueInputBuffer(b);
        return n;
    }

    /**
     * The next packet that belongs in the file, or null when none is ready. The packet is asked for before its details:
     * media3's codec never gives the bytes of a packet whose details were asked for first (the export hung, Note 9, 12-22).
     */
    @Nullable
    private ByteBuffer next() throws ExportException {
        if (ending) finish();
        for (ByteBuffer packet; (packet = real.getOutputBuffer()) != null; real.releaseOutputBuffer(false)) {
            MediaCodec.BufferInfo i = real.getOutputBufferInfo();
            if (drop > 0) {
                if (--drop == 0 && first != null) lead = bytes(packet);
                continue;
            }
            if (lead != null && first != null) {
                first.at(bytes(packet), lead);
                first = null;
                lead = null;
            }
            long at = Math.max(0, i.presentationTimeUs - earlierUs);
            if (at >= endUs) continue;   // nothing but the silence of the end
            shifted.set(i.offset, i.size, at, i.flags);
            return packet;
        }
        return null;
    }

    private static byte[] bytes(ByteBuffer packet) {
        byte[] b = new byte[packet.remaining()];
        packet.duplicate().get(b);
        return b;
    }

    @Nullable @Override public ByteBuffer getOutputBuffer() throws ExportException { return next(); }
    @Nullable @Override public MediaCodec.BufferInfo getOutputBufferInfo() throws ExportException { return next() != null ? shifted : null; }
    @Override public void releaseOutputBuffer(boolean render) throws ExportException { real.releaseOutputBuffer(render); }
    @Override public void releaseOutputBuffer(long renderUs) throws ExportException { real.releaseOutputBuffer(renderUs); }
    @Override public boolean isEnded() { return real.isEnded(); }

    @Override public Format getConfigurationFormat() { return real.getConfigurationFormat(); }
    @Override public String getName() { return real.getName(); }
    @Override public Surface getInputSurface() { return real.getInputSurface(); }
    @Override public int getMaxPendingFrameCount() { return real.getMaxPendingFrameCount(); }
    @Override public void signalEndOfInputStream() throws ExportException { real.signalEndOfInputStream(); }
    @Override public Format getInputFormat() throws ExportException { return real.getInputFormat(); }
    @Nullable @Override public Format getOutputFormat() throws ExportException { return real.getOutputFormat(); }
    @Override public void release() { real.release(); }
}
