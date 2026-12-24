package com.fadcam.ui.faditor.audio.live;


import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessingPipeline;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.util.UnstableApi;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.audio.bus.SoundLayers;
import com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory;
import com.fadcam.ui.faditor.audio.fx.CleanPatchProcessor;
import com.fadcam.ui.faditor.audio.fx.SoundLayerChain;
import com.fadcam.ui.faditor.export.PieceSpan;
import com.fadcam.ui.faditor.export.VolumeAudioProcessor;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.google.common.collect.ImmutableList;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * A piece of a sound clip for the preview's mixer: read ahead as the export reads it ({@link SourceReaders}) and kept dry; its
 * steps (speed, voice, cards, volume, pan, the layers above, in the export's order) run when the mixer takes it, so a knob is
 * heard at once. {@link #add}, {@link #skip}, {@link #has} and {@link #close} come from the mixer's thread.
 */
@OptIn(markerClass = UnstableApi.class)
class FilePieceSound implements PieceSound, SourceRun.Feed {
    private static final String TAG = "FilePieceSound";
    /** What is read ahead, in ms. */
    private static final int KEEPS_MS = 1_100;

    /** What all pieces share. */
    static final class Tools {
        final SourceReaders readers;
        final Gate gate;
        final Trouble trouble;

        Tools(SourceReaders readers, Gate gate, Trouble trouble) {
            this.readers = readers;
            this.gate = gate;
            this.trouble = trouble;
        }
    }

    /** How loud a clip's lane is now, over the clip's own level: 0 muted, else its group's volume. */
    interface Gate { float of(@NonNull AudioClip clip); }

    interface Trouble { void cannotPlay(@NonNull AudioClip clip, @NonNull Exception why); }

    private final Tools tools;
    private volatile LaneSpec spec;
    private final long skipped;
    private final long fromUs;
    private volatile boolean closed, ended;
    private volatile long endFrame, needBytes = Long.MAX_VALUE;
    private volatile long cameBytes;   // written by the reading thread

    // the dry sound: written by the reading thread, taken by the mixer's
    private final Object lock = new Object();
    private byte[] ring = new byte[0];
    private int head, held;
    private int rate, channels;

    // the mixer's thread
    @Nullable private AudioProcessingPipeline steps;
    @Nullable private volatile List<AudioProcessor> chain;
    private ByteBuffer dry = ByteBuffer.allocateDirect(0), wet = AudioProcessor.EMPTY_BUFFER;
    private AudioProcessor.AudioFormat wetFormat = AudioProcessor.AudioFormat.NOT_SET;
    @Nullable private ChannelMixingMatrix toStereo;
    private boolean told;
    private float gain = Float.NaN;
    private long given;

    FilePieceSound(@NonNull Tools tools, @NonNull LanePiece piece, long skip) {
        this.tools = tools;
        spec = (LaneSpec) piece.what;
        skipped = skip;
        fromUs = spec.inMs * 1000 + PreviewClock.mediaSpanRound(spec.speed, skip * (1e6 / LaneMixer.RATE));
        endFrame = piece.from + piece.length;
        tools.readers.give(spec.uri, this);
    }

    // ── from the reader ──

    @Override public long fromUs() { return fromUs; }

    @Override public boolean full() { return closed || ended || cameBytes >= needBytes; }

    @Override public boolean room(int bytes) { synchronized (lock) { return ring.length == 0 || ring.length - held >= bytes; } }

    @Override public void begins(int rate, int channels) {
        synchronized (lock) {
            this.rate = rate;
            this.channels = channels;
            ring = new byte[(int) ((long) rate * KEEPS_MS / 1000) * channels * 2];
        }
        needed();
    }

    @Override public int take(byte[] pcm, int fromFrame, int frames) {
        int frame = channels * 2, n = (int) Math.min(frames, (needBytes - cameBytes + frame - 1) / frame) * frame;
        synchronized (lock) {
            if (n > ring.length - held) {   // what the reader had kept comes at once
                byte[] more = new byte[(held + n) / frame * frame + ring.length / 4 / frame * frame];
                int part = Math.min(held, ring.length - head);
                System.arraycopy(ring, head, more, 0, part);
                System.arraycopy(ring, 0, more, part, held - part);
                ring = more;
                head = 0;
            }
            int at = (head + held) % ring.length, first = Math.min(n, ring.length - at);
            System.arraycopy(pcm, fromFrame * frame, ring, at, first);
            System.arraycopy(pcm, fromFrame * frame + first, ring, 0, n - first);
            held += n;
            cameBytes += n;
        }
        if (cameBytes >= needBytes) ended = true;
        return n / frame;
    }

    @Override public void over(@Nullable Exception why) {
        if (ended) return;
        ended = true;
        if (why != null && !closed) tools.trouble.cannotPlay(spec.clip, why);
    }

    // ── for the mixer ──

    /** Also done when it was cut shorter than what it has: what comes after it must not wait. */
    @Override public boolean reading() { return !full(); }

    @Override public void belongsTo(@NonNull LanePiece piece) {
        LaneSpec now = (LaneSpec) piece.what;
        boolean other = now.clip != spec.clip;
        spec = now;
        endFrame = piece.from + piece.length;
        needed();
        if (other) refresh();
    }

    /** No more is read than what plays, and a little for steps that look ahead. */
    private void needed() {
        int r, c;
        synchronized (lock) { r = rate; c = channels; }
        if (r > 0) needBytes = Math.max(0, source(endFrame - skipped, r) + r / 4) * c * 2;
    }

    /** How many samples of the source {@code frames} of the mix take. */
    private long source(long frames, int rate) { return PreviewClock.mediaSpanRound(spec.speed * (double) spec.fit, frames * (double) rate / LaneMixer.RATE); }

    /** The clip's knobs as they are now. Any thread, as the lane players do it. */
    void refresh() {
        List<AudioProcessor> l = chain;
        if (l != null) AudioFxChainFactory.refreshLaneChain(l, spec.clip);
    }

    @NonNull AudioClip clip() { return spec.clip; }

    @Override public boolean has(int frames) {
        if (full()) return true;
        synchronized (lock) { return rate > 0 && held >= Math.min(ring.length * 3L / 4, source(frames, rate) * channels * 2); }
    }

    @Override public int skip(int frames) { return run(null, 0, frames); }

    @Override public int add(float[] into, int at, int frames) { return run(into, at, frames); }

    private int run(@Nullable float[] into, int at, int frames) {
        if (steps == null && !begin()) return ended && !waiting() ? -1 : 0;
        for (int turn = 0; turn < 400; turn++) {
            if (wet.hasRemaining()) return give(into, at, frames);
            AudioProcessingPipeline p = steps;
            if (p.isOperational()) {
                wet = p.getOutput();
                if (wet.hasRemaining()) continue;
                if (p.isEnded()) return -1;
            }
            if (!dry.hasRemaining() && !fetch()) {
                if (!full()) return 0;
                if (!p.isOperational()) return -1;
                if (told) return -1;
                told = true;
                p.queueEndOfStream();
                continue;
            }
            if (p.isOperational()) p.queueInput(dry);
            else { wet = dry; }
        }
        return 0;
    }

    private boolean waiting() { synchronized (lock) { return held > 0; } }

    private boolean begin() {
        int r, c;
        synchronized (lock) { r = rate; c = channels; }
        if (r <= 0) return false;
        LaneSpec s = spec;
        long inMs = skipped * 1000 / LaneMixer.RATE, local = s.localMs + inMs;
        List<AudioProcessor> l = new ArrayList<>(AudioFxChainFactory.buildPreviewLaneChain(s.clip, r, LaneMixer.RATE,
                com.fadcam.ui.faditor.tools.AudioDrawerTabs.fxChainBypassed, s.clip.isVoiceFxEnabled()));
        for (AudioProcessor p : l) if (p instanceof VolumeAudioProcessor) ((VolumeAudioProcessor) p).setEnvelopeStartMs(local);
        AudioFxChainFactory.startCardsAt(l, local);
        PieceSpan.addTo(l, s.speed, s.fit, 0);
        for (int i = 0; i < l.size(); i++) {
            if (!(l.get(i) instanceof CleanPatchProcessor)) continue;   // cleaned stretches, on the recording itself: before its speed
            CleanPatchProcessor clean = (CleanPatchProcessor) l.remove(i);
            clean.setStartMs(fromUs / 1000.0);
            l.add(0, clean);
            break;
        }
        SoundLayerChain layers = new SoundLayerChain(SoundLayers.Preview::beneathAll, null);
        layers.place(s.editorMs + inMs, 1f, null);
        l.add(layers);
        try {
            AudioProcessingPipeline p = new AudioProcessingPipeline(ImmutableList.copyOf(l));
            wetFormat = p.configure(new AudioProcessor.AudioFormat(r, c, C.ENCODING_PCM_16BIT));
            p.flush();
            toStereo = wetFormat.channelCount <= 2 ? ChannelMixingMatrix.createForConstantGain(wetFormat.channelCount, 2) : ChannelMixingMatrix.createForConstantPower(wetFormat.channelCount, 2);
            steps = p;
            chain = l;
            return true;
        } catch (AudioProcessor.UnhandledAudioFormatException | RuntimeException e) {
            closed = true;
            tools.trouble.cannotPlay(s.clip, e);
            ended = true;
            return false;
        }
    }

    /** A hundredth of a second of the dry sound. */
    private boolean fetch() {
        synchronized (lock) {
            int n = Math.min(held, rate / 100 * channels * 2);
            if (n <= 0) return false;
            if (dry.capacity() < n) dry = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());
            dry.clear();
            int first = Math.min(n, ring.length - head);
            dry.put(ring, head, first).put(ring, 0, n - first).flip();
            head = (head + n) % ring.length;
            held -= n;
            return true;
        }
    }

    private int give(@Nullable float[] into, int at, int frames) {
        int c = wetFormat.channelCount, n = Math.min(frames, wet.remaining() / (2 * c));
        if (n <= 0) { wet.position(wet.limit()); return 0; }
        if (into != null) {
            ShortBuffer x = wet.order(ByteOrder.nativeOrder()).asShortBuffer();
            LaneSpec s = spec;
            long here = skipped + given;
            boolean joins = com.fadcam.ui.faditor.sound.JoinRamp.touches(here, n, LaneMixer.RATE, s.softIn, s.softOut, s.frames);
            float to = tools.gate.of(s.clip), from = Float.isNaN(gain) ? to : gain;
            for (int i = 0; i < n; i++) {
                float g = (from + (to - from) * (i + 1) / n) / 32768f;
                if (joins) g *= com.fadcam.ui.faditor.sound.JoinRamp.at(here + i, LaneMixer.RATE, s.softIn, s.softOut, s.frames);
                for (int in = 0; in < c; in++) {
                    float v = x.get(i * c + in) * g;
                    into[(at + i) * 2] += v * toStereo.getMixingCoefficient(in, 0);
                    into[(at + i) * 2 + 1] += v * toStereo.getMixingCoefficient(in, 1);
                }
            }
            gain = to;
        }
        wet.position(wet.position() + n * 2 * c);
        given += n;
        return n;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        if (!ended) tools.readers.take(this);
        ended = true;
        if (steps != null) steps.reset();
    }
}
