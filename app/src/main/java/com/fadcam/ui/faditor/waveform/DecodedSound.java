package com.fadcam.ui.faditor.waveform;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaFormat;

import androidx.annotation.NonNull;

import com.fadcam.vislab.audio.PcmShorts;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * What a sound decoder gives, as 16-bit samples. Its own word counts, not the file's header: 24-bit and float recordings
 * come out as they are, and an HE-AAC song can come out at twice the rate its header names. Read as plain 16-bit at the
 * header's rate they were noise, or half as fast (12-24).
 */
final class DecodedSound {
    int rate, channels;
    private int encoding = AudioFormat.ENCODING_PCM_16BIT;
    /** The samples of the last {@link #read}, channel by channel. */
    @NonNull short[] pcm = new short[4096];

    DecodedSound(@NonNull MediaFormat track) {
        rate = track.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        channels = track.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? Math.max(1, track.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) : 1;
    }

    /** The decoder said what it gives ({@link MediaCodec#INFO_OUTPUT_FORMAT_CHANGED}). True when the rate is another. */
    boolean changed(@NonNull MediaFormat out) {
        int was = rate;
        if (out.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        if (out.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = Math.max(1, out.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
        encoding = out.containsKey(MediaFormat.KEY_PCM_ENCODING) ? out.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
        return rate != was;
    }

    /** The buffer's samples into {@link #pcm}; how many. */
    int read(@NonNull ByteBuffer b, @NonNull MediaCodec.BufferInfo info) {
        b.limit(info.offset + info.size);
        b.position(info.offset);
        int n = info.size / PcmShorts.bytes(encoding);
        if (pcm.length < n) pcm = new short[n];
        PcmShorts.read(b.order(ByteOrder.LITTLE_ENDIAN), encoding, pcm, n);
        return n;
    }
}
