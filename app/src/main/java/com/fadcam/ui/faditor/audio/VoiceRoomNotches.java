package com.fadcam.ui.faditor.audio;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import com.fadcam.ui.faditor.waveform.Fft;

/**
 * VOX-1 "Cut hum &amp; room ring": listens to the whole clip and finds what a cheap room and cable add
 * to every word, then cuts just those notes.
 *
 * <ul>
 *   <li><b>Hum</b>: mains hum at 50 or 60 Hz and its overtones, heard best in the pauses. Each
 *       overtone that stands out of its neighbours gets a narrow notch.</li>
 *   <li><b>Ring</b>: a note the room rings at under every word (the owner's room: ~3.8 kHz), looked
 *       for between 700 Hz and 8 kHz. Speech averaged over a whole clip is smooth, so a narrow bump that stands
 *       well above the third-octave trend of the loud frames is the room, not the voice. At most
 *       {@link #MAX_RINGS} are cut, by at most {@link #MAX_CUT_DB}.</li>
 * </ul>
 * The result is an FFmpeg filter fragment (empty when the clip has neither) and words for the user.
 * No Android types: the JVM harness runs it on files.
 */
public final class VoiceRoomNotches {
    static final int RATE = 48000, N = 16384, HOP = 8192;
    static final double HUM_STANDOUT_DB = 8, HUM_NOTCH_DB = 4;
    static final double RING_STANDOUT_DB = 4, MAX_CUT_DB = 7;
    static final int MAX_RINGS = 2;
    static final double RING_LOW_HZ = 700;

    /** What was found. */
    public static final class Result {
        /** 50 or 60 when there is hum, else 0. */
        public final int humHz;
        /** Overtones of the hum that get a notch (1 = the hum itself). */
        public final List<Integer> humHarmonics;
        /** Ring notes: frequency, cut in dB (negative), Q. */
        public final List<double[]> rings;

        Result(int humHz, List<Integer> humHarmonics, List<double[]> rings) {
            this.humHz = humHz;
            this.humHarmonics = humHarmonics;
            this.rings = rings;
        }

        public boolean isEmpty() { return humHz == 0 && rings.isEmpty(); }

        /** FFmpeg filters, comma separated, no leading or trailing comma; "" when nothing was found. */
        public String filter() {
            StringBuilder s = new StringBuilder();
            for (int h : humHarmonics) {
                if (s.length() > 0) s.append(',');
                int f = h * humHz;
                // A full cut for the hum and its first overtones; deeper ones sit among voice harmonics.
                if (h <= 4) s.append(String.format(Locale.US, "bandreject=f=%d:t=q:w=10", f));
                else s.append(String.format(Locale.US, "equalizer=f=%d:t=q:w=10:g=-12", f));
            }
            for (double[] r : rings) {
                if (s.length() > 0) s.append(',');
                s.append(String.format(Locale.US, "equalizer=f=%.0f:t=q:w=%.1f:g=%.1f", r[0], r[2], r[1]));
            }
            return s.toString();
        }

        /** Short words for the explainer and logs: "hum at 60 Hz, room ring at 3.8 kHz and 310 Hz". */
        public String describe() {
            List<String> parts = new ArrayList<>();
            if (humHz > 0) parts.add("hum at " + humHz + " Hz");
            if (!rings.isEmpty()) {
                StringBuilder r = new StringBuilder("room ring at ");
                for (int i = 0; i < rings.size(); i++) {
                    if (i > 0) r.append(i == rings.size() - 1 ? " and " : ", ");
                    double f = rings.get(i)[0];
                    r.append(f >= 1000 ? String.format(Locale.US, "%.1f kHz", f / 1000) : String.format(Locale.US, "%.0f Hz", f));
                }
                parts.add(r.toString());
            }
            return parts.isEmpty() ? "no hum or room ring found" : String.join(", ", parts);
        }
    }

    private VoiceRoomNotches() {}

    /** Analyses a raw f32le mono 48 kHz file. */
    public static Result analyse(File raw) throws IOException {
        long samples = raw.length() / 4;
        int frames = (int) Math.max(0, (samples - N) / HOP + 1);
        if (frames < 4) return new Result(0, new ArrayList<>(), new ArrayList<>());
        float[] hann = new float[N];
        for (int i = 0; i < N; i++) hann[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / N));
        double[] rms = new double[frames];
        float[] re = new float[N], im = new float[N];
        try (RandomAccessFile f = new RandomAccessFile(raw, "r"); FileChannel ch = f.getChannel()) {
            for (int t = 0; t < frames; t++) {
                read(ch, (long) t * HOP, re);
                double e = 0;
                for (float v : re) e += v * v;
                rms[t] = e / N;
            }
            double[] sorted = rms.clone();
            Arrays.sort(sorted);
            double quietMax = sorted[(int) (frames * 0.3)], loudMin = sorted[(int) (frames * 0.6)];
            double[] quiet = new double[N / 2 + 1], loud = new double[N / 2 + 1];
            for (int t = 0; t < frames; t++) {
                boolean q = rms[t] <= quietMax, l = rms[t] >= loudMin;
                if (!q && !l) continue;
                read(ch, (long) t * HOP, re);
                for (int i = 0; i < N; i++) { re[i] *= hann[i]; im[i] = 0f; }
                Fft.transform(re, im);
                double[] into = q ? quiet : loud;
                for (int k = 0; k <= N / 2; k++) into[k] += (double) re[k] * re[k] + (double) im[k] * im[k];
            }
            return analyseSpectra(quiet, loud);
        }
    }

    /** The decision on two long-term power spectra (N/2+1 bins at RATE/N Hz): pauses and loud speech. */
    static Result analyseSpectra(double[] quiet, double[] loud) {
        double bin = (double) RATE / N;
        // Hum: try 50 and 60 Hz families in the pauses; keep the one with more standing-out overtones.
        int humHz = 0;
        List<Integer> harmonics = new ArrayList<>();
        double bestScore = 0;
        for (int f0 : new int[]{50, 60}) {
            List<Integer> hits = new ArrayList<>();
            int strong = 0;
            double score = 0;
            for (int h = 1; h * f0 <= 480; h++) {
                double s = standout(quiet, h * f0, bin);
                if (s > HUM_STANDOUT_DB) strong++;
                if (s > HUM_NOTCH_DB) { hits.add(h); score += s; }
            }
            if (strong >= 2 && score > bestScore) { bestScore = score; humHz = f0; harmonics = hits; }
        }
        // Ring: smooth the loud-frame spectrum over at least 130 Hz either side (wider than the gap
        // between a voice's own harmonics, so a steady-pitched speaker is not taken for a ring) and
        // compare with its third-octave median. Below 700 Hz a narrow bump is the speaker's pitch:
        // the owner's 155 Hz voice showed "rings" at 310 and 470 Hz (12-17). The boxy low-mid is the
        // good-mic step's job (a broad -3 dB at 320 Hz).
        int lo = (int) (RING_LOW_HZ / bin), hi = (int) (8000 / bin);
        double[] db = new double[loud.length];
        for (int k = 0; k < loud.length; k++) db[k] = 10 * Math.log10(loud[k] + 1e-20);
        double[] smooth = new double[loud.length], trend = new double[loud.length], excess = new double[loud.length];
        for (int k = lo; k <= hi; k++) {
            int w = Math.max((int) Math.ceil(130 / bin), (int) (k * (Math.pow(2, 1 / 48.0) - 1)));
            double acc = 0;
            for (int j = k - w; j <= k + w; j++) acc += db[j];
            smooth[k] = acc / (2 * w + 1);
            int tw = Math.max(3, (int) (k * (Math.pow(2, 1 / 6.0) - 1)));
            double[] win = Arrays.copyOfRange(db, Math.max(0, k - tw), Math.min(db.length, k + tw + 1));
            Arrays.sort(win);
            trend[k] = win[win.length / 2];
            excess[k] = smooth[k] - trend[k];
        }
        List<double[]> peaks = new ArrayList<>();
        for (int k = lo + 1; k < hi; k++) {
            if (excess[k] < RING_STANDOUT_DB || excess[k] < excess[k - 1] || excess[k] < excess[k + 1]) continue;
            double f = k * bin;
            if (nearHum(f, humHz, harmonics)) continue;
            // Width where the bump falls to half its height: Q = f / width, kept between 2 and 8.
            double half = excess[k] / 2;
            int a = k, b = k;
            while (a > lo && excess[a] > half) a--;
            while (b < hi && excess[b] > half) b++;
            double q = Math.max(2, Math.min(8, f / Math.max(bin, (b - a) * bin)));
            double cut = -Math.min(MAX_CUT_DB, excess[k] + 1);
            peaks.add(new double[]{f, cut, q, excess[k]});
        }
        peaks.sort((x, y) -> Double.compare(y[3], x[3]));
        List<double[]> rings = new ArrayList<>();
        for (double[] p : peaks) {
            boolean close = false;
            for (double[] r : rings) if (Math.abs(Math.log(p[0] / r[0]) / Math.log(2)) < 1 / 3.0) close = true;
            if (close) continue;
            rings.add(new double[]{Math.round(p[0] / 10.0) * 10.0, Math.round(p[1] * 10) / 10.0, Math.round(p[2] * 10) / 10.0});
            if (rings.size() == MAX_RINGS) break;
        }
        return new Result(humHz, harmonics, rings);
    }

    /** How far the strongest bin within 2 Hz of {@code f} stands above the median 5-15 Hz either side, dB. */
    static double standout(double[] p, double f, double bin) {
        int c = (int) Math.round(f / bin);
        double peak = 0;
        for (int k = c - (int) Math.ceil(2 / bin); k <= c + (int) Math.ceil(2 / bin); k++) peak = Math.max(peak, p[k]);
        List<Double> side = new ArrayList<>();
        for (int k = (int) ((f - 15) / bin); k <= (int) ((f - 5) / bin); k++) side.add(p[k]);
        for (int k = (int) Math.ceil((f + 5) / bin); k <= (int) ((f + 15) / bin); k++) side.add(p[k]);
        side.sort(Double::compare);
        double base = side.get(side.size() / 2);
        return 10 * Math.log10((peak + 1e-30) / (base + 1e-30));
    }

    private static boolean nearHum(double f, int humHz, List<Integer> harmonics) {
        if (humHz == 0) return false;
        for (int h : harmonics) if (Math.abs(f - h * humHz) < 12) return true;
        return false;
    }

    private static void read(FileChannel ch, long from, float[] into) throws IOException {
        ByteBuffer bb = ByteBuffer.allocate(into.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        long pos = from * 4;
        while (bb.hasRemaining()) {
            int r = ch.read(bb, pos + bb.position());
            if (r < 0) break;
        }
        bb.flip();
        int i = 0;
        while (bb.remaining() >= 4) into[i++] = bb.getFloat();
        while (i < into.length) into[i++] = 0f;
    }
}
