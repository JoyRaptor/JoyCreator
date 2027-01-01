package com.fadcam.ui.faditor.export;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.Util;
import androidx.media3.transformer.Codec;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.ExportException;

import com.fadcam.FLog;

/** Every export's encoders: the picture's as media3 makes them, the sound's with its run-up taken off ({@link OnTimeAudioEncoder}). */
final class OnTimeEncoders implements Codec.EncoderFactory {
    private final Context app;
    private final DefaultEncoderFactory real;
    private final int bitrate;
    /** Where the finished mix is written down as well, or null. */
    @Nullable private final MixTap.Mix mix;
    /** A long film's part: its first clip; -1 = made in one piece (tests only). */
    private final int part;

    /** @param bitrate the sound's, as {@code real} was told it */
    OnTimeEncoders(@NonNull Context context, @NonNull DefaultEncoderFactory real, int bitrate, @Nullable MixTap.Mix mix, int part) {
        this.mix = mix;
        this.part = part;
        app = context.getApplicationContext();
        this.real = real;
        this.bitrate = bitrate;
    }

    @NonNull
    @Override
    public Codec createForAudioEncoding(@NonNull Format format, @Nullable android.media.metrics.LogSessionId session) throws ExportException {
        Codec c = real.createForAudioEncoding(format, session);
        Format as = c.getInputFormat();
        Codec onTime = onTime(c);
        return mix == null || as.pcmEncoding != C.ENCODING_PCM_16BIT && as.pcmEncoding != Format.NO_VALUE ? onTime
                : new MixTap(onTime, mix, as.sampleRate, as.channelCount);
    }

    /** Where {@link LeadPacket} keeps its packets. */
    @NonNull static java.io.File leads(@NonNull Context app) { return new java.io.File(app.getCacheDir(), "aac-lead"); }

    private Codec onTime(Codec c) throws ExportException {
        if (!MimeTypes.AUDIO_AAC.equals(c.getConfigurationFormat().sampleMimeType)) return c;
        Format in = c.getInputFormat();
        if (in.pcmEncoding != C.ENCODING_PCM_16BIT && in.pcmEncoding != Format.NO_VALUE) return c;
        int delay = EncoderDelay.of(app, c.getName(), in.sampleRate, in.channelCount, bitrate);
        FLog.i("OnTimeEncoders", c.getName() + ": " + delay + " samples of run-up taken off the export's sound");
        return delay <= 0 ? c : new OnTimeAudioEncoder(c, delay, in.sampleRate, Util.getPcmFrameSize(C.ENCODING_PCM_16BIT, in.channelCount),
                (first, lead) -> {
                    try {
                        LeadPacket.keep(leads(app), first, lead);
                    } catch (java.io.IOException e) {   // the film then opens as it always did
                        FLog.w("OnTimeEncoders", "the run-up packet was not kept: " + e);
                    }
                });
    }

    @NonNull
    @Override
    public Codec createForVideoEncoding(@NonNull Format format, @Nullable android.media.metrics.LogSessionId session) throws ExportException {
        return StoppingEncoder.maybe(real.createForVideoEncoding(format, session), part);
    }

    @Override public boolean audioNeedsEncoding() { return real.audioNeedsEncoding(); }
    @Override public boolean videoNeedsEncoding() { return real.videoNeedsEncoding(); }
}
