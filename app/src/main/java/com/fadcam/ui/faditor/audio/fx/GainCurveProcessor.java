package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * A card that turns the sound down, or up, along a curve worked out for it ({@link AudioFxCard#curveMs}): music that steps back
 * for a voice, a quiet voice that is brought up ({@link VoiceTurns}). The curve may be another one from one moment to the next while it plays; it glides there.
 */
final class GainCurveProcessor extends BaseAudioProcessor {
    private static final int BLOCK = 16;
    @Nullable private volatile AudioFxCard card;
    private double ms, per, gain = Double.NaN;

    void setCard(@NonNull AudioFxCard c) { card = c; }

    /** Where the next buffer stands on the clip's clock. */
    void clock(double ms, double per) {
        this.ms = ms;
        this.per = per;
    }

    /** The curve at {@code ms}: straight between its points, held outside them; 1 without one. */
    static double at(@Nullable AudioFxCard c, double ms) {
        long[] t = c == null ? null : c.curveMs;
        float[] g = c == null ? null : c.curveGain;
        if (t == null || g == null || t.length == 0) return 1;
        int lo = 0, hi = t.length - 1;
        if (ms <= t[0]) return g[0];
        if (ms >= t[hi]) return g[hi];
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (t[mid] <= ms) lo = mid; else hi = mid;
        }
        return g[lo] + (g[hi] - g[lo]) * (ms - t[lo]) / (t[hi] - t[lo]);
    }

    @Override
    @NonNull
    protected AudioFormat onConfigure(@NonNull AudioFormat in) throws UnhandledAudioFormatException {
        if (in.encoding != C.ENCODING_PCM_16BIT) throw new UnhandledAudioFormatException(in);
        return in;
    }

    @Override
    public void queueInput(@NonNull ByteBuffer in) {
        int ch = inputAudioFormat.channelCount, frames = in.remaining() / (2 * ch);
        AudioFxCard c = card;
        ByteBuffer out = replaceOutputBuffer(in.remaining()).order(ByteOrder.nativeOrder());
        double glide = 1 - Math.exp(-BLOCK / (0.008 * inputAudioFormat.sampleRate));
        if (Double.isNaN(gain)) gain = at(c, ms);
        for (int f = 0; f < frames; ) {
            int n = Math.min(BLOCK, frames - f);
            double want = at(c, ms + (f + n) * per), next = Math.abs(want - gain) < 1e-4 ? want : gain + (want - gain) * glide;
            for (int i = 0; i < n; i++) {
                double g = gain + (next - gain) * (i + 1) / n;
                for (int k = 0; k < ch; k++) {
                    short x = in.getShort();
                    out.putShort(g == 1 ? x : g < 1 ? (short) Math.round(x * g) : SoftLimit.toPcm16((float) (x / 32768.0 * g)));
                }
            }
            gain = next;
            f += n;
        }
        out.flip();
    }

    @Override protected void onFlush() { gain = Double.NaN; }
}
