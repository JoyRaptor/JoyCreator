package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor.AudioFormat;
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.Util;
import androidx.media3.transformer.AudioMixer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/**
 * Adds up all the sounds of an export and only then sees whether the sum is too loud.
 *
 * <p>Media3's own mixer cuts off after every sound it adds. With several loud lanes the first two could already hit the
 * ceiling, were cut there, and the third, which would have brought them down again, was added to the damage: the file
 * crackled where the editor, which adds up first (as Android does), played clean. Sounds that together stay below the
 * ceiling come out as they did.</p>
 */
@OptIn(markerClass = UnstableApi.class)
final class WholeSumMixer implements AudioMixer {
    static final AudioMixer.Factory FACTORY = WholeSumMixer::new;
    private static final int BLOCK_MS = 500;

    private static final class Source {
        final AudioFormat format;
        final ChannelMixingMatrix unscaled;
        float[] gains;
        /** The sound goes in as it is, channel for channel. */
        boolean plain;
        boolean silent;
        /** The next frame it will bring, from the mixer's start; below zero when it began before. */
        long at;

        Source(AudioFormat format, ChannelMixingMatrix unscaled, long at) {
            this.format = format;
            this.unscaled = unscaled;
            this.at = at;
            volume(1f);
        }

        void volume(float v) {
            ChannelMixingMatrix m = v == 1f ? unscaled : unscaled.scaleBy(v);
            int in = m.getInputChannelCount(), out = m.getOutputChannelCount();
            gains = new float[in * out];
            for (int i = 0; i < in; i++) for (int o = 0; o < out; o++) gains[i * out + o] = m.getMixingCoefficient(i, o);
            plain = m.isIdentity() && format.encoding == C.ENCODING_PCM_16BIT;
            silent = m.isZero();
        }
    }

    private final Map<Integer, Source> sources = new HashMap<>();
    private int nextId;
    private AudioFormat format = AudioFormat.NOT_SET;
    private long startUs;
    private int block, channels;
    /** The sums of one block from {@link #given} on, round and round: frame f lies at f % block. */
    private int[] sum = new int[0];
    private short[] shorts = new short[0];
    /** Frames given out so far. */
    private long given;
    private long end = Long.MAX_VALUE;
    private long endOfGone;
    private ByteBuffer output = ByteBuffer.allocateDirect(0);

    @Override
    public void configure(@NonNull AudioFormat f, int bufferSizeMs, long startTimeUs) throws UnhandledAudioFormatException {
        if (!format.equals(AudioFormat.NOT_SET)) throw new IllegalStateException("Audio mixer already configured.");
        if (f.encoding != C.ENCODING_PCM_16BIT || f.sampleRate <= 0 || f.channelCount <= 0) {
            throw new UnhandledAudioFormatException("Can not mix to this AudioFormat.", f);
        }
        format = f;
        channels = f.channelCount;
        startUs = startTimeUs;
        block = Math.max(1, (bufferSizeMs == C.LENGTH_UNSET ? BLOCK_MS : bufferSizeMs) * f.sampleRate / 1000);
        sum = new int[block * channels];
        output = ByteBuffer.allocateDirect(block * channels * 2).order(ByteOrder.nativeOrder());
        output.limit(0);
    }

    @Override public void setEndTimeUs(long endTimeUs) { end = frames(endTimeUs); }

    private long frames(long timeUs) { return Util.durationUsToSampleCount(timeUs - startUs, format.sampleRate); }

    @Override
    public boolean supportsSourceAudioFormat(@NonNull AudioFormat f) {
        return f.sampleRate == format.sampleRate && f.channelCount > 0
                && (f.encoding == C.ENCODING_PCM_16BIT || f.encoding == C.ENCODING_PCM_FLOAT);
    }

    @Override
    public int addSource(@NonNull AudioFormat f, long startTimeUs) throws UnhandledAudioFormatException {
        if (!supportsSourceAudioFormat(f)) throw new UnhandledAudioFormatException("Can not add source. MixerFormat=" + format, f);
        sources.put(nextId, new Source(f, ChannelMixingMatrix.createForConstantGain(f.channelCount, channels), frames(startTimeUs)));
        return nextId++;
    }

    @Override public boolean hasSource(int id) { return sources.containsKey(id); }

    @Override public void setSourceVolume(int id, float volume) { source(id).volume(volume); }

    @Override
    public void removeSource(int id) {
        endOfGone = Math.max(endOfGone, source(id).at);
        sources.remove(id);
    }

    private Source source(int id) {
        Source s = sources.get(id);
        if (s == null) throw new IllegalStateException("Source not found.");
        return s;
    }

    /** What does not fit yet stays in {@code from}. */
    @Override
    public void queueInput(int id, @NonNull ByteBuffer from) {
        Source s = source(id);
        int size = s.format.bytesPerFrame;
        long to = Math.min(s.at + from.remaining() / size, Math.min(end, given + block));
        if (to <= s.at) return;
        long begin = s.silent ? to : Math.min(to, Math.max(s.at, given));   // before what is asked for now: too late
        from.position(from.position() + (int) (begin - s.at) * size);
        while (begin < to) {
            int n = (int) Math.min(to - begin, block - begin % block);
            add(s, from, n, (int) (begin % block) * channels);
            begin += n;
        }
        s.at = to;
    }

    private void add(Source s, ByteBuffer from, int frames, int at) {
        int in = s.format.channelCount, count = frames * in;
        if (s.format.encoding == C.ENCODING_PCM_FLOAT) {
            for (int f = 0; f < frames; f++, at += channels) {
                for (int i = 0; i < in; i++) {
                    float v = from.getFloat() * 32768f;
                    for (int o = 0; o < channels; o++) sum[at + o] += Math.round(v * s.gains[i * channels + o]);
                }
            }
            return;
        }
        if (shorts.length < count) shorts = new short[count];
        from.asShortBuffer().get(shorts, 0, count);
        from.position(from.position() + count * 2);
        if (s.plain) {
            for (int i = 0; i < count; i++) sum[at + i] += shorts[i];
            return;
        }
        for (int f = 0; f < frames; f++, at += channels) {
            for (int o = 0; o < channels; o++) {
                float v = 0;
                for (int i = 0; i < in; i++) v += shorts[f * in + i] * s.gains[i * channels + o];
                sum[at + o] += Math.round(v);
            }
        }
    }

    /** Asked for again only once the last answer has been read to its end (AudioGraph#getOutput): its memory is used again. */
    @NonNull
    @Override
    public ByteBuffer getOutput() {
        output.clear();
        output.limit(0);
        if (isEnded()) return output;
        long to = sources.isEmpty() ? Math.min(end, endOfGone) : end;
        for (Source s : sources.values()) to = Math.min(to, s.at);
        int at = (int) (given % block) * channels;
        int count = (int) Math.min(block - given % block, to - given) * channels;
        if (to <= given) return output;
        if (shorts.length < count) shorts = new short[count];
        for (int i = 0; i < count; i++) {
            shorts[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sum[at + i]));
            sum[at + i] = 0;
        }
        given += count / channels;
        output.clear();
        output.asShortBuffer().put(shorts, 0, count);
        output.limit(count * 2);
        return output;
    }

    @Override public boolean isEnded() { return given >= end || sources.isEmpty() && given >= endOfGone; }

    @Override
    public void reset() {
        sources.clear();
        nextId = 0;
        format = AudioFormat.NOT_SET;
        given = 0;
        end = Long.MAX_VALUE;
        endOfGone = 0;
    }
}
