package cc.joycreator.avatar.perform;

import com.fadcam.ui.faditor.avatar.SpectralVisemeAnalyzer;

import java.util.Arrays;

/**
 * Lip calibration (P048): listens while the person says Ah, Ee, Oo and Ss, one after another, and learns how each of them sounds.
 * Pure: the microphone's thread feeds it blocks of sound; the screen reads {@link #step}, {@link #progress} and {@link #finished}.
 *
 * <p>A sound counts once it is clearly voiced; the first windows of it are left out (the onset is not yet the vowel), then
 * {@link #NEED} windows (about 0.8 s) are averaged. After each sound a short silence is waited for, so a long "Ahh" cannot also
 * become the Ee. A sound that is nearly the one before it is refused and asked for again ({@link #lastRefused}): two sounds
 * that cannot be told apart would make the mouth worse, not better.</p>
 */
public final class LipCalibrator {
    /** Windows of voiced sound averaged for one sound. */
    public static final int NEED = 12;
    private static final int SKIP = 2, HOLD_OFF = 10;
    private static final float VOICED_DB = -40f, TOO_CLOSE = 0.06f;

    private final SpectralVisemeAnalyzer an = new SpectralVisemeAnalyzer();
    private final float[][] byClass = new float[SpectralVisemeAnalyzer.NUM_CLASSES][];
    private int step, voiced, skipped, holdOff, seen;
    private final float[] sum = new float[4];
    private boolean refused;

    /** A block of sound (16-bit, mono) from the microphone's thread; {@code samples} is only valid during the call. */
    public synchronized void push(short[] samples, int n, int rate) {
        if (finished() || n <= 0) return;
        an.push(n == samples.length ? samples : Arrays.copyOf(samples, n), rate);
        while (seen < an.windowsDone() && !finished()) {
            seen++;
            window(an.features());
        }
    }

    private void window(float[] f) {
        if (holdOff > 0) {
            if (f[4] <= VOICED_DB) holdOff = Math.max(0, holdOff - 1);
            return;
        }
        if (f[4] <= VOICED_DB) return;
        if (skipped < SKIP) {
            skipped++;
            return;
        }
        for (int i = 0; i < 4; i++) sum[i] += f[i];
        if (++voiced < NEED) return;
        float[] c = new float[4];
        for (int i = 0; i < 4; i++) c[i] = sum[i] / voiced;
        int cls = LipProfile.ASKED[step];
        refused = false;
        for (int k = 0; k < step; k++) {
            float[] o = byClass[LipProfile.ASKED[k]];
            double d = 0;
            for (int i = 0; i < 4; i++) d += (o[i] - c[i]) * (o[i] - c[i]);
            if (Math.sqrt(d) < TOO_CLOSE) refused = true;
        }
        voiced = 0;
        skipped = 0;
        Arrays.fill(sum, 0);
        if (refused) {
            holdOff = HOLD_OFF;                                  // say it again, after a breath
            return;
        }
        byClass[cls] = c;
        step++;
        holdOff = HOLD_OFF;
        an.reset();
        seen = 0;
    }

    /** Which sound is being asked for now (0 to 3, an index into {@link LipProfile#ASKED}); 4 when all are done. */
    public synchronized int step() {
        return step;
    }

    /** How much of the current sound is heard, 0 to 1. */
    public synchronized float progress() {
        return finished() ? 1f : Math.min(1f, voiced / (float) NEED);
    }

    /** The last sound was too like an earlier one and is asked for again. */
    public synchronized boolean lastRefused() {
        return refused;
    }

    public synchronized boolean finished() {
        return step >= LipProfile.ASKED.length;
    }

    /** What was learned, or null until every sound is done. */
    public synchronized LipProfile result() {
        return finished() ? new LipProfile(byClass) : null;
    }
}
