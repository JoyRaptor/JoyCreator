package com.fadcam.ui.faditor.export;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor.AudioFormat;
import androidx.media3.transformer.AudioMixer;
import androidx.media3.transformer.DefaultAudioMixer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Random;

/**
 * The export's mix (12-25): a change of sample rate leaves the treble alone and adds nothing, its length is exact in crumbs
 * too, the decoder's own rate counts, and many loud lanes are added up before anything is cut. The straight-line converter
 * and Media3's mixer, which this replaces, are run beside it: they must miss the same marks.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-mixsound.sh}
 */
public class MixSoundTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    static short[] tone(int rate, double hz, int frames, int channels, double amp) {
        short[] s = new short[frames * channels];
        for (int i = 0; i < frames; i++) for (int c = 0; c < channels; c++) {
            s[i * channels + c] = (short) Math.round(32767 * amp * Math.sin(2 * Math.PI * hz * (c + 1) * i / rate));
        }
        return s;
    }

    static ByteBuffer bytes(short[] a, int from, int to) {
        ByteBuffer b = ByteBuffer.allocateDirect((to - from) * 2).order(ByteOrder.nativeOrder());
        for (int i = from; i < to; i++) b.putShort(a[i]);
        b.flip();
        return b;
    }

    static short[] convert(int said, int from, int to, short[] in, int channels, int crumb) throws Exception {
        ResamplingAudioProcessor p = new ResamplingAudioProcessor(said, to);
        AudioFormat out = p.configure(new AudioFormat(from, channels, C.ENCODING_PCM_16BIT));
        if (out.sampleRate != to || out.channelCount != channels) throw new IllegalStateException("format " + out);
        p.flush();
        short[] got = new short[(int) (in.length * (long) to / from) + 10_000];
        int n = 0;
        for (int at = 0; at < in.length; at += crumb * channels) {
            p.queueInput(bytes(in, at, Math.min(in.length, at + crumb * channels)));
            ByteBuffer o = p.getOutput();
            while (o.hasRemaining()) got[n++] = o.getShort();
        }
        p.queueEndOfStream();
        for (int i = 0; i < 3; i++) {
            ByteBuffer o = p.getOutput();
            while (o.hasRemaining()) got[n++] = o.getShort();
        }
        if (!p.isEnded()) throw new IllegalStateException("not ended");
        return Arrays.copyOf(got, n);
    }

    /** As it was until 12-25. */
    static short[] straightLines(int from, int to, short[] in) {
        short[] out = new short[(int) (in.length * (long) to / from)];
        for (int i = 0; i < out.length; i++) {
            double at = (double) i * from / to;
            int k = (int) at;
            out[i] = (short) Math.round(in[k] + (at - k) * ((k + 1 < in.length ? in[k + 1] : in[k]) - in[k]));
        }
        return out;
    }

    /** {level of the tone in dB against amp, everything else in dB against amp}, away from the ends. */
    static double[] hear(short[] s, int rate, double hz, double amp) {
        int from = s.length / 4, to = s.length * 3 / 4;
        double a = 0, b = 0, aa = 0, bb = 0, ab = 0;
        for (int i = from; i < to; i++) {
            double x = Math.sin(2 * Math.PI * hz * i / rate), y = Math.cos(2 * Math.PI * hz * i / rate);
            a += s[i] * x; b += s[i] * y; aa += x * x; bb += y * y; ab += x * y;
        }
        double det = aa * bb - ab * ab, p = (a * bb - b * ab) / det, q = (b * aa - a * ab) / det, rest = 0;
        for (int i = from; i < to; i++) {
            double r = s[i] - p * Math.sin(2 * Math.PI * hz * i / rate) - q * Math.cos(2 * Math.PI * hz * i / rate);
            rest += r * r;
        }
        double full = 32767 * amp;
        return new double[]{20 * Math.log10(Math.hypot(p, q) / full), 10 * Math.log10(2 * rest / (to - from) / full / full + 1e-12)};
    }

    static void rates() throws Exception {
        for (double hz : new double[]{100, 1000, 10_000, 15_000}) {
            short[] in = tone(44_100, hz, 44_100, 1, 0.8);
            double[] now = hear(convert(44_100, 44_100, 48_000, in, 1, 1024), 48_000, hz, 0.8), was = hear(straightLines(44_100, 48_000, in), 48_000, hz, 0.8);
            check(Math.abs(now[0]) < 0.1 && now[1] < -60, String.format("44.1 to 48 kHz, %.0f Hz: %.2f dB, the rest %.0f dB (straight lines: %.2f and %.0f)", hz, now[0], now[1], was[0], was[1]));
            if (hz >= 10_000) check(was[0] < -1 && was[1] > -30, "   and the old way is caught at it");
        }
        for (int from : new int[]{8_000, 11_025, 16_000, 22_050, 24_000, 32_000, 44_056, 88_200, 96_000, 192_000}) {
            double hz = Math.min(from, 48_000) * 0.33;
            double[] now = hear(convert(from, from, 48_000, tone(from, hz, from, 1, 0.8), 1, 700), 48_000, hz, 0.8);
            check(Math.abs(now[0]) < 0.15 && now[1] < -55, String.format("%d to 48000 Hz: %.2f dB, the rest %.0f dB", from, now[0], now[1]));
        }
        // 30 kHz in a 96 kHz recording: no one hears it, and it must not fold down to 18 kHz
        short[] high = tone(96_000, 30_000, 96_000, 1, 0.8);
        double now = hear(convert(96_000, 96_000, 48_000, high, 1, 4096), 48_000, 18_000, 0.8)[0], was = hear(straightLines(96_000, 48_000, high), 48_000, 18_000, 0.8)[0];
        check(now < -60, String.format("what 48 kHz cannot hold is gone: %.0f dB (it was a whistle of %.0f dB)", now, was));
        check(was > -6, "   and the old way is caught at it");
    }

    static void lengths() throws Exception {
        Random r = new Random(5);
        boolean right = true, same = true;
        for (int t = 0; t < 60; t++) {
            int from = new int[]{8_000, 11_025, 22_050, 44_100, 48_000, 96_000}[r.nextInt(6)], ch = 1 + r.nextInt(2), n = 1 + r.nextInt(9000);
            short[] in = tone(from, 440, n, ch, 0.7);
            short[] whole = convert(from, from, 48_000, in, ch, n), crumbs = convert(from, from, 48_000, in, ch, 1 + r.nextInt(300));
            right &= whole.length == Math.round(n * 48_000.0 / from) * ch;
            same &= Arrays.equals(whole, crumbs);
        }
        check(right, "as long as it is owed, to the sample (60 pieces, 1 to 9000 frames)");
        check(same, "the same in crumbs as in one go");
        short[] flat = new short[2000];
        Arrays.fill(flat, (short) 12_000);
        short[] out = convert(44_100, 44_100, 48_000, flat, 1, 100);
        boolean level = true;
        for (short s : out) level &= Math.abs(s - 12_000) <= 2;
        check(level, "no dip where a piece begins and ends");
        // an HE-AAC file says 22.05 kHz, its decoder gives 44.1
        short[] twice = convert(22_050, 44_100, 48_000, tone(44_100, 1000, 44_100, 1, 0.8), 1, 1024);
        check(twice.length == 48_000 && Math.abs(hear(twice, 48_000, 1000, 0.8)[0]) < 0.1, "the decoder's rate counts, not the file's word: " + twice.length + " frames");
    }

    static final AudioFormat STEREO = new AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT);

    /** Each lane's sound at its start (frames), handed over in crumbs. */
    static short[] mix(AudioMixer m, short[][] lanes, int[] starts, float[] volumes, int crumb, long endUs) throws Exception {
        m.configure(STEREO, C.LENGTH_UNSET, 0);
        if (endUs > 0) m.setEndTimeUs(endUs);
        int[] id = new int[lanes.length];
        ByteBuffer[] left = new ByteBuffer[lanes.length];
        for (int i = 0; i < lanes.length; i++) {
            id[i] = m.addSource(STEREO, starts[i] * 1_000_000L / 48_000);
            if (volumes != null) m.setSourceVolume(id[i], volumes[i]);
            left[i] = bytes(lanes[i], 0, lanes[i].length);
        }
        short[] got = new short[4_000_000];
        int n = 0;
        for (int round = 0; !m.isEnded(); round++) {
            if (round > 100_000) throw new IllegalStateException("never ends");
            for (int i = 0; i < lanes.length; i++) {
                if (!m.hasSource(id[i])) continue;
                if (!left[i].hasRemaining()) { m.removeSource(id[i]); continue; }
                ByteBuffer part = left[i].duplicate().order(ByteOrder.nativeOrder());
                part.limit(Math.min(left[i].limit(), left[i].position() + crumb * 4 * (i + 1)));
                m.queueInput(id[i], part);
                left[i].position(part.position());
                if (endUs > 0 && n >= endUs * 48 / 1000 * 2) left[i].position(left[i].limit());
            }
            ByteBuffer o = m.getOutput();
            while (o.hasRemaining()) got[n++] = o.getShort();
        }
        return Arrays.copyOf(got, n);
    }

    static void mixing() throws Exception {
        Random r = new Random(9);
        short[][] quiet = new short[5][];
        for (int i = 0; i < quiet.length; i++) quiet[i] = tone(48_000, 200 + 77 * i, 30_000 + 9000 * i, 2, 0.15);
        int[] starts = {0, 4800, 9600, 0, 24_000};
        short[] ours = mix(new WholeSumMixer(), quiet, starts, null, 480, 0), theirs = mix(new DefaultAudioMixer.Factory().create(), quiet, starts, null, 480, 0);
        check(Arrays.equals(ours, theirs) && ours.length > 60_000, "lanes that together stay below the ceiling: the same as Media3's mix, to the sample (" + ours.length / 2 + " frames)");
        float[] v = {1f, 0.5f, 0f, 0.25f, 1.5f};
        ours = mix(new WholeSumMixer(), quiet, starts, v, 700, 0);
        theirs = mix(new DefaultAudioMixer.Factory().create(), quiet, starts, v, 700, 0);
        int most = 0;
        for (int i = 0; i < Math.min(ours.length, theirs.length); i++) most = Math.max(most, Math.abs(ours[i] - theirs[i]));
        check(ours.length == theirs.length && most <= 3, "with volumes too, but for rounding (" + most + " of 32768)");
        ours = mix(new WholeSumMixer(), quiet, starts, null, 480, 700_000);
        theirs = mix(new DefaultAudioMixer.Factory().create(), quiet, starts, null, 480, 700_000);
        check(Arrays.equals(ours, theirs) && ours.length == 67_200, "an end set for the mix is kept: " + ours.length / 2 + " frames");

        int lanes = 12, frames = 96_000;
        short[][] loud = new short[lanes][frames * 2];
        double[] sum = new double[frames * 2];
        for (int l = 0; l < lanes; l++) {
            double hz = 150 + r.nextInt(900), phase = r.nextDouble() * 6;
            for (int i = 0; i < frames * 2; i++) {
                loud[l][i] = (short) Math.round(14_000 * Math.sin(2 * Math.PI * hz * (i / 2) / 48_000 + phase));
                sum[i] += loud[l][i];
            }
        }
        ours = mix(new WholeSumMixer(), loud, new int[lanes], null, 1024, 0);
        theirs = mix(new DefaultAudioMixer.Factory().create(), loud, new int[lanes], null, 1024, 0);
        int wrongOurs = 0, wrongTheirs = 0, below = 0;
        for (int i = 0; i < sum.length; i++) {
            if (Math.abs(sum[i]) > 32_000) continue;
            below++;
            if (Math.abs(ours[i] - sum[i]) > 1) wrongOurs++;
            if (Math.abs(theirs[i] - sum[i]) > 1) wrongTheirs++;
        }
        check(wrongOurs == 0, "12 loud lanes: every sample whose sum fits is that sum (" + below + " of them)");
        check(wrongTheirs > below / 100, "   and Media3's mixer is caught at it: " + wrongTheirs + " samples damaged by an earlier cut");
        boolean cut = true;
        for (int i = 0; i < sum.length; i++) if (sum[i] > 32_767) cut &= ours[i] == 32_767; else if (sum[i] < -32_768) cut &= ours[i] == -32_768;
        check(cut, "a sum that does not fit is cut at the ceiling, never turned over");
    }

    static void folds() {
        for (int ch : new int[]{3, 4, 5, 6, 7, 8}) {
            float[][] g = StereoDownmix.gains(ch);
            boolean both = g != null && g.length == ch;
            float left = 0, right = 0;
            if (both) for (float[] x : g) { left += x[0]; right += x[1]; }
            check(both && Math.abs(left - right) < 1e-4, ch + " channels to stereo: as much on the left as on the right");
        }
        for (int ch : new int[]{7, 8}) {
            float[] c = SurroundUpmix.coefficients(ch);
            boolean all = c != null && c.length == ch * 6;
            if (all) for (int in = 0; in < ch; in++) { float p = 0; for (int o = 0; o < 6; o++) p += c[in * 6 + o] * c[in * 6 + o]; all &= p > 0.45f; }
            check(all, ch + " channels to 5.1: none is lost");
        }
        for (int ch = 3; ch <= 8; ch++) {
            androidx.media3.common.audio.ChannelMixingMatrix m = com.fadcam.ui.faditor.audio.live.OneFormatPeek.toStereo(ch);
            boolean same = true;
            for (int in = 0; in < ch; in++) for (int o = 0; o < 2; o++) same &= m.getMixingCoefficient(in, o) == StereoDownmix.gains(ch)[in][o];
            check(same, "the editor folds " + ch + " channels as the film does");
        }
    }

    public static void main(String[] a) throws Exception {
        rates();
        lengths();
        mixing();
        folds();
        System.out.println("MixSoundTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
