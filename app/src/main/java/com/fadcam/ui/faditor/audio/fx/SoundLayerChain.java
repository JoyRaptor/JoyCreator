package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * GEN-1: adjustment layers for sound (owner ruling 12-21: "audio adjustment layers apply their cards to all sound beneath").
 * Last in every sound's own chain, after its volume: it runs the cards of the layers above it while each layer lasts.
 *
 * <p><b>Why on each sound and not on their mix.</b> An EQ, an echo and a room are linear: done to each sound and then added
 * up they give the same as done to the sum (SoundLayerTest). So a layer is heard live in the preview, whose sounds play in
 * separate players, and the export needs no extra pass. A Tone makes a sound of its own, which would be made once per
 * sound beneath, so it is not offered on a layer and is skipped here.</p>
 *
 * <p>The cards come in and go out over 5 ms at the layer's ends. The sound is on the timeline's clock: counted sample by
 * sample from where the piece starts (export, sound lanes), or told by the playhead (the film's and a picture-in-picture's
 * preview, as their pan is).</p>
 */
public final class SoundLayerChain extends BaseAudioProcessor {

    /** One layer's cards and when they are heard, on the timeline's clock. */
    public static final class Span {
        @NonNull public final AudioFxStack cards;
        public final long startMs, endMs;
        /** Where the cards' own clock (their keys) reads 0. */
        public final long keysFromMs;

        public Span(@NonNull AudioFxStack cards, long startMs, long endMs, long keysFromMs) {
            this.cards = cards;
            this.startMs = startMs;
            this.endMs = endMs;
            this.keysFromMs = keysFromMs;
        }

        /** A hair of slack, so a sample that falls on the edge falls the same way whatever the piece counts from. */
        boolean covers(double ms) { return ms + 1e-4 >= startMs && ms + 1e-4 < endMs; }

        @Override public boolean equals(Object o) {
            return o instanceof Span && ((Span) o).startMs == startMs && ((Span) o).endMs == endMs
                    && ((Span) o).keysFromMs == keysFromMs && ((Span) o).cards.equals(cards);
        }

        @Override public int hashCode() { return (int) (startMs * 31 + endMs); }
    }

    private static final class Live {
        Span span;
        final AudioFxCardChain chain;
        /** How much of the cards is heard now, 0..1. */
        float in;
        boolean running;

        Live(Span s) {
            span = s;
            chain = new AudioFxCardChain(s.cards);
        }
    }

    @NonNull private final Supplier<List<Span>> layers;
    /** The playhead on the timeline; null = count samples. */
    @Nullable private final LongSupplier playhead;
    private volatile long startMs;
    private volatile float sourceRate = 1f;
    @Nullable private volatile com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock streamClock;

    @Nullable private List<Span> shown;
    @NonNull private List<Live> live = new ArrayList<>();
    @Nullable private AudioFormat format;
    private long frames, originMs;
    private boolean resync;

    public SoundLayerChain(@NonNull Supplier<List<Span>> layers, @Nullable LongSupplier playhead) {
        this.layers = layers;
        this.playhead = playhead;
    }

    /** A piece of the export that starts at {@code timelineMs}. */
    @NonNull
    public static SoundLayerChain fixed(@NonNull List<Span> spans, long timelineMs) {
        SoundLayerChain c = new SoundLayerChain(() -> spans, null);
        c.startMs = timelineMs;
        return c;
    }

    /** Preview lane: where its sound stands on the timeline, its speed, and where it resumes after a seek. */
    public void place(long timelineMs, float rate, @Nullable com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock clock) {
        startMs = timelineMs;
        sourceRate = rate > 0 ? rate : 1f;
        streamClock = clock;
        resync = clock != null;
    }

    @Override protected AudioFormat onConfigure(AudioFormat f) {
        if (f.encoding != C.ENCODING_PCM_16BIT) {
            format = null;
            return AudioFormat.NOT_SET;
        }
        format = f;
        shown = null;
        if (streamClock != null) startOver();   // a flush may not follow as a fresh start
        return f;
    }

    /** Keep a layer's running cards when only their knobs or its ends changed; a dragged point must not restart an echo. */
    private void take() {
        List<Span> now = layers.get();
        if (now == shown) return;
        List<Live> next = new ArrayList<>();
        for (int i = 0; i < now.size(); i++) {
            Span s = now.get(i);
            Live l = i < live.size() && live.get(i).span.cards.shape().equals(s.cards.shape()) ? live.get(i) : new Live(s);
            if (l.span != s) l.chain.setStack(s.cards);
            l.span = s;
            if (!next.contains(l)) next.add(l);
        }
        live = next;
        shown = now;
    }

    @Override public void queueInput(ByteBuffer input) {
        int bytes = input.remaining();
        if (bytes == 0) return;
        if (resync) {
            resync = false;
            com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock clock = streamClock;
            long us = clock == null ? C.TIME_UNSET : clock.nextInputClipUs();
            originMs = us == C.TIME_UNSET || us < 0 ? 0 : us / 1000;
        }
        take();
        ByteBuffer out = replaceOutputBuffer(bytes);
        out.order(ByteOrder.nativeOrder());
        AudioFormat f = format;
        if (live.isEmpty() || f == null) {
            if (f != null) frames += bytes / (2 * f.channelCount);
            out.put(input).flip();
            return;
        }
        int ch = f.channelCount, n = bytes / (2 * ch);
        short[] x = new short[n * ch];
        input.order(ByteOrder.nativeOrder()).asShortBuffer().get(x);
        input.position(input.limit());
        double per = playhead != null ? 0 : 1000.0 / f.sampleRate / sourceRate;
        double at = playhead != null ? playhead.getAsLong() : startMs + (originMs + frames * 1000.0 / f.sampleRate) / sourceRate;
        float step = 1f / Math.max(1, Math.round(0.005f * f.sampleRate));
        for (Live l : live) x = through(l, x, n, ch, at, per, step, f);
        frames += n;
        out.asShortBuffer().put(x);
        out.limit(n * ch * 2);
    }

    /** One layer: only the stretch it covers, and the 5 ms after, goes through its cards. */
    private static short[] through(Live l, short[] x, int n, int ch, double at, double per, float step, AudioFormat f) {
        for (int i = 0; i < n; ) {
            // the next stretch that is wholly in or wholly out
            boolean covered = l.span.covers(at + i * per);
            int end = i + 1;
            while (end < n && l.span.covers(at + end * per) == covered) end++;
            if (!covered && l.in <= 0) {
                if (l.running) { l.running = false; l.chain.reset(); }
                i = end;
                continue;
            }
            if (!covered) end = Math.min(end, i + (int) Math.ceil(l.in / step));   // the way out
            if (!l.running) {
                try { l.chain.configure(f); } catch (UnhandledAudioFormatException e) { return x; }
                l.chain.flush();
                l.running = true;
            }
            ByteBuffer b = ByteBuffer.allocateDirect((end - i) * ch * 2).order(ByteOrder.nativeOrder());
            b.asShortBuffer().put(x, i * ch, (end - i) * ch);
            l.chain.nextAt(at + i * per - l.span.keysFromMs, per);
            l.chain.queueInput(b);
            ShortBuffer wet = l.chain.getOutput().order(ByteOrder.nativeOrder()).asShortBuffer();
            for (int k = i; k < end && wet.remaining() >= ch; k++) {
                l.in = covered ? Math.min(1f, l.in + step) : Math.max(0f, l.in - step);
                float mix = l.in * l.in * (3 - 2 * l.in);   // eased, so not even a low note shows a corner
                for (int c = 0; c < ch; c++) {
                    short w = wet.get(), d = x[k * ch + c];
                    x[k * ch + c] = l.in >= 1f ? w : (short) Math.round(d + (w - d) * mix);
                }
            }
            i = end;
        }
        return x;
    }

    @Override protected void onFlush() {
        com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock clock = streamClock;
        if (clock != null && clock.carriesOn()) return;   // a speed nudge, not a seek: an echo goes on ringing
        startOver();
    }

    private void startOver() {
        frames = 0;
        originMs = 0;
        resync = streamClock != null;
        for (Live l : live) {
            l.in = 0;
            if (l.running) l.chain.reset();
            l.running = false;
        }
    }

    @Override protected void onReset() {
        startOver();
        live = new ArrayList<>();
        shown = null;
    }

    /** A layer's cards as they are run: the switched-on linear ones, with nothing that holds sound back. */
    @NonNull
    public static AudioFxStack runnable(@NonNull AudioFxStack cards) {
        AudioFxStack s = cards.copy();
        for (int i = s.size() - 1; i >= 0; i--) {
            AudioFxCard c = s.get(i);
            if (c == null || c.type() == null || AudioFxTypes.TONE.equals(c.id)) s.remove(i);
            else if (AudioFxTypes.EQ.equals(c.id)) c.set("linear", 0);
        }
        return s;
    }

    @NonNull public static List<Span> none() { return Collections.emptyList(); }
}
