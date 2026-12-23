package com.fadcam.ui.faditor.sound;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import java.nio.ByteBuffer;

/**
 * The few milliseconds of fade at a join ({@link SoftJoin}), stepped every sample. The volume processor's fades go by
 * whole milliseconds, which is fine over a second and a buzz over eight thousandths.
 */
@UnstableApi
public final class JoinFadeProcessor extends BaseAudioProcessor {

    private final long inMs, outMs, lengthMs;
    private long frame;

    /** @param lengthMs how long the piece plays */
    public JoinFadeProcessor(long inMs, long outMs, long lengthMs) {
        this.inMs = Math.max(0L, inMs);
        this.outMs = Math.max(0L, outMs);
        this.lengthMs = Math.max(0L, lengthMs);
    }

    @Override
    @NonNull
    protected AudioFormat onConfigure(@NonNull AudioFormat in) throws UnhandledAudioFormatException {
        if (in.encoding != C.ENCODING_PCM_16BIT) throw new UnhandledAudioFormatException(in);
        return in;
    }

    @Override
    public void queueInput(@NonNull ByteBuffer in) {
        final int ch = inputAudioFormat.channelCount, rate = inputAudioFormat.sampleRate;
        ByteBuffer out = replaceOutputBuffer(in.remaining()).order(java.nio.ByteOrder.nativeOrder());
        while (in.remaining() >= 2 * ch) {
            float g = gain(frame++, rate, inMs, outMs, lengthMs);
            for (int c = 0; c < ch; c++) out.putShort((short) Math.round(in.getShort() * g));
        }
        out.flip();
    }

    /** 0 at the join, 1 once {@code inMs} is past or {@code outMs} is still to come. */
    public static float gain(long frame, int rate, long inMs, long outMs, long lengthMs) {
        double ms = frame * 1000.0 / rate;
        double g = 1.0;
        if (inMs > 0L && ms < inMs) g = ms / inMs;
        if (outMs > 0L && ms > lengthMs - outMs) g = Math.min(g, (lengthMs - ms) / outMs);
        return (float) Math.max(0.0, g);
    }

    @Override
    protected void onFlush() {
        frame = 0L;
    }

    @Override
    protected void onReset() {
        frame = 0L;
    }
}
