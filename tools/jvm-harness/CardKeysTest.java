package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import java.util.Random;

/**
 * A sound card with keys: reading them is light, and every sample is the one it was before that was so.
 *
 * <p>"As it was": the echo and the room get a card made the old way ({@link #atAsItWas}); the EQ runs as EqAsItWas, which
 * run-cardkeys.sh makes of the EQ of today with every reading of a key done by {@link EqBand#all(AudioFxCard, double)}.</p>
 */
public final class CardKeysTest {
    static final int SR = 48000, SECONDS = 12;
    static int pass, fail;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    static String f(String s, Object... a) { return String.format(Locale.US, s, a); }

    /** {@code keys} keys within the sound; on the 20 ms of a 960 sample buffer where {@code edge}, else anywhere. */
    static AudioFxStack stack(String id, boolean linear, int keys, boolean edge) {
        AudioFxStack s = new AudioFxStack();
        AudioFxCard c = s.add(id);
        if (id.equals(AudioFxTypes.EQ)) {
            for (int i = 0; i < EqBand.MAX; i++) new EqBand(i == 0 ? EqBand.LOW_CUT : i == 7 ? EqBand.HIGH_SHELF : EqBand.PEAK, i != 5, 60 * Math.pow(2, i), i % 2 == 0 ? 5 : -7, 1).to(c, i);
            c.set("linear", linear ? 1 : 0);
        }
        Random r = new Random(keys * 31L + id.hashCode());
        for (int k = 0; k < keys; k++) {
            long ms = keys == 1 ? 5000 : (long) k * SECONDS * 1000 / keys;
            ms = edge ? Math.round(ms / 20.0) * 20 : ms + r.nextInt(17);
            c.addKey(ms);
            for (AudioFxTypes.Param p : c.type().params) {
                // some knobs stay from one key to the next, some move, some go to nothing
                if (p.keyed && r.nextInt(3) > 0) c.setAt(p.name, r.nextInt(5) == 0 ? Math.max(p.min, 0) : p.min + (p.max - p.min) * r.nextFloat(), ms);
            }
        }
        return s;
    }

    static AudioFxCard atAsItWas(AudioFxCard card, double ms) {
        AudioFxCard c = card.copy();
        for (long t : c.keyTimes()) c.dropKey(t);
        for (AudioFxTypes.Param p : c.type().params) if (p.keyed) c.set(p.name, card.getAt(p.name, ms));
        return c;
    }

    static short[] sound() {
        Random r = new Random(5);
        short[] x = new short[SR * SECONDS * 2];
        for (int i = 0; i < x.length / 2; i++) {
            double t = i / (double) SR, v = 6000 * Math.sin(2 * Math.PI * 180 * t) + 4000 * Math.sin(2 * Math.PI * 1900 * t);
            x[2 * i] = (short) (v + 2500 * r.nextGaussian());
            x[2 * i + 1] = (short) (v - 2500 * r.nextGaussian());
        }
        return x;
    }

    interface Before { void buffer(long at, int frames); }

    static short[] run(AudioProcessor p, short[] in, int[] sizes, Before before) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(SR, 2, C.ENCODING_PCM_16BIT));
        p.flush();
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        for (int off = 0, k = 0; off < in.length; k++) {
            int n = Math.min(sizes[k % sizes.length] * 2, in.length - off);
            if (before != null) before.buffer(off / 2, n / 2);
            ByteBuffer b = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.nativeOrder());
            b.asShortBuffer().put(in, off, n);
            p.queueInput(b);
            take(p, all);
            off += n;
        }
        p.queueEndOfStream();
        take(p, all);
        short[] out = new short[all.size() / 2];
        ByteBuffer.wrap(all.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer().get(out);
        return out;
    }

    static void take(AudioProcessor p, java.io.ByteArrayOutputStream all) {
        ByteBuffer o = p.getOutput();
        byte[] x = new byte[o.remaining()];
        o.get(x);
        all.write(x, 0, x.length);
    }

    static short[] asItWas(AudioFxStack s, short[] in, int[] sizes) throws Exception {
        AudioFxCard c = s.copy().get(0);
        double per = 1000.0 / SR;
        if (c.id.equals(AudioFxTypes.EQ)) {
            EqAsItWas p = new EqAsItWas();
            p.setCard(c);
            return run(p, in, sizes, c.hasKeys() ? (at, n) -> p.clock(c, at * per, per) : null);
        }
        AudioProcessor p = AudioFxRunners.newProcessor(c.id);
        AudioFxRunners.applyParams(p, c);
        return run(p, in, sizes, c.hasKeys() ? (at, n) -> AudioFxRunners.applyParams(p, atAsItWas(c, at * per + n * per / 2)) : null);
    }

    static long allocated() {
        return ((com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean()).getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    public static void main(String[] a) throws Exception {
        short[] in = sound();
        String[][] cards = {{AudioFxTypes.ECHO, ""}, {AudioFxTypes.REVERB, ""}, {AudioFxTypes.EQ, ""}, {AudioFxTypes.EQ, "linear"}};
        for (String[] card : cards) for (int keys : new int[]{0, 1, 12, 360}) for (boolean edge : new boolean[]{true, false}) {
            AudioFxStack s = stack(card[0], !card[1].isEmpty(), keys, edge);
            int[] sizes = edge ? new int[]{960} : new int[]{1024, 331, 2048, 64, 7};
            short[] was = asItWas(s, in, sizes), is = run(new AudioFxCardChain(s), in, sizes, null);
            int first = java.util.Arrays.mismatch(was, is), changed = 0;
            for (int i = 0; i < Math.min(in.length, is.length); i++) if (is[i] != in[i]) changed++;
            check(first < 0 && is.length == in.length && changed > in.length / 4, f("%s %s, %d keys %s: every one of %d samples as it was%s; %d %% of them changed by the card",
                    card[0], card[1], s.get(0).keyTimes().size(), edge ? "on the buffers' edges" : "anywhere, buffers of five sizes", is.length, first < 0 ? "" : ", but not from " + first, 100L * changed / in.length));
        }

        // every band as it was, at any moment: on a key, just beside it, before the first, after the last, forwards and back
        AudioFxCard eq = stack(AudioFxTypes.EQ, false, 360, false).get(0);
        EqKeys keys = new EqKeys(eq);
        Random r = new Random(9);
        java.util.List<Long> times = eq.keyTimes();
        int wrong = 0, asked = 0;
        for (int i = 0; i < 60000; i++) {
            double ms = i % 3 == 0 ? times.get(r.nextInt(times.size())) + (r.nextInt(5) - 2) * 0.5 : i % 3 == 1 ? i * SECONDS * 1000 / 60000.0 : r.nextDouble() * (SECONDS + 2) * 1000 - 1000;
            EqBand[] was = EqBand.all(eq, ms), is = keys.at(ms);
            for (int b = 0; b < EqBand.MAX; b++, asked++)
                if (was[b].type != is[b].type || was[b].on != is[b].on || bits(was[b].hz) != bits(is[b].hz) || bits(was[b].gainDb) != bits(is[b].gainDb) || bits(was[b].q) != bits(is[b].q)) wrong++;
        }
        check(wrong == 0, f("%d bands read at any moment, %d not as they were", asked, wrong));

        // light: what one second of sound asks of the memory. With 360 keys in these 12 s it passes 30 of them, a few KB each; it was 3400 to 4900 KB
        for (String id : new String[]{AudioFxTypes.ECHO, AudioFxTypes.REVERB, AudioFxTypes.EQ}) {
            double[] kb = new double[3];
            for (int i = 0; i < 3; i++) {
                AudioFxCardChain c = new AudioFxCardChain(stack(id, false, new int[]{0, 1, 360}[i], false));
                run(c, java.util.Arrays.copyOf(in, SR), new int[]{1024}, null);
                c.flush();
                ByteBuffer b = ByteBuffer.allocateDirect(4096).order(ByteOrder.nativeOrder());
                long was = allocated();
                for (int k = 0; k < SR / 1024; k++) { b.clear(); c.queueInput(b); c.getOutput(); }
                kb[i] = (allocated() - was) / 1024.0;
            }
            check(kb[1] < 100 && kb[2] < 250, f("%s: a second of sound asks for %.0f KB without keys, %.0f KB with one, %.0f KB with 360", id, kb[0], kb[1], kb[2]));
        }

        for (String[] card : cards) {
            StringBuilder t = new StringBuilder();
            for (int n : new int[]{0, 1, 12, 360}) {
                double best = 1e9;
                for (int k = 0; k < 4; k++) {
                    AudioFxCardChain c = new AudioFxCardChain(stack(card[0], !card[1].isEmpty(), n, false));
                    long from = System.nanoTime();
                    run(c, in, new int[]{1024}, null);
                    best = Math.min(best, (System.nanoTime() - from) / 1e6);
                }
                t.append(f("  %d keys %.0f ms", n, best));
            }
            System.out.println("TIME  " + card[0] + " " + card[1] + ", " + SECONDS + " s of sound:" + t);
        }
        System.out.println("CardKeysTest: " + pass + " ok, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static long bits(double v) { return Double.doubleToRawLongBits(v); }
}
