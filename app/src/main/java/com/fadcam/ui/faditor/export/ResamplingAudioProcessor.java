package com.fadcam.ui.faditor.export;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;

import com.fadcam.ui.faditor.audio.fx.TailAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.Arrays;

/**
 * Turns a sound of one sample rate into another without changing how it sounds ({@link RateFilter}).
 *
 * <p>Until 12-25 it drew straight lines between the samples. That took 1.4 dB off a 44.1 kHz song at 10 kHz and 3 dB at
 * 15 kHz, and put a faint false tone beside every high one: every film with ordinary music in it came out a little dull,
 * and a sound turned DOWN to a lower rate folded its treble over into a whistle.</p>
 *
 * <p>What it promises besides: the sound is as long as it is owed, to the sample, however it arrives (AUD-late: pieces
 * that gain or lose a sample each add up over a film), a sound handed over in crumbs is the same as in one go, and it does
 * not begin or end in a dip: the first and the last sample are held for what the filter wants to see beyond them.</p>
 */
@OptIn(markerClass = UnstableApi.class)
public class ResamplingAudioProcessor extends TailAudioProcessor {

    private final int saidRate;
    private final int targetRate;

    private RateFilter filter;
    private int channels;
    /** The samples still needed, as they came; the first of them is input frame {@link #firstFrame}. */
    private short[] held = new short[0];
    private int heldFrames;
    /** Below zero at the start: the first sample held for the time before it. */
    private long firstFrame;
    private long inFrames;
    private long outFrames;
    private boolean ended;

    /** @param sourceSampleRate as the file says; what the decoder really gives counts, if it is another */
    public ResamplingAudioProcessor(int sourceSampleRate, int targetSampleRate) {
        if (sourceSampleRate <= 0 || targetSampleRate <= 0) {
            throw new IllegalArgumentException("Sample rates must be positive");
        }
        saidRate = sourceSampleRate;
        targetRate = targetSampleRate;
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat in) throws UnhandledAudioFormatException {
        if (in.encoding != C.ENCODING_PCM_16BIT) throw new UnhandledAudioFormatException(in);
        channels = in.channelCount;
        // An HE-AAC file says 22.05 kHz and its decoder gives 44.1: by the file's word it would play at half the speed.
        filter = RateFilter.of(in.sampleRate > 0 ? in.sampleRate : saidRate, targetRate);
        begin();
        return new AudioFormat(targetRate, channels, in.encoding);
    }

    private void begin() {
        heldFrames = 0;
        firstFrame = 0;
        inFrames = 0;
        outFrames = 0;
        ended = false;
    }

    @Override
    public void queueInput(ByteBuffer input) {
        int frames = input.remaining() / (2 * channels);
        if (frames == 0 || ended) return;
        ShortBuffer in = input.asShortBuffer();
        if (inFrames == 0) {
            short[] first = new short[channels];
            in.duplicate().get(first);
            hold(first, filter.before);
            firstFrame = -filter.before;
        }
        room(frames);
        in.get(held, heldFrames * channels, frames * channels);
        heldFrames += frames;
        inFrames += frames;
        input.position(input.limit());
        long to = filter.outputsWithin(inFrames);
        if (to > outFrames) write(replaceOutputBuffer((int) (to - outFrames) * channels * 2), to);
        letGo();
    }

    @Override
    protected void onQueueEndOfStream() {
        if (ended || inFrames == 0) return;
        ended = true;
        long owed = filter.outputsOwed(inFrames);
        if (owed <= outFrames) return;
        hold(Arrays.copyOfRange(held, (heldFrames - 1) * channels, heldFrames * channels), filter.after + 1);
        write(endBuffer((int) (owed - outFrames) * channels * 2), owed);
    }

    /** Gives out the frames up to {@code to}. */
    private void write(ByteBuffer out, long to) {
        out.order(ByteOrder.nativeOrder());
        while (outFrames < to) {
            int at = (int) (filter.inputAt(outFrames) - firstFrame) - filter.before, place = filter.place(outFrames);
            for (int ch = 0; ch < channels; ch++) {
                out.putShort(filter.at(place, held, at * channels + ch, channels));
            }
            outFrames++;
        }
        out.flip();
    }

    private void letGo() {
        int gone = (int) Math.min(heldFrames, filter.inputAt(outFrames) - filter.before - firstFrame);
        if (gone <= 0) return;
        System.arraycopy(held, gone * channels, held, 0, (heldFrames - gone) * channels);
        heldFrames -= gone;
        firstFrame += gone;
    }

    private void hold(short[] frame, int times) {
        room(times);
        for (int i = 0; i < times; i++) System.arraycopy(frame, 0, held, heldFrames++ * channels, channels);
    }

    private void room(int frames) {
        int need = (heldFrames + frames) * channels;
        if (held.length < need) held = Arrays.copyOf(held, need + need / 2);
    }

    @Override
    protected void onFlush() {
        super.onFlush();
        begin();
    }

    @Override
    protected void onReset() {
        super.onReset();
        begin();
        held = new short[0];
    }
}
