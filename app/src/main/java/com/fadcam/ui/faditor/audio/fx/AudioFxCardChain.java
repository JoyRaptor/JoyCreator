package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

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
public final class AudioFxCardChain extends BaseAudioProcessor {

    /** Snapshot waiting for the audio thread, or null. */
    @Nullable private volatile AudioFxStack pending;

    // Audio-thread state.
    @NonNull private AudioFxStack stack = new AudioFxStack();
    @NonNull private final List<AudioProcessor> processors = new ArrayList<>(); // parallel to cards; null = unknown type
    @Nullable private AudioFormat format;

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
        AudioFxStack p = pending;
        if (p != null) { stack = p; pending = null; }
        rebuild();
        return inputAudioFormat;
    }

    private void rebuild() {
        for (AudioProcessor p : processors) if (p != null) p.reset();
        processors.clear();
        for (AudioFxCard c : stack.cards()) {
            AudioProcessor p = AudioFxTypes.newProcessor(c.id);
            if (p != null) {
                AudioFxTypes.applyParams(p, c);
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
                if (proc != null && c != null) AudioFxTypes.applyParams(proc, c);
            }
        } else {
            rebuild();
        }
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int remaining = inputBuffer.remaining();
        if (remaining == 0) return;
        takePending();
        ByteBuffer out = inputBuffer;
        for (int i = 0; i < processors.size(); i++) {
            AudioProcessor p = processors.get(i);
            AudioFxCard c = stack.get(i);
            if (p == null || c == null || !c.enabled) continue;
            if (out.remaining() == 0) break;
            p.queueInput(out);
            out = p.getOutput();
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
        ByteBuffer o = replaceOutputBuffer(all.size());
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
        takePending();
        for (AudioProcessor p : processors) if (p != null) p.flush();
    }

    @Override
    protected void onReset() {
        for (AudioProcessor p : processors) if (p != null) p.reset();
        processors.clear();
        format = null;
    }
}
