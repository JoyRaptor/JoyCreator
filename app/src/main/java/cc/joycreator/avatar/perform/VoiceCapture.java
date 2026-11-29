package cc.joycreator.avatar.perform;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What the microphone heard during one recording pass, and the stretches of the pass in which the Mic was on (P17: the
 * voice kept with a take). Pure: the room feeds it blocks of sound from the microphone's thread and the Mic's state from
 * its frames; {@link #finish} lays the stretches over the take's old voice with {@link TakeVoice#compose}.
 *
 * <p>The heard sound is placed by the clock, not by counting blocks, so a gap (the Mic switched on mid-pass, a late
 * block) leaves silence and the sound's time stays the pass's time.</p>
 */
public final class VoiceCapture {
    private final Object lock = new Object();
    private boolean active;
    private long startNs;
    private float[] buf = new float[0];
    private int filled, rate = 16000;
    private final List<TakeVoice.Stretch> stretches = new ArrayList<>();
    private double openPh = Double.NaN, openT;

    /** A pass begins: forget the last one. */
    public void begin(long nowNs) {
        synchronized (lock) {
            active = true;
            startNs = nowNs;
            buf = new float[0];
            filled = 0;
            stretches.clear();
            openPh = Double.NaN;
        }
    }

    public boolean active() {
        synchronized (lock) {
            return active;
        }
    }

    /** A block of sound just read (any thread). {@code samples} is only valid during the call. */
    public void block(short[] samples, int n, int sampleRate, long nowNs) {
        synchronized (lock) {
            if (!active || n <= 0 || sampleRate <= 0) return;
            rate = sampleRate;
            double endT = (nowNs - startNs) / 1e9;
            int at = Math.max(filled, (int) Math.round((endT - n / (double) sampleRate) * sampleRate));
            if (at + n > buf.length) buf = Arrays.copyOf(buf, Math.max(at + n, buf.length * 2));
            for (int i = 0; i < n; i++) buf[at + i] = samples[i] / 32768f;
            filled = at + n;
        }
    }

    /** The Mic is on or off right now, at take time {@code ph} (the main thread, every frame of the pass). */
    public void mic(boolean on, double ph, long nowNs) {
        synchronized (lock) {
            if (!active) return;
            if (on && Double.isNaN(openPh)) {
                openPh = ph;
                openT = (nowNs - startNs) / 1e9;
            } else if (!on && !Double.isNaN(openPh)) {
                stretches.add(new TakeVoice.Stretch(openPh, ph, openT));
                openPh = Double.NaN;
            }
        }
    }

    /** Was the voice on at all in this pass? (Without it the take's voice is left alone.) */
    public boolean heardAnything() {
        synchronized (lock) {
            return !stretches.isEmpty() || !Double.isNaN(openPh);
        }
    }

    /**
     * The pass is over at take time {@code endPh}: the voice for the whole take, the old one with this pass's stretches over it.
     * Null when the pass had no voice and there is no old one.
     */
    public Wav.Pcm finish(double takeSeconds, Wav.Pcm old, double endPh) {
        synchronized (lock) {
            if (!Double.isNaN(openPh)) {
                stretches.add(new TakeVoice.Stretch(openPh, endPh, openT));
                openPh = Double.NaN;
            }
            active = false;
            Wav.Pcm heard = filled == 0 ? null : new Wav.Pcm(rate, Arrays.copyOf(buf, filled));
            return TakeVoice.compose(takeSeconds, old, new ArrayList<>(stretches), heard);
        }
    }

    /** Leave the pass without keeping anything (the pass was taken back or abandoned). */
    public void cancel() {
        synchronized (lock) {
            active = false;
        }
    }
}
