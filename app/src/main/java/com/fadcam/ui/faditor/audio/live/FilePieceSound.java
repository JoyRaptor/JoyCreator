package com.fadcam.ui.faditor.audio.live;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.audio.AudioProcessingPipeline;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.transformer.PieceReader;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.audio.bus.SoundLayers;
import com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory;
import com.fadcam.ui.faditor.audio.fx.SoundLayerChain;
import com.fadcam.ui.faditor.export.PieceSpan;
import com.fadcam.ui.faditor.export.VolumeAudioProcessor;
import com.fadcam.ui.faditor.model.AudioClip;
import com.google.common.collect.ImmutableList;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * A piece of a sound clip for the preview's mixer: read ahead as the export reads it ({@link PieceReader}) and kept dry; its
 * steps (speed, voice, cards, volume, pan, the layers above, in the export's order) run when the mixer takes it, so a knob is
 * heard at once. {@link #add}, {@link #skip}, {@link #has} and {@link #close} come from the mixer's thread.
 */
@OptIn(markerClass = UnstableApi.class)
class FilePieceSound implements PieceSound, PieceReader.Sink {
    private static final String TAG = "FilePieceSound";
    /** Half a second of 48 kHz stereo. */
    private static final int KEEPS = 48_000 * 2 * 2 / 2;

    /** What all pieces share. */
    static final class Tools {
        final Context context;
        final MediaSource.Factory sources;
        final Handler open;
        final Looper read;
        final Gate gate;
        final Trouble trouble;

        Tools(Context context, MediaSource.Factory sources, Handler open, Looper read, Gate gate, Trouble trouble) {
            this.context = context;
            this.sources = sources;
            this.open = open;
            this.read = read;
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
    @Nullable private PieceReader reader;   // opening thread
    private volatile boolean closed, ended;
    private volatile long needBytes = Long.MAX_VALUE;
    private long cameBytes;   // reading thread

    // the dry sound: written by the reading thread, taken by the mixer's
    private final byte[] ring = new byte[KEEPS];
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

    FilePieceSound(@NonNull Tools tools, @NonNull LanePiece piece, long skip) {
        this.tools = tools;
        spec = (LaneSpec) piece.what;
        skipped = skip;
        belongsTo(piece);
        final LaneSpec s = spec;
        tools.open.post(() -> {
            if (closed) return;
            try {
                long fromUs = s.inMs * 1000 + Math.round(skip * (1e6 / LaneMixer.RATE) * s.speed);
                MediaItem item = new MediaItem.Builder().setUri(s.uri).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionUs(fromUs).setEndPositionUs(Math.max(fromUs + 1000, s.outMs * 1000)).build()).build();
                reader = new PieceReader(tools.context, item, tools.sources, tools.open.getLooper(), tools.read, this);
            } catch (RuntimeException e) { end(e); }
        });
    }

    // ── from the reader ──

    @Override public void format(int rate, int channels) {
        synchronized (ring) {
            this.rate = rate;
            this.channels = channels;
        }
    }

    @Override public boolean room(int bytes) {
        if (cameBytes >= needBytes) { end(null); return false; }
        synchronized (ring) { return !closed && ring.length - held >= bytes; }
    }

    @Override public void sound(@NonNull ByteBuffer pcm) {
        synchronized (ring) {
            int n = Math.min(pcm.remaining(), ring.length - held);
            if (n < pcm.remaining()) FLog.w(TAG, "a packet did not fit: " + pcm.remaining());
            int at = (head + held) % ring.length, first = Math.min(n, ring.length - at);
            pcm.get(ring, at, first);
            pcm.get(ring, 0, n - first);
            held += n;
            cameBytes += n;
        }
    }

    @Override public void end(@Nullable Exception why) {
        if (ended) return;
        ended = true;
        if (why != null && !closed) tools.trouble.cannotPlay(spec.clip, why);
        letGo();
    }

    private void letGo() {
        tools.open.post(() -> {
            if (reader != null) reader.release();
            reader = null;
        });
    }

    // ── for the mixer ──

    @Override public boolean reading() { return !ended && !closed; }

    @Override public void belongsTo(@NonNull LanePiece piece) {
        LaneSpec now = (LaneSpec) piece.what;
        boolean other = now.clip != spec.clip;
        spec = now;
        endFrame = piece.from + piece.length;
        needed();
        if (other) refresh();
    }

    private volatile long endFrame;

    /** No more is read than what plays, and a little for steps that look ahead. */
    private void needed() {
        int r, c;
        synchronized (ring) { r = rate; c = channels; }
        if (r > 0) needBytes = Math.max(0, (long) ((endFrame - skipped) / (double) LaneMixer.RATE * r * spec.speed) + r / 4) * c * 2;
    }

    /** The clip's knobs as they are now. Any thread, as the lane players do it. */
    void refresh() {
        List<AudioProcessor> l = chain;
        if (l != null) AudioFxChainFactory.refreshLaneChain(l, spec.clip);
    }

    @NonNull AudioClip clip() { return spec.clip; }

    @Override public boolean has(int frames) {
        if (ended) return true;
        synchronized (ring) { return rate > 0 && held >= Math.min(ring.length * 3L / 4, (long) ((double) frames / LaneMixer.RATE * rate * spec.speed) * channels * 2); }
    }

    @Override public int skip(int frames) { return take(null, 0, frames); }

    @Override public int add(float[] into, int at, int frames) { return take(into, at, frames); }

    private int take(@Nullable float[] into, int at, int frames) {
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
                if (!ended) return 0;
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

    private boolean waiting() { synchronized (ring) { return held > 0; } }

    private boolean begin() {
        int r, c;
        synchronized (ring) { r = rate; c = channels; }
        if (r <= 0) return false;
        needed();
        LaneSpec s = spec;
        long inMs = skipped * 1000 / LaneMixer.RATE, local = s.localMs + inMs;
        List<AudioProcessor> l = new ArrayList<>(AudioFxChainFactory.buildPreviewLaneChain(s.clip, r, LaneMixer.RATE,
                com.fadcam.ui.faditor.tools.AudioDrawerTabs.fxChainBypassed, s.clip.isVoiceFxEnabled()));
        for (AudioProcessor p : l) if (p instanceof VolumeAudioProcessor) ((VolumeAudioProcessor) p).setEnvelopeStartMs(local);
        AudioFxChainFactory.startCardsAt(l, local);
        PieceSpan.addTo(l, s.speed, s.fit, 0);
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
            end(null);
            return false;
        }
    }

    /** A hundredth of a second of the dry sound. */
    private boolean fetch() {
        synchronized (ring) {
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
            float to = tools.gate.of(spec.clip), from = Float.isNaN(gain) ? to : gain;
            for (int i = 0; i < n; i++) {
                float g = (from + (to - from) * (i + 1) / n) / 32768f;
                for (int in = 0; in < c; in++) {
                    float v = x.get(i * c + in) * g;
                    into[(at + i) * 2] += v * toStereo.getMixingCoefficient(in, 0);
                    into[(at + i) * 2 + 1] += v * toStereo.getMixingCoefficient(in, 1);
                }
            }
            gain = to;
        }
        wet.position(wet.position() + n * 2 * c);
        return n;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        if (!ended) { ended = true; letGo(); }
        if (steps != null) steps.reset();
    }
}
