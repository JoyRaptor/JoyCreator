package com.fadcam.ui.faditor.audio;

/**
 * VOX-1: the signal maths around DeepFilterNet3's three neural networks, ported from libDF
 * (github.com/Rikorose/DeepFilterNet, MIT/Apache-2.0: {@code libDF/src/lib.rs} and
 * {@code tract.rs}). 48 kHz mono, 960-sample Vorbis-windowed frames every 480 samples.
 *
 * <p>Conventions match libDF exactly, so the phone gives what the desktop {@code deep-filter}
 * gives: the forward transform is scaled by 1/960 and the inverse is unscaled; frame {@code t}
 * covers samples {@code [(t-1)*480, (t+1)*480)}; the networks' output {@code k} belongs to frame
 * {@code k-2} (their look-ahead). Checked 12-17 against a Python copy that matches the desktop
 * program to 53 dB on the owner's test recording.</p>
 *
 * <p>No Android types: the JVM harness runs it as is.</p>
 */
public final class DfnDsp {
    public static final int SR = 48000, FFT = 960, HOP = 480, BINS = FFT / 2 + 1;
    public static final int NB_ERB = 32, NB_DF = 96, ORDER = 5, LOOKAHEAD = 2;
    /** Network output index minus the frame it belongs to. */
    public static final int OUT_SHIFT = 2;
    static final float LSNR_MIN = -15f, LSNR_MAX = 35f;
    static final float POST_FILTER_BETA = 0.02f;

    public static final float[] WINDOW = window();
    public static final int[] ERB = erbBands();
    static final float ALPHA = normAlpha();

    private DfnDsp() {}

    // ── Constants ──────────────────────────────────────────────────────────

    private static float[] window() {
        float[] w = new float[FFT];
        for (int i = 0; i < FFT; i++) {
            double s = Math.sin(0.5 * Math.PI * (i + 0.5) / (FFT / 2));
            w[i] = (float) Math.sin(0.5 * Math.PI * s * s);
        }
        return w;
    }

    private static float freq2erb(float f) { return (float) (9.265 * Math.log1p(f / (24.7 * 9.265))); }
    private static float erb2freq(float e) { return (float) (24.7 * 9.265 * (Math.exp(e / 9.265) - 1.0)); }

    /** Frequency bins per ERB band (libDF erb_fb, min 2 bins a band); they sum to 481. */
    static int[] erbBands() {
        float lo = freq2erb(0f), hi = freq2erb(SR / 2f);
        float step = (hi - lo) / NB_ERB;
        float width = (float) SR / FFT;
        int[] erb = new int[NB_ERB];
        int prev = 0, over = 0;
        for (int i = 1; i <= NB_ERB; i++) {
            int fb = Math.round(erb2freq(lo + i * step) / width);
            int n = fb - prev - over;
            if (n < 2) { over = 2 - n; n = 2; } else over = 0;
            erb[i - 1] = n;
            prev = fb;
        }
        erb[NB_ERB - 1] += 1;
        int sum = 0;
        for (int v : erb) sum += v;
        erb[NB_ERB - 1] -= sum - BINS;
        return erb;
    }

    private static float normAlpha() {
        double a = Math.exp(-((double) HOP / SR) / 1.0);
        int p = 3;
        double r = 1.0;
        while (r >= 1.0) { r = Math.round(a * Math.pow(10, p)) / Math.pow(10, p); p++; }
        return (float) r;
    }

    // ── 960-point FFT (mixed radix 4·4·4·3·5) ───────────────────────────────

    private static final int[] RADICES = {4, 4, 4, 3, 5};
    private static final float[] COS = new float[FFT], SIN = new float[FFT];
    static {
        for (int i = 0; i < FFT; i++) {
            COS[i] = (float) Math.cos(-2 * Math.PI * i / FFT);
            SIN[i] = (float) Math.sin(-2 * Math.PI * i / FFT);
        }
    }

    /** Forward complex DFT of 960 points, out of place, no scaling. One per thread (scratch). */
    static final class Fft960 {
        private final float[] tr = new float[5], ti = new float[5];

        void forward(float[] inRe, float[] inIm, float[] outRe, float[] outIm) {
            rec(inRe, inIm, 0, 1, outRe, outIm, 0, FFT, 0);
        }

        private void rec(float[] ir, float[] ii, int off, int stride, float[] or, float[] oi, int oo, int n, int level) {
            if (n == 1) { or[oo] = ir[off]; oi[oo] = ii[off]; return; }
            int p = RADICES[level], m = n / p;
            for (int q = 0; q < p; q++) rec(ir, ii, off + q * stride, stride * p, or, oi, oo + q * m, m, level + 1);
            int unit = FFT / n; // W_n^x = W_960^(x*unit)
            for (int k = 0; k < m; k++) {
                for (int q = 0; q < p; q++) { tr[q] = or[oo + q * m + k]; ti[q] = oi[oo + q * m + k]; }
                for (int u = 0; u < p; u++) {
                    int idx = k + u * m;
                    float sr = 0f, si = 0f;
                    for (int q = 0; q < p; q++) {
                        int e = (int) (((long) q * idx * unit) % FFT);
                        float c = COS[e], s = SIN[e];
                        sr += tr[q] * c - ti[q] * s;
                        si += tr[q] * s + ti[q] * c;
                    }
                    or[oo + idx] = sr;
                    oi[oo + idx] = si;
                }
            }
        }
    }

    /** Analysis and synthesis of single frames with the libDF scaling. Not thread safe. */
    public static final class Stft {
        private final Fft960 fft = new Fft960();
        private final float[] ar = new float[FFT], ai = new float[FFT], br = new float[FFT], bi = new float[FFT];

        /** {@code frame} = 960 samples starting at {@code (t-1)*480}; writes 481 bins. */
        public void analyse(float[] frame, float[] re, float[] im) {
            for (int i = 0; i < FFT; i++) { ar[i] = frame[i] * WINDOW[i]; ai[i] = 0f; }
            fft.forward(ar, ai, br, bi);
            float norm = 1f / FFT; // libDF wnorm = 2*hop/fft^2 = 1/960
            for (int k = 0; k < BINS; k++) { re[k] = br[k] * norm; im[k] = bi[k] * norm; }
        }

        /** Unscaled inverse of 481 bins, windowed: 960 samples to overlap-add at {@code (t-1)*480}. */
        public void synthesise(float[] re, float[] im, float[] out) {
            // ifft(X) = conj(fft(conj(X))); full Hermitian spectrum from the half.
            for (int k = 0; k < BINS; k++) { ar[k] = re[k]; ai[k] = -im[k]; }
            ai[0] = 0f; ai[BINS - 1] = 0f;
            for (int k = BINS; k < FFT; k++) { ar[k] = re[FFT - k]; ai[k] = im[FFT - k]; }
            fft.forward(ar, ai, br, bi);
            for (int i = 0; i < FFT; i++) out[i] = br[i] * WINDOW[i];
        }
    }

    // ── Features (running normalisation; must see every frame in order) ────

    /** The two exponential normalisation states; {@link #copy} snapshots them for chunked runs. */
    public static final class Norm {
        final float[] mean = new float[NB_ERB];
        final float[] unit = new float[NB_DF];

        public Norm() {
            for (int i = 0; i < NB_ERB; i++) mean[i] = -60f + i * (-90f - -60f) / (NB_ERB - 1);
            for (int i = 0; i < NB_DF; i++) unit[i] = 0.001f + i * (0.0001f - 0.001f) / (NB_DF - 1);
        }

        public Norm copy() {
            Norm n = new Norm();
            System.arraycopy(mean, 0, n.mean, 0, NB_ERB);
            System.arraycopy(unit, 0, n.unit, 0, NB_DF);
            return n;
        }

        /**
         * One frame's features. {@code erb} gets 32 values at {@code erbOff}; {@code spec} gets
         * the 96 real parts at {@code reOff} and the 96 imaginary parts at {@code imOff}.
         */
        public void features(float[] re, float[] im, float[] erb, int erbOff, float[] spec, int reOff, int imOff) {
            int bin = 0;
            for (int b = 0; b < NB_ERB; b++) {
                int n = ERB[b];
                float k = 1f / n, acc = 0f;
                for (int j = 0; j < n; j++, bin++) acc += (re[bin] * re[bin] + im[bin] * im[bin]) * k;
                float db = (float) Math.log10(acc + 1e-10f) * 10f;
                mean[b] = db * (1f - ALPHA) + mean[b] * ALPHA;
                erb[erbOff + b] = (db - mean[b]) / 40f;
            }
            for (int f = 0; f < NB_DF; f++) {
                float mag = (float) Math.sqrt(re[f] * re[f] + im[f] * im[f]);
                unit[f] = mag * (1f - ALPHA) + unit[f] * ALPHA;
                float s = (float) Math.sqrt(unit[f]);
                spec[reOff + f] = re[f] / s;
                spec[imOff + f] = im[f] / s;
            }
        }
    }

    // ── Enhancement of one frame ───────────────────────────────────────────

    /**
     * Enhances frame {@code t} in place into {@code outRe/outIm}.
     *
     * @param specRe/specIm noisy spectra, frame-major [frame][481]; frame {@code t} is row {@code row}
     *                      and rows {@code row-2 .. row+2} must exist (deep filter reach)
     * @param lsnr          the networks' local SNR estimate for this frame
     * @param gains         32 band gains at {@code gOff}
     * @param coefs         96 bins x 5 taps x (re, im) at {@code cOff}
     */
    public static void enhance(float[][] specRe, float[][] specIm, int row, float lsnr,
                               float[] gains, int gOff, float[] coefs, int cOff,
                               boolean postFilter, float[] outRe, float[] outIm) {
        float[] xr = specRe[row], xi = specIm[row];
        if (lsnr < LSNR_MIN) {
            java.util.Arrays.fill(outRe, 0f);
            java.util.Arrays.fill(outIm, 0f);
            return;
        }
        if (lsnr > LSNR_MAX) {
            System.arraycopy(xr, 0, outRe, 0, BINS);
            System.arraycopy(xi, 0, outIm, 0, BINS);
            return;
        }
        int bin = 0;
        for (int b = 0; b < NB_ERB; b++) {
            float g = gains[gOff + b];
            for (int j = 0; j < ERB[b]; j++, bin++) { outRe[bin] = xr[bin] * g; outIm[bin] = xi[bin] * g; }
        }
        // Deep filter: bins below 96 become a 5-tap complex filter over frames t-2 .. t+2.
        int first = row - (ORDER - 1 - LOOKAHEAD);
        for (int f = 0; f < NB_DF; f++) {
            float sr = 0f, si = 0f;
            for (int i = 0; i < ORDER; i++) {
                float a = specRe[first + i][f], bb = specIm[first + i][f];
                int c = cOff + (f * ORDER + i) * 2;
                float cr = coefs[c], ci = coefs[c + 1];
                sr += a * cr - bb * ci;
                si += a * ci + bb * cr;
            }
            outRe[f] = sr;
            outIm[f] = si;
        }
        if (postFilter) postFilter(xr, xi, outRe, outIm);
    }

    /** libDF post_filter: pushes down bins the network already cut, beta 0.02 (first 480 bins). */
    static void postFilter(float[] nr, float[] ni, float[] er, float[] ei) {
        float beta = POST_FILTER_BETA, betaP1 = beta + 1f, eps = 1e-12f;
        for (int k = 0; k < 480; k++) {
            float e = (float) Math.sqrt(er[k] * er[k] + ei[k] * ei[k]);
            float n = (float) Math.sqrt(nr[k] * nr[k] + ni[k] * ni[k]);
            float g = Math.max(eps, Math.min(1f, e / (n + eps)));
            float gSin = g * (float) Math.sin(g * Math.PI / 2.0);
            float ratio = g / gSin;
            float pf = (betaP1 * g / (1f + beta * ratio * ratio)) / g;
            er[k] *= pf;
            ei[k] *= pf;
        }
    }
}
