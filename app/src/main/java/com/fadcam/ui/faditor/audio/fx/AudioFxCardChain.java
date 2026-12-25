package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * One clip's audio effect cards as ONE media3 processor: runs each switched-on card's processor
 * in the stack's order. Built by {@code AudioFxChainFactory} for preview and export alike.
 *
 * <p><b>Re-staffable live.</b> A preview player builds its chain once; a card added afterwards
 * must still be heard (the volume-gate lesson written up in {@code AudioFxChainFactory.build}).
 * {@link #setStack} hands over a snapshot from any thread; the audio thread picks it up at the
 * next buffer:</p>
 * <ul>
 *   <li>same cards in the same order (only knobs or on/off changed): values are pushed into the
 *       running processors, so a dragged knob never restarts an echo or empties the room;</li>
 *   <li>cards added, removed or reordered: the processors are rebuilt, configured to the live
 *       format and start silent.</li>
 * </ul>
 * <p>A switched-off card keeps its processor (so switching it back on does not restart its
 * neighbours) but the sound skips it. With no switched-on card the buffer is copied through
 * unchanged.</p>
 */
public final class AudioFxCardChain extends TailAudioProcessor {

    /** Snapshot waiting for the audio thread, or null. */
    @Nullable private volatile AudioFxStack pending;

    // Audio-thread state.
    @NonNull private AudioFxStack stack = new AudioFxStack();
    @NonNull private final List<AudioProcessor> processors = new ArrayList<>(); // parallel to cards; null = unknown type
    @Nullable private AudioFormat format;

    // ── where on the clip's own clock the sound is, for cards with keys (EQ-1b) ──

    private volatile long startMs;
    private volatile float sourceRate = 1f;
    @Nullable private volatile com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock streamClock;
    /** The playhead on the clip's clock, told every tick (the film and picture-in-picture preview); -1 = count samples. */
    private volatile long tickMs = -1;
    private long originMs;
    private boolean resync;
    /** Frames each processor has been given since the last flush: a card in front may hold some back. */
    private long[] fed = new long[0];
    private long arrived;

    /** Export: where on the clip's clock this piece starts. */
    public void setStartMs(long clipMs) { startMs = Math.max(0, clipMs); }

    /** Preview lane: where the sound resumes after a seek, as the volume curve is told. */
    public void setStreamClock(@Nullable com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock c) {
        streamClock = c;
        resync = c != null;
    }

    /** Samples here run on the source's clock; the keys are on the clip's (its speed is stretched after this). */
    public void setSourceRate(float rate) { sourceRate = rate > 0 ? rate : 1f; }

    /** The film's and a picture-in-picture's preview: the playhead on the clip's clock, every tick, as pan is. */
    public void tick(long clipMs) { tickMs = Math.max(0, clipMs); }

    private static float peak(@NonNull ByteBuffer b) {
        java.nio.ShortBuffer s = b.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer();
        int m = 0;
        for (int k = 0, n = s.remaining(); k < n; k++) m = Math.max(m, Math.abs(s.get(k)));
        return m / 32768f;
    }

    /** Whoever runs this chain says where its next buffer stands on the cards' clock (an adjustment layer's, SoundLayerChain). */
    void nextAt(double ms, double msPerFrame) {
        toldMs = ms;
        toldPer = msPerFrame;
        told = true;
    }

    /** The film's and a picture-in-picture's preview, before each buffer: its place on the clip's clock, at the clip's speed. */
    public void nextFrom(double clipMs, float speed) {
        AudioFormat f = format;
        if (f != null) nextAt(clipMs, com.fadcam.ui.faditor.model.PreviewClock.editorSpanExact(speed, 1000.0 / f.sampleRate));
    }

    private double toldMs, toldPer;
    private boolean told;

    /** Runs card {@code i} over {@code in} and gives what comes out; {@code in} itself where the card is not heard. */
    @NonNull
    private ByteBuffer drive(int i, @NonNull AudioProcessor p, @NonNull AudioFxCard c, @NonNull ByteBuffer in) {
        AudioFormat f = format;
        int frame = f == null ? 2 : 2 * f.channelCount;
        long frames = in.remaining() / frame;
        if (f == null || !c.hasKeys() && !c.hasStretch() && !(p instanceof GainCurveProcessor)) {
            p.queueInput(in);
            fed[i] += frames;
            return p.getOutput();
        }
        double per = told ? toldPer : tickMs >= 0 ? 0 : 1000.0 / f.sampleRate / sourceRate;
        double ms = told ? toldMs : tickMs >= 0 ? tickMs : startMs + originMs / (double) sourceRate + fed[i] * per;
        if (c.hasStretch()) {
            fed[i] += frames;
            return onStretch(i, p, c, in, ms, per);
        }
        if (p instanceof GainCurveProcessor) ((GainCurveProcessor) p).clock(ms, per);
        else if (p instanceof EqCardProcessor) ((EqCardProcessor) p).clock(c, ms, per);
        else if (p instanceof ToneProcessor) ((ToneProcessor) p).clock(c, ms, per);
        else AudioFxRunners.applyParams(p, c.at(ms + frames * per / 2));
        p.queueInput(in);
        fed[i] += frames;
        return p.getOutput();
    }

    /** How long a card on a stretch takes to come in, just before it, and to go, just after: all of the stretch is covered. */
    static final double MELT_MS = 6;
    /** How much of each card on a stretch is heard, where the chain only knows the playhead (a tick at a time). */
    private double[] heard = new double[0];

    /** How much of a card is heard at {@code ms}: 0 off its stretch, 1 on it. */
    static double onStretch(@NonNull AudioFxCard c, double ms) {
        return Math.max(0, Math.min(1, 1 + Math.min(ms - c.heardFrom, c.heardTo - ms) / MELT_MS));
    }

    /** W1-P014: the card between its ends, the sound as it came everywhere else, bit for bit. */
    @NonNull
    private ByteBuffer onStretch(int i, @NonNull AudioProcessor p, @NonNull AudioFxCard c, @NonNull ByteBuffer in, double ms, double per) {
        int ch = format.channelCount, frames = in.remaining() / (2 * ch);
        double step = 1000.0 / format.sampleRate / MELT_MS, want = onStretch(c, ms), g = heard[i];
        boolean off = per > 0 ? ms + frames * per <= c.heardFrom - MELT_MS || ms >= c.heardTo + MELT_MS : want == 0 && g == 0;
        if (off) {
            heard[i] = 0;
            return in;
        }
        java.nio.ShortBuffer dry = in.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer();
        p.queueInput(in);
        ByteBuffer out = p.getOutput();
        java.nio.ShortBuffer wet = out.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer();
        for (int f = 0, n = Math.min(frames, wet.remaining() / ch); f < n; f++) {
            g = per > 0 ? onStretch(c, ms + f * per) : g + Math.max(-step, Math.min(step, want - g));
            if (g >= 1) continue;
            for (int k = f * ch; k < (f + 1) * ch; k++) {
                short d = dry.get(k);
                wet.put(k, g <= 0 ? d : (short) Math.round(d + (wet.get(k) - d) * g));
            }
        }
        heard[i] = g;
        return out;
    }

    public AudioFxCardChain(@Nullable AudioFxStack stack) {
        if (stack != null) this.stack = stack.copy();
    }

    /** Hand over the clip's current cards. Copied here, so the caller may keep editing its own. */
    public void setStack(@Nullable AudioFxStack s) {
        pending = s == null ? new AudioFxStack() : s.copy();
    }

    /** The cards this chain is (or is about to start) running. For tests and diagnostics. */
    @NonNull
    public AudioFxStack stack() {
        AudioFxStack p = pending;
        return p != null ? p : stack;
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat)
            throws UnhandledAudioFormatException {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            // Inactive rather than a thrown format error: a preview sink running float audio
            // keeps playing, just without cards (export always hands 16-bit).
            format = null;
            return AudioFormat.NOT_SET;
        }
        format = inputAudioFormat;
        if (streamClock != null) {   // a flush may not follow as a fresh start: read the place again at the first buffer
            arrived = 0;
            originMs = 0;
            resync = true;
        }
        AudioFxStack p = pending;
        if (p != null) { stack = p; pending = null; }
        rebuild();
        return inputAudioFormat;
    }

    private void rebuild() {
        for (AudioProcessor p : processors) if (p != null) p.reset();
        processors.clear();
        for (AudioFxCard c : stack.cards()) {
            AudioProcessor p = AudioFxRunners.newProcessor(c.id);
            if (p != null) {
                AudioFxRunners.applyParams(p, c);
                if (format != null) {
                    try {
                        p.configure(format);
                        p.flush();
                    } catch (UnhandledAudioFormatException e) {
                        p = null;
                    }
                }
            }
            processors.add(p);
        }
        fed = new long[processors.size()];
        java.util.Arrays.fill(fed, arrived);
        heard = new double[processors.size()];
    }

    private void takePending() {
        AudioFxStack p = pending;
        if (p == null) return;
        pending = null;
        boolean sameShape = p.shape().equals(stack.shape());
        stack = p;
        if (sameShape && processors.size() == stack.size()) {
            for (int i = 0; i < processors.size(); i++) {
                AudioProcessor proc = processors.get(i);
                AudioFxCard c = stack.get(i);
                if (proc != null && c != null) AudioFxRunners.applyParams(proc, c);
            }
        } else {
            rebuild();
        }
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int remaining = inputBuffer.remaining();
        if (remaining == 0) return;
        if (resync) {
            resync = false;
            com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock clock = streamClock;
            long us = clock == null ? C.TIME_UNSET : clock.nextInputClipUs();
            originMs = us == C.TIME_UNSET || us < 0 ? 0 : us / 1000;
        }
        takePending();
        AudioFormat now = format;
        if (now != null) arrived += remaining / (2 * now.channelCount);
        ByteBuffer out = inputBuffer;
        for (int i = 0; i < processors.size(); i++) {
            AudioProcessor p = processors.get(i);
            AudioFxCard c = stack.get(i);
            if (p == null || c == null) continue;
            if (!c.enabled) {   // switched on again while it plays, it is still where the sound is
                if (now != null) fed[i] += out.remaining() / (2 * now.channelCount);
                continue;
            }
            if (out.remaining() == 0) break;
            out = drive(i, p, c, out);
            EqLive l = c.live;
            if (l != null && l.watched()) {
                l.heard(peak(out));
                l.fed = System.nanoTime();
            }
        }
        ByteBuffer o = replaceOutputBuffer(out.remaining());
        o.order(ByteOrder.nativeOrder());
        o.put(out);
        if (out == inputBuffer) inputBuffer.position(inputBuffer.limit());
        o.flip();
    }

    /**
     * The end of the sound: a card that holds some of it back (the EQ in Linear phase) plays that out, through the cards
     * after it. An echo's or a room's own tail is still cut at the clip's end, as before.
     */
    @Override
    protected void onQueueEndOfStream() {
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < processors.size(); i++) {
            AudioProcessor p = processors.get(i);
            AudioFxCard c = stack.get(i);
            if (p == null || c == null || !c.enabled) continue;
            byte[] held = all.toByteArray();
            all.reset();
            if (held.length > 0) {
                p.queueInput(ByteBuffer.wrap(held).order(ByteOrder.nativeOrder()));
                drain(p, all);
            }
            p.queueEndOfStream();
            drain(p, all);
        }
        if (all.size() == 0) return;
        ByteBuffer o = endBuffer(all.size());
        o.order(ByteOrder.nativeOrder());
        o.put(all.toByteArray());
        o.flip();
    }

    private static void drain(@NonNull AudioProcessor p, @NonNull java.io.ByteArrayOutputStream into) {
        ByteBuffer b = p.getOutput();
        byte[] x = new byte[b.remaining()];
        b.get(x);
        into.write(x, 0, x.length);
    }

    @Override
    protected void onFlush() {
        super.onFlush();
        com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock clock = streamClock;
        if (clock != null && clock.carriesOn()) {
            // A speed nudge, not a seek: the cards go on as they were. Only one that has just played out what it held
            // back (the EQ in Linear phase, at the drain before this) has to fill up again.
            for (AudioProcessor p : processors) if (p instanceof EqCardProcessor && ((EqCardProcessor) p).holdsBack()) p.flush();
            return;
        }
        takePending();
        for (AudioProcessor p : processors) if (p != null) p.flush();
        java.util.Arrays.fill(fed, 0);
        java.util.Arrays.fill(heard, 0);
        arrived = 0;
        originMs = 0;
        resync = streamClock != null;
    }

    @Override
    protected void onReset() {
        super.onReset();
        for (AudioProcessor p : processors) if (p != null) p.reset();
        processors.clear();
        format = null;
    }
}
