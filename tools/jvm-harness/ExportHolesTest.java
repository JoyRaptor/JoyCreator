package androidx.media3.transformer;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.decoder.DecoderInputBuffer;

import com.fadcam.ui.faditor.export.PieceSpan;
import com.google.common.collect.ImmutableList;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STU-exportholes: a film whose sound has holes (its recorder lost blocks; the pieces after them keep their right times), exported
 * without Clean. Where does each second's click end up?
 *
 * <p>The REAL sound path of the export from the decoder's output to the encoder's input: Media3's own AudioGraphInput (the patched
 * one the app is built with) with the app's own ClockFit, PieceSpan and SpanEnd in it, fed 1024-sample pieces with their times as
 * ExoAssetLoaderAudioRenderer feeds them (what lies before the clip's start is cut off to the sample). Only the AAC itself is not
 * there: the pieces are made here. In Media3's package because AudioGraphInput is its own.</p>
 */
public final class ExportHolesTest {
    static final int PIECE = 1024;
    static final String APP = "com.fadcam.ui.faditor.export.";
    static int RATE = 48000, LENGTH = 60;
    /** A click every so many seconds. */
    static int EVERY = 1;
    static final double MAY = 25;   // ms, about a piece
    static int pass, fail;

    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    /** A film: its pieces' times (us) and, for each, the sample of the true sound it begins with. */
    static final class Source {
        final String name;
        final List<Long> pts = new ArrayList<>();
        final List<Integer> from = new ArrayList<>();
        final int rate = RATE, seconds = LENGTH;
        int sides = 1;
        double missing, fast;
        boolean[] gone = new boolean[LENGTH + 1];
        boolean has(int second) { return !gone[second]; }
        Source(String name) { this.name = name; }
        long[] times() { return pts.stream().mapToLong(Long::longValue).toArray(); }
    }

    interface Lost { boolean at(double second); }

    /**
     * @param fast    how much more sound the microphone gives than its clock says, 0.001 = our old recorders
     * @param bunch   so many pieces are stamped at once, all within a few ms, as the old recorders' encoder gave them; 1 = each its own
     * @param shakeMs each stamp is off by up to this
     */
    static Source source(String name, double fast, int bunch, double shakeMs, Lost lost) {
        Source s = new Source(name);
        for (int i = 0; (i + 1) * (long) PIECE <= (long) LENGTH * RATE * (1 + fast); i++) {
            double real = i * (double) PIECE / RATE / (1 + fast);     // the moment it was heard, by the clock
            int first = i - i % 8;
            if (lost.at(first * (double) PIECE / RATE)) {
                s.missing += PIECE * 1000.0 / RATE;
                int next = (int) Math.ceil(real);
                if (next <= LENGTH && next < real + (PIECE + 0.0) / RATE) s.gone[next] = true;   // the click went with it
                continue;
            }   // blocks go eight pieces at a time
            double stamp = bunch == 1 ? real : (i - i % bunch) * (double) PIECE / RATE / (1 + fast) + (i % bunch) * (bunch == 8 ? 0.003 : 0.0003);
            stamp += shakeMs / 1000 * Math.sin(i * 2.399);
            s.pts.add(Math.max(0, Math.round(stamp * 1e6)));
            s.from.add(i * PIECE);
        }
        s.fast = fast;
        return s;
    }

    /** The true sound: a quiet hum, and at every whole second by the clock 20 ms of 3 kHz. */
    static short sample(long n, Source s) {
        double t = n / (double) s.rate / (1 + s.fast), in = t - Math.floor(t);
        double x = 0.02 * Math.sin(2 * Math.PI * 200 * t) + (t >= 0.5 && in < 0.02 && Math.round(Math.floor(t)) % EVERY == 0 ? 0.5 * Math.sin(2 * Math.PI * 3000 * in) : 0);
        return (short) Math.round(32767 * x);
    }

    /** A clip: its film and the stretch of it that plays. */
    static final class Cut {
        final Source s;
        final long in, out;
        Cut(Source s, long in, long out) { this.s = s; this.in = in; this.out = out; }
    }

    /** What the export puts on a clip's sound (ExportManager.fitToSpan), with the app's own pieces; {@code before} = as it was. */
    static List<AudioProcessor> steps(Cut c, double speed, boolean first, boolean before) throws Exception {
        List<AudioProcessor> aps = new ArrayList<>();
        long[] pts = c.s.times();
        Class<?> fit = Class.forName(APP + "ClockFit"), holes = Class.forName(APP + "SoundHoles");
        if (before) {
            Method of = fit.getDeclaredMethod("of", long[].class, int.class, long.class, long.class);
            of.setAccessible(true);
            PieceSpan.addTo(aps, (float) speed, (Float) of.invoke(null, pts, c.s.rate, c.in, c.out), c.out - c.in);
            return aps;
        }
        Method add = PieceSpan.class.getDeclaredMethod("addTo", List.class, float.class, long[].class, int.class, holes, long.class, long.class);
        add.setAccessible(true);
        add.invoke(null, aps, (float) speed, pts, c.s.rate, holes.getMethod("in", long[].class, int.class).invoke(null, pts, c.s.rate), c.in, c.out);
        if (first) {
            Method m = PieceSpan.class.getDeclaredMethod("firstOfRow", List.class);
            m.setAccessible(true);
            m.invoke(null, aps);
        }
        return aps;
    }

    /** Exported: the clips one after the other, at one speed. One side of the sound. */
    static short[] exported(double speed, boolean before, Cut... cuts) throws Exception {
        ShortSink out = new ShortSink(cuts[0].s.sides);
        AudioGraph whole = new AudioGraph(new DefaultAudioMixer.Factory(), ImmutableList.of());
        AudioGraphInput graph = null;
        for (int k = 0; k < cuts.length; k++) {
            Source s = cuts[k].s;
            long inMs = cuts[k].in, outMs = cuts[k].out;
            Format format = new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(s.rate).setChannelCount(s.sides)
                    .setPcmEncoding(C.ENCODING_PCM_16BIT).build();
            EditedMediaItem item = new EditedMediaItem.Builder(new MediaItem.Builder().build())
                    .setEffects(new Effects(steps(cuts[k], speed, k == 0, before), ImmutableList.of())).build();
            if (graph == null) graph = whole.registerInput(item, format);
            graph.onMediaItemChanged(item, (outMs - inMs) * 1000, format, k == cuts.length - 1);
            drain(whole, out);
            for (int i = 0; i < s.pts.size(); i++) {
                long at = s.pts.get(i) - inMs * 1000;
                if (s.pts.get(i) >= outMs * 1000) break;
                int skip = at >= 0 ? 0 : (int) Math.min(PIECE, (-at * s.rate + 500_000) / 1_000_000);
                if (skip == PIECE) continue;
                ByteBuffer b = ByteBuffer.allocateDirect((PIECE - skip) * 2 * s.sides).order(ByteOrder.nativeOrder());
                for (int j = skip; j < PIECE; j++) for (int c = 0; c < s.sides; c++) b.putShort(sample(s.from.get(i) + j, s));
                b.flip();
                queue(graph, whole, out, b, Math.max(0, at), false);
            }
            queue(graph, whole, out, null, 0, true);     // after every clip: SequenceAssetLoader hands it on, and what is missing is made up there
        }
        for (int i = 0; i < 1_000_000 && !whole.isEnded(); i++) drain(whole, out);
        if (!whole.isEnded()) throw new AssertionError("the export's sound never ended");
        whole.reset();
        return out.all();
    }
    static void queue(AudioGraphInput graph, AudioGraph whole, ShortSink out, ByteBuffer pcm, long us, boolean end) throws Exception {
        DecoderInputBuffer in;
        int tries = 0;
        while ((in = graph.getInputBuffer()) == null) { drain(whole, out); if (++tries > 1_000_000) throw new AssertionError("the export's sound takes nothing more"); }
        if (end) in.addFlag(C.BUFFER_FLAG_END_OF_STREAM);
        else {
            in.ensureSpaceForWrite(pcm.remaining());
            in.data.put(pcm).flip();
            in.timeUs = us;
        }
        graph.queueInputBuffer();
        drain(whole, out);
    }

    static void drain(AudioGraph graph, ShortSink out) throws Exception {
        for (int idle = 0; idle < 4; ) {
            ByteBuffer b = graph.getOutput();
            if (!b.hasRemaining()) { idle++; continue; }
            idle = 0;
            out.add(b);
        }
    }

    static final class ShortSink {
        short[] x = new short[1 << 20];
        int n;
        final int sides;
        ShortSink(int sides) { this.sides = sides; }
        void add(ByteBuffer b) {
            while (b.remaining() >= 2 * sides) {
                if (n == x.length) x = java.util.Arrays.copyOf(x, n * 2);
                x[n++] = b.order(ByteOrder.nativeOrder()).getShort();
                b.position(b.position() + 2 * (sides - 1));
            }
        }
        short[] all() { return java.util.Arrays.copyOf(x, n); }
    }

    /** Where the clicks begin, ms: loud after 200 ms without a loud sample. */
    static List<Double> clicks(short[] x, int rate) {
        List<Double> l = new ArrayList<>();
        long last = -rate;
        for (int i = 0; i < x.length; i++) {
            if (Math.abs(x[i]) < 4000) continue;
            if (i - last > rate * 2 / 10) l.add(i * 1000.0 / rate);
            last = i;
        }
        return l;
    }

    static Cut[] of(Source s, long... inOut) {
        Cut[] c = new Cut[inOut.length / 2];
        for (int i = 0; i < c.length; i++) c[i] = new Cut(s, inOut[2 * i], inOut[2 * i + 1]);
        return c;
    }

    static void film(String how, double speed, double may, Cut... cuts) throws Exception {
        film(how, speed, may, true, cuts);
        film(how, speed, may, false, cuts);
    }

    /** As it was: told. As it is: asked. */
    static void film(String how, double speed, double may, boolean before, Cut... cuts) throws Exception {
        short[] x = exported(speed, before, cuts);
        int rate = cuts[0].s.rate;
        List<Double> want = new ArrayList<>();
        double at = 0;
        // A row that begins in a hole begins as late as the hole is long, whatever its speed (HoleFill.firstOfRow): faster, a little is not heard.
        long late = 0;
        for (long p : cuts[0].s.pts) if (p >= cuts[0].in * 1000) { late = p / 1000 - cuts[0].in; break; }
        if (before || speed <= 1 || late < 40) late = 0;
        for (Cut c : cuts) {
            for (int i = 1; i < c.s.seconds; i++) {
                double t = i * 1000.0;
                if (t >= c.in && t < c.out && c.s.has(i) && at + (t - c.in) / speed >= late) want.add(at + (t - c.in) / speed);
            }
            at += (c.out - c.in) / speed;
        }
        List<Double> got = clicks(x, rate);
        double worst = 0;
        int n = Math.min(got.size(), want.size());
        for (int i = 0; i < n; i++) worst = Math.max(worst, Math.abs(got.get(i) - want.get(i)));
        boolean right = got.size() == want.size() && worst <= may, length = Math.abs(x.length * 1000.0 / rate - at) < 30;
        String told = String.format(Locale.US, "%s, speed %.1f%s: %.1f s missing; %d of %d clicks; off by %+.0f, %+.0f, %+.0f ms (start, middle, end), most %.0f; %.3f s of %.3f",
                cuts[0].s.name, speed, how, cuts[0].s.missing / 1000, got.size(), want.size(), n == 0 ? Double.NaN : got.get(0) - want.get(0),
                n == 0 ? Double.NaN : got.get(n / 2) - want.get(n / 2), n == 0 ? Double.NaN : got.get(n - 1) - want.get(n - 1), worst, x.length / (double) rate, at / 1000);
        if (before) System.out.println("before " + told);
        else check(right && length, "now    " + told);
    }

    /** How far the clicks of a film are off now, each from the nearest right place. */
    static double worst(double speed, Cut... cuts) throws Exception {
        double most = 0, at = 0;
        List<Double> want = new ArrayList<>();
        for (Cut c : cuts) {
            for (int i = 1; i < c.s.seconds; i++) if (i * 1000 >= c.in && i * 1000 < c.out) want.add(at + (i * 1000 - c.in) / speed);
            at += (c.out - c.in) / speed;
        }
        for (double g : clicks(exported(speed, false, cuts), cuts[0].s.rate)) {
            double near = 1e9;
            for (double w : want) near = Math.min(near, Math.abs(g - w));
            most = Math.max(most, near);
        }
        return most;
    }

    static void untouched(Source s, String what) throws Exception {
        boolean fill = false;
        for (AudioProcessor ap : steps(new Cut(s, 0, s.seconds * 1000L), 1, false, false)) fill |= ap.getClass().getSimpleName().equals("HoleFill");
        check(!fill, what + ": no silence is laid anywhere, the path is as it was");
    }

    public static void main(String[] a) throws Exception {
        Lost none = t -> false, small = t -> t % 2 >= 0.3 && t % 2 < 0.47;
        Source whole = source("no holes", 0, 1, 0, none), many = source("many small holes", 0, 1, 0, small);
        Source[] films = {whole, source("one large hole", 0, 1, 0, t -> t >= 15.05 && t < 15.6), many,
                source("old camera film", 0.001, 1, 0, t -> t % 7 >= 3.3 && t % 7 < 3.47),
                source("screen film", 0, 1, 4, t -> t % 11 >= 4.3 && t % 11 < 4.65)};
        for (Source s : films) for (double speed : new double[]{0.5, 1, 1.5}) {
            film("", speed, MAY, of(s, 0, 60_000));
            film(", cut out 20.5 to 30.5 s", speed, MAY, of(s, 0, 20_500, 30_500, 60_000));
        }
        // Stamped in bunches. What Media3 takes for a clip goes by the stamps, so a cut is up to a bunch off, with holes or without:
        // not this fault. So a cut film is asked to be no worse than the same film without holes.
        for (int bunch : new int[]{8, 64}) {
            String name = bunch == 8 ? "stamped in eights" : "stamped 64 at once";
            Source full = source(name, 0.001, bunch, 0, none), some = source(name + ", small holes", 0.001, bunch, 0, bunch == 8 ? small : t -> t % 8 >= 4.3 && t % 8 < 4.47);
            for (double speed : new double[]{0.5, 1, 1.5}) {
                film("", speed, MAY, of(full, 0, 60_000));
                // where in a bunch of 64 the hole is, no stamp tells: the clicks between may be off by the hole itself
                film("", speed, bunch == 8 ? MAY : MAY + 171 / speed, of(some, 0, 60_000));
                double cut = worst(speed, of(full, 0, 20_500, 30_500, 60_000));
                if (bunch == 8) film(", cut out 20.5 to 30.5 s (without holes most " + Math.round(cut) + ")", speed, cut + MAY, of(some, 0, 20_500, 30_500, 60_000));
                else {      // the second at the cut can be lost with the bunch it is in, as without holes: each click from its nearest place
                    double most = worst(speed, of(some, 0, 20_500, 30_500, 60_000));
                    check(most <= cut + MAY + 171 / speed, String.format(Locale.US, "now    %s, speed %.1f, cut out 20.5 to 30.5 s: most %.0f ms, without holes %.0f", some.name, speed, most, cut));
                }
            }
        }
        // where a clip begins and ends
        Source big = source("a hole of 6 s", 0, 1, 0, t -> t >= 15.05 && t < 21);
        film("", 1, MAY, of(big, 0, 60_000));
        film(", the cut in it: 0 to 18.5, 18.5 to 60 s", 1, MAY, of(big, 0, 18_500, 18_500, 60_000));
        film(", the cut in it", 1.5, MAY, of(big, 0, 18_500, 18_500, 60_000));
        film(", the first clip begins in it: 18.5 to 40 s", 1, MAY, of(big, 18_500, 40_000));
        film(", the first clip begins in it, another after it", 1, MAY, of(big, 18_500, 40_000, 40_000, 60_000));
        film(", the first clip ends in it, another after it", 1, MAY, of(big, 5000, 17_500, 30_000, 60_000));
        film(", the first clip begins in it", 1.5, MAY, of(big, 18_500, 40_000, 40_000, 60_000));
        Source late = source("its first 2.5 s are missing", 0, 1, 0, t -> t < 2.5);
        film("", 1, MAY, of(late, 0, 60_000));
        film(", after another clip", 1, MAY, new Cut(whole, 0, 10_000), new Cut(late, 0, 60_000));
        film(", after another clip", 1.5, MAY, new Cut(whole, 0, 10_000), new Cut(late, 0, 60_000));
        Source early = source("its last 5 s are missing", 0, 1, 0, t -> t > 55);
        film(", and another clip after it", 1, MAY, new Cut(early, 0, 60_000), new Cut(whole, 0, 10_000));
        film(", cut right at a hole: 0 to 14.3, 14.3 to 60 s", 1, MAY, of(many, 0, 14_300, 14_300, 60_000));
        film(", many cuts in one film", 1, MAY, of(many, 0, 5500, 5500, 9500, 20_500, 33_300, 2500, 12_400, 50_400, 60_000));
        // other sounds
        RATE = 44100;
        film("", 1, MAY, of(source("44.1 kHz", 0, 1, 0, small), 0, 60_000));
        RATE = 48000;
        Source both = source("two sides", 0, 1, 0, small);
        both.sides = 2;
        film("", 1, MAY, of(both, 0, 60_000));
        // what is no hole
        untouched(whole, "no holes");
        untouched(source("", 0, 1, 9, none), "times uneven by 9 ms either way");
        untouched(source("", 0, 8, 2, none), "stamped in eights");
        untouched(source("", 0.001, 64, 0, none), "stamped 64 at once");
        LENGTH = 600;
        for (double drift : new double[]{0.001, -0.001}) {
            Source s = source(String.format(Locale.US, "ten minutes, a clock %.1f %% off", drift * 100), drift, 1, 3, none);
            untouched(s, s.name);
            film("", 1, drift > 0 ? MAY : 1000, of(s, 0, 600_000));
        }
        LENGTH = 60;
        // a step back after a hole: 300 ms missing at 20 s, and from 30 s on the pieces are stamped 200 ms too early; at 40 s 300 ms more
        Source back = source("a hole, a step back, a hole", 0, 1, 0, t -> t >= 20.1 && t < 20.35 || t >= 40.1 && t < 40.35);
        for (int i = 0; i < back.pts.size(); i++) if (back.pts.get(i) >= 30_500_000L) back.pts.set(i, back.pts.get(i) - 200_000L);
        for (int i = 1; i < back.pts.size(); i++) back.pts.set(i, Math.max(back.pts.get(i), back.pts.get(i - 1) + 10));   // as a film's writer puts them
        Object found = Class.forName(APP + "SoundHoles").getMethod("in", long[].class, int.class).invoke(null, back.times(), RATE);
        long ms = (Long) found.getClass().getMethod("missingUs").invoke(found) / 1000;
        check(Math.abs(ms - (Math.round(back.missing) - 200)) <= 12, "a step back of 200 ms is taken off the next hole: " + Math.round(back.missing) + " ms missing, " + ms + " laid");
        // a film of 54 minutes, as the owner's: 111 blocks lost
        LENGTH = 54 * 60;
        Source owner = source("54 minutes", 0, 8, 0, t -> t % 29 >= 7.3 && t % 29 < 7.47);
        long[] times = owner.times();
        Method in = Class.forName(APP + "SoundHoles").getMethod("in", long[].class, int.class);
        in.invoke(null, times, RATE);
        long t0 = System.nanoTime();
        found = in.invoke(null, times, RATE);
        double took = (System.nanoTime() - t0) / 1e6;
        ms = (Long) found.getClass().getMethod("missingUs").invoke(found) / 1000;
        check(Math.abs(ms - owner.missing) < 5 && took < 500, String.format(Locale.US, "54 minutes, %d pieces: %d holes, %.1f s, of %.1f s missing, found in %.1f ms here",
                times.length, (Integer) found.getClass().getMethod("count").invoke(found), ms / 1000.0, owner.missing / 1000, took));
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}