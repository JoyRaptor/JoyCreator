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
    static final int RATE = 48000, PIECE = 1024, EIGHT = 8 * PIECE;
    static final double MAY = 25;   // ms, about a piece
    static int pass, fail;

    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    /** A film of a minute: its pieces' times (us) and, for each, the sample of the true sound it begins with. */
    static final class Source {
        final String name;
        final List<Long> pts = new ArrayList<>();
        final List<Integer> from = new ArrayList<>();
        double missing, fast;
        Source(String name) { this.name = name; }
        long[] times() { return pts.stream().mapToLong(Long::longValue).toArray(); }
    }

    interface Lost { boolean at(double second); }

    /**
     * @param fast    how much more sound the microphone gives than its clock says, 0.001 = our old recorders
     * @param eights  the pieces are stamped eight at a time, all eight within a few ms, as the old recorders' encoder gave them
     * @param shakeMs each stamp is off by up to this
     */
    static Source source(String name, double fast, boolean eights, double shakeMs, Lost lost) {
        Source s = new Source(name);
        for (int i = 0; (i + 1) * (long) PIECE <= 60L * RATE * (1 + fast); i++) {
            double real = i * (double) PIECE / RATE / (1 + fast);     // the moment it was heard, by the clock
            int first = i - i % 8;
            if (lost.at(first * (double) PIECE / RATE)) { s.missing += PIECE * 1000.0 / RATE; continue; }   // blocks go eight pieces at a time
            double stamp = eights ? first * (double) PIECE / RATE / (1 + fast) + (i % 8) * 0.003 : real;
            stamp += shakeMs / 1000 * Math.sin(i * 2.399);
            s.pts.add(Math.max(0, Math.round(stamp * 1e6)));
            s.from.add(i * PIECE);
        }
        s.fast = fast;
        return s;
    }

    /** The true sound: a quiet hum, and at every whole second by the clock 20 ms of 3 kHz. */
    static short sample(long n, double fast) {
        double t = n / (double) RATE / (1 + fast), in = t - Math.floor(t);
        double x = 0.02 * Math.sin(2 * Math.PI * 200 * t) + (t >= 0.5 && in < 0.02 ? 0.5 * Math.sin(2 * Math.PI * 3000 * in) : 0);
        return (short) Math.round(32767 * x);
    }

    /** Exported: pieces of the film one after the other, each {from ms, to ms}, at one speed. */
    static short[] exported(Source s, double speed, long[]... cuts) throws Exception {
        Format format = new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(RATE).setChannelCount(1)
                .setPcmEncoding(C.ENCODING_PCM_16BIT).build();
        ShortSink out = new ShortSink();
        AudioGraphInput graph = null;
        for (int k = 0; k < cuts.length; k++) {
            long inMs = cuts[k][0], outMs = cuts[k][1];
            Method of = Class.forName("com.fadcam.ui.faditor.export.ClockFit").getDeclaredMethod("of", long[].class, int.class, long.class, long.class);
            of.setAccessible(true);
            float fit = (Float) of.invoke(null, s.times(), RATE, inMs, outMs);
            List<AudioProcessor> aps = new ArrayList<>();
            PieceSpan.addTo(aps, (float) speed, fit, outMs - inMs);
            EditedMediaItem item = new EditedMediaItem.Builder(new MediaItem.Builder().build()).setEffects(new Effects(aps, ImmutableList.of())).build();
            if (graph == null) graph = new AudioGraphInput(AudioProcessor.AudioFormat.NOT_SET, item, format);
            graph.onMediaItemChanged(item, (outMs - inMs) * 1000, format, k == cuts.length - 1);
            drain(graph, out);
            for (int i = 0; i < s.pts.size(); i++) {
                long at = s.pts.get(i) - inMs * 1000;
                if (s.pts.get(i) >= outMs * 1000) break;
                int skip = at >= 0 ? 0 : (int) Math.min(PIECE, (-at * RATE + 500_000) / 1_000_000);
                if (skip == PIECE) continue;
                ByteBuffer b = ByteBuffer.allocateDirect((PIECE - skip) * 2).order(ByteOrder.nativeOrder());
                for (int j = skip; j < PIECE; j++) b.putShort(sample(s.from.get(i) + j, s.fast));
                b.flip();
                queue(graph, out, b, Math.max(0, at), false);
            }
            if (k == cuts.length - 1) queue(graph, out, null, 0, true);
        }
        for (int i = 0; i < 1_000_000 && !graph.isEnded(); i++) drain(graph, out);
        if (!graph.isEnded()) throw new AssertionError("the export's sound never ended");
        graph.release();
        return out.all();
    }

    static void queue(AudioGraphInput graph, ShortSink out, ByteBuffer pcm, long us, boolean end) throws Exception {
        DecoderInputBuffer in;
        int tries = 0;
        while ((in = graph.getInputBuffer()) == null) { drain(graph, out); if (++tries > 1_000_000) throw new AssertionError("the export's sound takes nothing more"); }
        if (end) in.addFlag(C.BUFFER_FLAG_END_OF_STREAM);
        else {
            in.ensureSpaceForWrite(pcm.remaining());
            in.data.put(pcm).flip();
            in.timeUs = us;
        }
        graph.queueInputBuffer();
        drain(graph, out);
    }

    static void drain(AudioGraphInput graph, ShortSink out) throws Exception {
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
        void add(ByteBuffer b) {
            while (b.remaining() >= 2) {
                if (n == x.length) x = java.util.Arrays.copyOf(x, n * 2);
                x[n++] = b.order(ByteOrder.nativeOrder()).getShort();
            }
        }
        short[] all() { return java.util.Arrays.copyOf(x, n); }
    }

    /** Where the clicks begin, ms: loud after 300 ms without a loud sample. */
    static List<Double> clicks(short[] x) {
        List<Double> l = new ArrayList<>();
        long last = -RATE;
        for (int i = 0; i < x.length; i++) {
            if (Math.abs(x[i]) < 4000) continue;
            if (i - last > RATE * 3 / 10) l.add(i * 1000.0 / RATE);
            last = i;
        }
        return l;
    }

    static void film(Source s, double speed, boolean cut) throws Exception {
        long[][] cuts = cut ? new long[][]{{0, 20_500}, {30_500, 60_000}} : new long[][]{{0, 60_000}};
        short[] x = exported(s, speed, cuts);
        List<Double> want = new ArrayList<>();
        double at = 0;
        for (long[] c : cuts) {
            for (long t = 1000; t < 60_000; t += 1000) if (t >= c[0] && t < c[1]) want.add(at + (t - c[0]) / speed);
            at += (c[1] - c[0]) / speed;
        }
        List<Double> got = clicks(x);
        String who = String.format(Locale.US, "%s, speed %.1f%s", s.name, speed, cut ? ", cut out 20.5 to 30.5 s" : "");
        // in order: the clicks are all there, only perhaps elsewhere
        double worst = 0;
        int n = Math.min(got.size(), want.size());
        for (int i = 0; i < n; i++) worst = Math.max(worst, Math.abs(got.get(i) - want.get(i)));
        check(got.size() == want.size() && worst <= MAY, String.format(Locale.US,
                "%s: %.1f s missing; %d of %d clicks; off by %+.0f ms at the start, %+.0f in the middle, %+.0f at the end", who, s.missing / 1000,
                got.size(), want.size(), n == 0 ? Double.NaN : got.get(0) - want.get(0), n == 0 ? Double.NaN : got.get(n / 2) - want.get(n / 2),
                n == 0 ? Double.NaN : got.get(n - 1) - want.get(n - 1)));
        check(Math.abs(x.length * 1000.0 / RATE - at) < 30, who + String.format(Locale.US, ": as long as the picture, %.3f s", x.length / (double) RATE));
    }

    public static void main(String[] a) throws Exception {
        Lost none = t -> false, small = t -> t % 2 >= 0.3 && t % 2 < 0.3 + EIGHT / (double) RATE;
        Source[] films = {
                source("no holes", 0, false, 0, none),
                source("one large hole", 0, false, 0, t -> t >= 15.05 && t < 15.6),
                source("many small holes", 0, false, 0, small),
                source("old camera film", 0.001, false, 0, t -> t % 7 >= 3.3 && t % 7 < 3.3 + EIGHT / (double) RATE),
                source("screen film", 0, false, 4, t -> t % 11 >= 4.3 && t % 11 < 4.65),
                source("stamped in eights, no holes", 0.001, true, 0, none),
                source("stamped in eights, small holes", 0.001, true, 0, small),
        };
        for (Source s : films) for (double speed : new double[]{1, 1.5}) for (boolean cut : new boolean[]{false, true}) film(s, speed, cut);
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}