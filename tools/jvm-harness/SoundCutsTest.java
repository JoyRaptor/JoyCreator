package androidx.media3.transformer;

import android.media.MediaCodec;
import android.view.Surface;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.Clock;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.exoplayer.FormatHolder;
import androidx.media3.exoplayer.RendererConfiguration;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.SampleStream;

import com.google.common.collect.ImmutableList;

import java.lang.reflect.Constructor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * AUD-late, so it can never come back: a sound cut into 25 pieces, and into 200, must come out of an export sample for sample
 * where the pieces put it. Until 12-22 every piece began on the next stored packet and ended on a whole one, and what came
 * after it was that much later: 0.8 s in a twelve-second film with a WAV cut 25 times (Note 9).
 *
 * <p>This runs Media3's own sound renderer and audio graph with our patch in them, and our own end of a piece (SpanEnd), as an
 * export does. Only the file and the phone's decoder are stand-ins: the file gives packets of the size its format has, from a
 * little before the cut, and the decoder needs the packet before to get one right, as AAC and MP3 do.
 */
public final class SoundCutsTest {
    static final int SR = 48000;
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static final long OFFSET_US = 1_000_000_000_000L;   // ExoPlayer's streams never start at 0

    /** The recording: sample n is a number that says which it is. */
    static short sample(long n) { return (short) (1 + (n * 7919) % 30011); }

    /** What the file reader hands over for a piece: packets from {@code early} before the cut until one starts at the end. */
    static final class File implements SampleStream {
        final int packet;
        final long inUs, outUs;
        long next;
        boolean told;

        File(int packet, long inMs, long outMs, long earlyUs) {
            this.packet = packet;
            inUs = inMs * 1000;
            outUs = outMs * 1000;
            next = Math.max(0, inUs - earlyUs) * SR / 1_000_000 / packet;
        }

        @Override public boolean isReady() { return true; }
        @Override public void maybeThrowError() { }
        @Override public int skipData(long us) { return 0; }

        @Override public int readData(FormatHolder h, DecoderInputBuffer b, int flags) {
            if (!told || (flags & FLAG_REQUIRE_FORMAT) != 0) {
                told = true;
                h.format = new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setSampleRate(SR).setChannelCount(1).build();
                return C.RESULT_FORMAT_READ;
            }
            long atUs = next * packet * 1_000_000L / SR;
            if (atUs >= outUs) {
                b.setFlags(C.BUFFER_FLAG_END_OF_STREAM);
                return C.RESULT_BUFFER_READ;
            }
            b.data.putLong(next);
            b.timeUs = atUs;
            b.setFlags(C.BUFFER_FLAG_KEY_FRAME);
            next++;
            return C.RESULT_BUFFER_READ;
        }
    }

    /** The phone's decoder: a packet's sound, or silence for the first one after a start, which has nothing before it. */
    static final class Decoder implements Codec {
        final int packet;
        final boolean cold;
        final ArrayDeque<Object[]> out = new ArrayDeque<>();
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        ByteBuffer lent;
        long last = -2;
        boolean end, done;

        Decoder(int packet, boolean cold) { this.packet = packet; this.cold = cold; }

        @Override public boolean maybeDequeueInputBuffer(DecoderInputBuffer b) {
            if (end || out.size() > 3) return false;
            if (lent == null) { lent = ByteBuffer.allocate(8); b.data = lent; b.clear(); }
            return true;
        }
        @Override public void queueInputBuffer(DecoderInputBuffer b) {
            if (b.isEndOfStream()) {
                end = true;
            } else {
                long n = b.data.getLong(0);
                ByteBuffer p = ByteBuffer.allocateDirect(packet * 2).order(ByteOrder.nativeOrder());
                for (int i = 0; i < packet; i++) p.putShort(cold && n != 0 && n != last + 1 ? 0 : sample(n * packet + i));
                p.flip();
                out.add(new Object[]{p, b.timeUs});
                last = n;
            }
            lent = null;
            b.data = null;
        }
        @Override public ByteBuffer getOutputBuffer() {
            if (out.isEmpty()) { done = end; return null; }
            return (ByteBuffer) out.peek()[0];
        }
        @Override public MediaCodec.BufferInfo getOutputBufferInfo() {
            if (out.isEmpty()) return null;
            info.set(0, packet * 2, (Long) out.peek()[1], 1);
            return info;
        }
        @Override public void releaseOutputBuffer(boolean r) { out.remove(); }
        @Override public void releaseOutputBuffer(long r) { out.remove(); }
        @Override public boolean isEnded() { return done || end && out.isEmpty(); }
        @Override public Format getOutputFormat() { return PCM; }
        @Override public Format getConfigurationFormat() { return PCM; }
        @Override public Format getInputFormat() { return PCM; }
        @Override public String getName() { return "stand-in"; }
        @Override public Surface getInputSurface() { return null; }
        @Override public void signalEndOfInputStream() { }
        @Override public void release() { }
    }

    static final Format PCM = new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_16BIT).setSampleRate(SR).setChannelCount(1).build();

    /** Exports {@code pieces} ({in, out} ms of the recording) end to end. */
    static short[] export(long[][] pieces, int packet, boolean cold, long earlyUs, boolean ends) throws Exception {
        AudioGraph graph = new AudioGraph(new DefaultAudioMixer.Factory(), ImmutableList.of());
        AudioGraphInput[] lane = new AudioGraphInput[1];
        java.io.ByteArrayOutputStream file = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < pieces.length; i++) {
            final long in = pieces[i][0], out = pieces[i][1];
            final boolean last = i == pieces.length - 1;
            final EditedMediaItem item = new EditedMediaItem.Builder(MediaItem.EMPTY).setDurationUs((out - in) * 1000)
                    .setEffects(new Effects(ends ? ImmutableList.of(spanEnd((out - in) * 1000)) : ImmutableList.<AudioProcessor>of(), ImmutableList.of())).build();
            AssetLoader.Listener l = new AssetLoader.Listener() {
                @Override public void onDurationUs(long us) { }
                @Override public void onTrackCount(int n) { }
                @Override public boolean onTrackAdded(Format f, int types) { return true; }
                @Override public void onError(ExportException e) { throw new IllegalStateException(e); }
                @Override public SampleConsumer onOutputFormat(Format f) throws ExportException {
                    if (lane[0] == null) lane[0] = graph.registerInput(item, f);
                    lane[0].onMediaItemChanged(item, (out - in) * 1000, f, last);
                    return new SampleConsumer() {   // as media3's sequence loader does: only the last piece's end is passed on
                        @Override public DecoderInputBuffer getInputBuffer() { return lane[0].getInputBuffer(); }
                        @Override public boolean queueInputBuffer() {
                            DecoderInputBuffer b = lane[0].getInputBuffer();
                            if (!b.isEndOfStream() || last) return lane[0].queueInputBuffer();
                            b.clear();
                            b.timeUs = 0;
                            return true;
                        }
                    };
                }
            };
            ExoAssetLoaderAudioRenderer r = new ExoAssetLoaderAudioRenderer(new Codec.DecoderFactory() {
                @Override public Codec createForAudioDecoding(Format f, android.media.metrics.LogSessionId id) { return new Decoder(packet, cold); }
                @Override public Codec createForVideoDecoding(Format f, Surface s, boolean sdr, android.media.metrics.LogSessionId id) { return null; }
            }, new TransformerMediaClock(), l, null);
            r.init(0, PlayerId.UNSET, Clock.DEFAULT);
            File f = new File(packet, in, out, earlyUs);
            long start = OFFSET_US + in * 1000;
            r.enable(RendererConfiguration.DEFAULT, new Format[]{PCM}, f, start, false, true, start, OFFSET_US, new MediaSource.MediaPeriodId(new Object()));
            r.setCurrentStreamFinal();
            r.start();
            for (int turn = 0; !r.isEnded(); turn++) {
                if (turn > 200_000) throw new IllegalStateException("piece " + i + " never ends: read up to packet " + f.next + ", " + file.size() / 2 + " samples out");
                r.render(start, 0);
                drain(graph, file);
            }
            drain(graph, file);
        }
        for (int i = 0; i < 1000; i++) drain(graph, file);
        short[] x = new short[file.size() / 2];
        ByteBuffer.wrap(file.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer().get(x);
        return x;
    }

    static void drain(AudioGraph graph, java.io.ByteArrayOutputStream into) throws Exception {
        for (ByteBuffer b; (b = graph.getOutput()).hasRemaining(); ) {
            byte[] x = new byte[b.remaining()];
            b.get(x);
            into.write(x, 0, x.length);
        }
    }

    static AudioProcessor spanEnd(long us) {
        try {
            Constructor<?> c = Class.forName("com.fadcam.ui.faditor.export.SpanEnd").getDeclaredConstructor(long.class);
            c.setAccessible(true);
            return (AudioProcessor) c.newInstance(us);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** {@code n} pieces, touching or from all over the recording. */
    static long[][] cut(int n, boolean touching) {
        java.util.Random r = new java.util.Random(n);
        long[][] p = new long[n][];
        long at = 137;
        for (int i = 0; i < n; i++) {
            long ms = 180 + r.nextInt(700), in = touching ? at : r.nextInt(300_000);
            p[i] = new long[]{in, in + ms};
            at += ms;
        }
        return p;
    }

    public static void main(String[] args) throws Exception {
        String[] kinds = {"AAC", "MP3", "WAV"};
        int[] packets = {1024, 1152, 4800};
        for (int n : new int[]{1, 25, 200}) for (boolean touching : new boolean[]{true, false}) for (int k = 0; k < kinds.length; k++) {
            long[][] pieces = cut(n, touching);
            short[] got = export(pieces, packets[k], k < 2, 100_000, true);
            long at = 0, wrong = 0, worst = 0;
            for (long[] p : pieces) {
                long len = (p[1] - p[0]) * 48, bad = 0;
                for (long i = 0; i < len; i++) if (at + i >= got.length || got[(int) (at + i)] != sample(p[0] * 48 + i)) bad++;
                wrong += bad;
                worst = Math.max(worst, bad);
                at += len;
            }
            check(wrong == 0 && got.length == at, String.format(java.util.Locale.US, "%s, %d %s: every sample in its place%s", kinds[k], n,
                    n == 1 ? "piece" : touching ? "touching pieces" : "pieces from all over",
                    wrong == 0 && got.length == at ? "" : String.format(java.util.Locale.US, " (%d of %d wrong, the sound %.0f ms too long)", wrong, at, (got.length - at) / 48.0)));
        }
        long[][] p = cut(25, false);
        long want = 0;
        for (long[] x : p) want += (x[1] - x[0]) * 48;
        double late = (export(p, 4800, false, 100_000, false).length - want) / 48.0;
        check(late > 300, String.format(java.util.Locale.US, "control: without the end of each piece the last of 25 WAV pieces is %.0f ms late", late));
        System.out.println("SoundCutsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
