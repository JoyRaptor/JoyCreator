package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/**
 * GEN-1: the Tone card. It makes a sound of its own (sine, triangle, square, saw, white or pink noise) and lays it over
 * the clip; {@code cover} turns the clip's own sound down under it, so at 1 only the tone is left (a bleep).
 *
 * <ul>
 *   <li>Pitch, volume and cover follow the card's keys, read every 16 samples from the clip's own clock, so a key is
 *       heard exactly where it stands. Without keys a moved knob glides for about 12 ms instead of clicking.</li>
 *   <li>Square and saw have their corners rounded by a sample (polyBLEP), so high notes do not whistle.</li>
 *   <li>At volume 0 and cover 0 the clip passes untouched, bit for bit.</li>
 * </ul>
 */
public final class ToneProcessor extends BaseAudioProcessor {
    public static final int SINE = 0, TRIANGLE = 1, SQUARE = 2, SAW = 3, WHITE = 4, PINK = 5, WAVES = AudioFxTypes.TONE_WAVES;
    static final int BLOCK = 16;
    /** Every wave about as loud as the sine at the same volume. */
    private static final float[] EVEN = {1f, 1.2f, 0.7f, 1.15f, 0.92f, 2.6f};

    private volatile AudioFxCard card;
    private volatile int wave;
    private volatile double toHz = 440, toLevel, toCover;
    private double hz, level, cover, phase;
    private boolean started;
    private int rate, channels, inBlock;

    private boolean keyed;
    private double keyMs, keyPerFrame;

    private long seed = 0x9E3779B97F4A7C15L;
    private double b0, b1, b2, b3, b4, b5, b6;

    void setCard(AudioFxCard c) {
        wave = Math.round(c.get("wave"));
        toHz = c.get("hz");
        toLevel = c.get("level");
        toCover = c.get("cover");
        card = c;
        keyed = false;
    }

    /** No tone, only the clip turned down by {@code cover} (the Quiet card). */
    void setQuiet(float cover) {
        toLevel = 0;
        toCover = cover;
        keyed = false;
    }

    /** For a card with keys, before every buffer. */
    void clock(AudioFxCard c, double clipMs, double msPerFrame) {
        card = c;
        wave = Math.round(c.get("wave"));
        keyed = true;
        keyMs = clipMs;
        keyPerFrame = msPerFrame;
    }

    @Override protected AudioFormat onConfigure(AudioFormat f) throws UnhandledAudioFormatException {
        if (f.encoding != C.ENCODING_PCM_16BIT) throw new UnhandledAudioFormatException(f);
        rate = f.sampleRate;
        channels = Math.max(1, f.channelCount);
        return f;
    }

    @Override public void queueInput(ByteBuffer input) {
        int bytes = input.remaining();
        if (bytes == 0) return;
        ShortBuffer in = input.order(ByteOrder.nativeOrder()).asShortBuffer();
        ByteBuffer out = replaceOutputBuffer(bytes);
        out.order(ByteOrder.nativeOrder());
        ShortBuffer o = out.asShortBuffer();
        int frames = bytes / (2 * channels);
        // tick-driven preview: the keys give a value per tick, and the glide joins them up
        boolean exact = keyed && keyPerFrame > 0;
        double k = 1 - Math.exp(-BLOCK / (0.012 * rate));
        double dHz = 0, dLevel = 0, dCover = 0;
        for (int f = 0; f < frames; f++) {
            if (inBlock == 0 || f == 0) {
                double wantHz = toHz, wantLevel = toLevel, wantCover = toCover;
                int left = BLOCK - inBlock;
                if (keyed) {
                    double ms = keyMs + (f + left) * keyPerFrame;
                    wantHz = card.getAt("hz", ms);
                    wantLevel = card.getAt("level", ms);
                    wantCover = card.getAt("cover", ms);
                }
                if (!started || (exact && f == 0)) {
                    double ms = keyMs + f * keyPerFrame;
                    hz = keyed ? card.getAt("hz", ms) : wantHz;
                    level = keyed ? card.getAt("level", ms) : wantLevel;
                    cover = keyed ? card.getAt("cover", ms) : wantCover;
                    started = true;
                }
                double s = exact ? 1 : k;
                dHz = (wantHz - hz) * s / left;
                dLevel = step(level, wantLevel, s) / left;
                dCover = step(cover, wantCover, s) / left;
            }
            double loud = level * EVEN[Math.max(0, Math.min(WAVES - 1, wave))], keep = 1 - cover;
            double t = loud == 0 ? 0 : loud * next();
            if (loud == 0) advance();
            for (int ch = 0; ch < channels; ch++) {
                short x = in.get();
                o.put(loud == 0 && keep == 1 ? x : SoftLimit.toPcm16((float) (x / 32768.0 * keep + t)));
            }
            hz += dHz;
            level = clean(level + dLevel);
            cover = clean(cover + dCover);
            inBlock = (inBlock + 1) % BLOCK;
        }
        input.position(input.limit());
        out.limit(o.position() * 2);
    }

    /** Towards the new value; the last whisker in one go, so off is really off. */
    private static double step(double at, double to, double s) { return Math.abs(to - at) < 1e-3 ? to - at : (to - at) * s; }

    private static double clean(double v) { return v < 1e-9 ? 0 : v > 1 - 1e-9 ? 1 : v; }

    private void advance() {
        phase += hz / rate;
        phase -= Math.floor(phase);
    }

    private double next() {
        double p = phase, dt = Math.min(0.49, hz / rate);
        advance();
        switch (wave) {
            case TRIANGLE: return 1 - 4 * Math.abs(((p + 0.25) % 1) - 0.5);
            case SQUARE: return (p < 0.5 ? 1 : -1) + blep(p, dt) - blep((p + 0.5) % 1, dt);
            case SAW: return 2 * ((p + 0.5) % 1) - 1 - blep((p + 0.5) % 1, dt);
            case WHITE: return white();
            case PINK: {   // Paul Kellet's filter: -3 dB an octave
                double w = white();
                b0 = 0.99886 * b0 + w * 0.0555179;
                b1 = 0.99332 * b1 + w * 0.0750759;
                b2 = 0.96900 * b2 + w * 0.1538520;
                b3 = 0.86650 * b3 + w * 0.3104856;
                b4 = 0.55000 * b4 + w * 0.5329522;
                b5 = -0.7616 * b5 - w * 0.0168980;
                double y = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362;
                b6 = w * 0.115926;
                return y * 0.11;
            }
            default: return Math.sin(2 * Math.PI * p);
        }
    }

    /** -1..1, the same run of noise every time, so the preview and the file agree. */
    private double white() {
        seed ^= seed << 13;
        seed ^= seed >>> 7;
        seed ^= seed << 17;
        return (seed >> 11) / (double) (1L << 52);
    }

    private static double blep(double t, double dt) {
        if (t < dt) {
            t /= dt;
            return t + t - t * t - 1;
        }
        if (t > 1 - dt) {
            t = (t - 1) / dt;
            return t * t + t + t + 1;
        }
        return 0;
    }

    @Override protected void onFlush() {
        started = false;
        inBlock = 0;
        phase = 0;
        seed = 0x9E3779B97F4A7C15L;
        b0 = b1 = b2 = b3 = b4 = b5 = b6 = 0;
    }

    @Override protected void onReset() { onFlush(); }
}
