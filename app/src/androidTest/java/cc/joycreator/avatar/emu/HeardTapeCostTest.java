package cc.joycreator.avatar.emu;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxCardChain;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.audio.fx.CompressorProcessor;
import com.fadcam.ui.faditor.audio.fx.EqBand;
import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.BandWaveformExtractor;
import com.fadcam.ui.faditor.waveform.Biquad;
import com.fadcam.ui.faditor.waveform.DecodedSound;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * MEASURED, not judged: what it costs to make a tape of a sound as it is heard, through its cards, against the plain reading.
 * An hour of stereo sound; the app's own cards and band filters; the same number of threads as the app's reader has. No screen.
 *
 * <p>There is no compressor card today: the compressor here is the one of "Clean audio" ({@link CompressorProcessor}).</p>
 */
@RunWith(AndroidJUnit4.class)
public final class HeardTapeCostTest {
    private static final int RATE = 44100, HOP = 128, SAMPLE = 120;
    /** Read before a stretch, so that tails and the compressor are right in it. */
    private static final double LEAD = 5;
    private final Context app = Emu.ins().getTargetContext();
    private final File out = Emu.dir("sound-walk/heard-tape");
    private final int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 2));

    private void say(String line) throws Exception {
        Log.i(Emu.TAG, line);
        try (FileWriter w = new FileWriter(new File(out, "measured.txt"), true)) { w.write(line + "\n"); }
    }

    @Test public void cost() throws Exception {
        File hour = hour();
        say(String.format(Locale.US, "INFO  %d cores, %d threads, %s, an hour of stereo AAC, %d KB", Runtime.getRuntime().availableProcessors(), threads,
                android.os.Build.SUPPORTED_ABIS[0], hour.length() / 1024));

        // Some of the cloud's machines cannot keep the decoder's memory in their cache (the log is then full of "map pfn"): twenty times slower. No hour there.
        long ten = SystemClock.elapsedRealtime();
        read(hour, 600, 610, "");
        ten = SystemClock.elapsedRealtime() - ten;
        boolean slow = ten > 2000;
        say(String.format(Locale.US, "MEASURED  ten seconds, plain, one thread: %d ms%s", ten, slow ? "; a slow machine, only the stretches in sight are measured" : ""));
        sight(hour);
        if (slow) return;

        // Two minutes each time.
        double plain = part("plain", hour, "");

        for (String[] c : new String[][]{{"all three, echo and EQ with keys", "echo comp eq keys"}, {"echo", "echo"}, {"compressor", "comp"}, {"EQ, eight bands", "eq"}, {"room", "reverb"}, {"EQ, linear", "linear"}}) {
            double x = part(c[0], hour, c[1]);
            say(String.format(Locale.US, "MEASURED  %s: %.0f %% on top of the plain reading", c[0], 100 * (x - plain) / plain));
        }

        long t = SystemClock.elapsedRealtime();
        BandedWaveformData d = new BandWaveformExtractor(app).extract(Uri.fromFile(hour), 0, SAMPLE * 1000, 110, 950, 6300, true, null);
        say(String.format(Locale.US, "MEASURED  two minutes, the app's own plain reading: %.1f s (%d frames, complete %s)", (SystemClock.elapsedRealtime() - t) / 1000.0, d.frameCount(), d.complete));

        double plainHour = hour("plain", hour, ""), allHour = hour("echo, compressor and EQ", hour, "echo comp eq");
        double again = hour("plain, once more", hour, ""), mean = (plainHour + again) / 2;
        say(String.format(Locale.US, "MEASURED  the hour through all three against the plain reading: %.2f times as long", allHour / mean));
        grow(hour);
        double keyedHour = hour("all three, echo and EQ with keys", hour, "echo comp eq keys");
        say(String.format(Locale.US, "MEASURED  the hour, with keys, against the plain reading: %.2f times as long", keyedHour / mean));
        if (!hour.delete()) say("INFO  the hour stays");
    }

    private void sight(File hour) throws Exception {
        // The stretch in sight alone, as it would be while a knob is dragged.
        for (double s : new double[]{8, 30}) for (String cards : new String[]{"", "echo comp eq", "echo comp eq keys"}) {
            long t = SystemClock.elapsedRealtime();
            read(hour, 1800, 1800 + s, cards);
            say(String.format(Locale.US, "MEASURED  a stretch of %.0f s in sight, %s, one thread: %d ms", s, cards.isEmpty() ? "plain" : cards.contains("keys") ? "all three with keys" : "all three", SystemClock.elapsedRealtime() - t));
        }
    }

    /** The hour as the timeline reads it, from where one looks outwards, without a screen: the first stretch in sight, and the whole. */
    private void grow(File f) throws Exception {
        long t = SystemClock.elapsedRealtime();
        java.util.concurrent.atomic.AtomicLong first = new java.util.concurrent.atomic.AtomicLong(-1);
        java.util.concurrent.CountDownLatch end = new java.util.concurrent.CountDownLatch(1);
        String[] wrong = new String[1];
        long[] look = {1_800_000, 1_808_000};
        BandWaveformExtractor x = new BandWaveformExtractor(app);
        x.growAsync(Uri.fromFile(f), 0, 3_600_000, 110, 950, 6300, true, () -> look, new com.fadcam.ui.faditor.waveform.TapeWaveformStyle(), new BandWaveformExtractor.Callback() {
            @Override public void onGrown(cc.joycreator.tape.TapeGrowth so) {
                if (so.has(look)) first.compareAndSet(-1, SystemClock.elapsedRealtime() - t);
            }
            @Override public void onReady(BandedWaveformData d) {
                if (!d.complete) wrong[0] = "not complete";
                end.countDown();
            }
            @Override public void onError(String message) {
                wrong[0] = message;
                end.countDown();
            }
        });
        boolean came = end.await(300, java.util.concurrent.TimeUnit.SECONDS);
        say(String.format(Locale.US, "MEASURED  the hour as the timeline reads it: 8 s in sight at minute 30 after %d ms, the whole after %.1f s (%s)",
                first.get(), (SystemClock.elapsedRealtime() - t) / 1000.0, came ? wrong[0] == null ? "complete" : wrong[0] : "not at its end yet"));
        x.shutdown();
    }

    private double hour(String what, File f, String cards) throws Exception {
        double s = many(f, 3600, cards);
        say(String.format(Locale.US, "MEASURED  the hour, %s: %.1f s", what, s));
        return s;
    }

    private double part(String what, File f, String cards) throws Exception {
        double s = many(f, SAMPLE, cards);
        say(String.format(Locale.US, "MEASURED  two minutes, %s: %.1f s", what, s));
        return s;
    }

    /** From the start to {@code seconds}, in stretches of 60 s on the reader's threads; how long it took. */
    private double many(File f, int seconds, String cards) throws Exception {
        ExecutorService x = Executors.newFixedThreadPool(threads);
        long t = SystemClock.elapsedRealtime();
        try {
            List<Future<Integer>> l = new ArrayList<>();
            for (int s = 0; s < seconds; s += 60) {
                final int from = s;
                l.add(x.submit(() -> read(f, from, from + 60, cards)));
            }
            long frames = 0;
            for (Future<Integer> r : l) frames += r.get();
            Assert.assertTrue("all of it was read: " + frames, Math.abs(frames - seconds * (double) RATE / HOP) < seconds * 0.01 * RATE / HOP);
        } finally {
            x.shutdown();
        }
        return (SystemClock.elapsedRealtime() - t) / 1000.0;
    }

    private static List<AudioProcessor> cards(String which) {
        AudioFxStack a = new AudioFxStack(), b = new AudioFxStack();
        boolean keys = which.contains("keys");
        if (which.contains("echo")) keyed(a.add(AudioFxTypes.ECHO), keys, "mix", 0.2f, 0.5f);
        if (which.contains("reverb")) keyed(a.add(AudioFxTypes.REVERB), keys, "mix", 0.2f, 0.5f);
        if (which.contains("eq") || which.contains("linear")) {
            AudioFxCard c = b.add(AudioFxTypes.EQ);
            for (int i = 0; i < EqBand.MAX; i++) new EqBand(EqBand.PEAK, true, 80 * Math.pow(2, i), i % 2 == 0 ? 6 : -6, 1).to(c, i);
            c.set("linear", which.contains("linear") ? 1 : 0);
            keyed(c, keys, "g3", -6, 6);
        }
        List<AudioProcessor> l = new ArrayList<>();
        if (!a.isEmpty()) l.add(new AudioFxCardChain(a));
        if (which.contains("comp")) l.add(new CompressorProcessor());
        if (!b.isEmpty()) l.add(new AudioFxCardChain(b));
        return l;
    }

    /** A key every ten seconds of the hour, up and down. */
    private static void keyed(AudioFxCard c, boolean keys, String knob, float low, float high) {
        if (!keys) return;
        for (long ms = 0, i = 0; ms <= 3_600_000; ms += 10_000, i++) {
            c.addKey(ms);
            c.setAt(knob, i % 2 == 0 ? low : high, ms);
        }
    }

    /** A stretch through the cards and into four bands, as the app's reader makes them: how many frames came out. */
    private int read(File f, double from, double to, String which) throws Exception {
        List<AudioProcessor> chain = cards(which);
        double begin = chain.isEmpty() ? Math.max(0, from - 0.3) : Math.max(0, from - LEAD);
        for (AudioProcessor p : chain) {
            if (p instanceof AudioFxCardChain) ((AudioFxCardChain) p).setStartMs(Math.round(begin * 1000));
            p.configure(new AudioProcessor.AudioFormat(RATE, 2, C.ENCODING_PCM_16BIT));
            p.flush();
        }
        Biquad[][] bands = new Biquad[4][];
        for (int b = 0; b < 4; b++) bands[b] = Biquad.bandChain(b, RATE, 110, 950, 6300, 950);
        double[] sum = new double[4];
        float[] env = new float[4];
        float made = 0;
        int fill = 0, frames = 0, top = 0;
        long gate = Math.round(from * RATE), end = Math.round(to * RATE), at = -1;

        MediaExtractor x = new MediaExtractor();
        x.setDataSource(f.getAbsolutePath());
        MediaFormat fmt = x.getTrackFormat(0);
        x.selectTrack(0);
        x.seekTo((long) (begin * 1_000_000), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        MediaCodec codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
        codec.configure(fmt, null, null, 0);
        codec.start();
        DecodedSound sound = new DecodedSound(fmt);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        ByteBuffer pcm = ByteBuffer.allocateDirect(1 << 16).order(ByteOrder.nativeOrder());
        try {
            for (boolean told = false, over = false; !over; ) {
                int in = told ? -1 : codec.dequeueInputBuffer(5000);
                if (in >= 0) {
                    int n = x.readSampleData(codec.getInputBuffer(in), 0);
                    told = n < 0;
                    codec.queueInputBuffer(in, 0, Math.max(0, n), told ? 0 : x.getSampleTime(), told ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    if (!told) x.advance();
                }
                int o = codec.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) sound.changed(codec.getOutputFormat());
                if (o < 0) continue;
                over = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                ByteBuffer raw = codec.getOutputBuffer(o);
                if (raw != null && info.size > 0) {
                    if (at < 0) at = Math.round(info.presentationTimeUs * (RATE / 1_000_000.0));
                    int n = sound.read(raw, info);
                    if (pcm.capacity() < n * 2) pcm = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.nativeOrder());
                    pcm.clear();
                    pcm.asShortBuffer().put(sound.pcm, 0, n);
                    pcm.limit(n * 2);
                    ByteBuffer heard = pcm;
                    for (AudioProcessor p : chain) {
                        p.queueInput(heard);
                        heard = p.getOutput();
                    }
                    while (heard.remaining() >= 4 && !over) {
                        int l = heard.getShort(), r = heard.getShort();
                        float mono = (l + r) / 65536f;
                        for (int b = 0; b < 4; b++) env[b] = Biquad.processChain(bands[b], mono);
                        long here = at++;
                        if (here < gate) continue;
                        if (here >= end) { over = true; break; }
                        top = Math.max(top, Math.max(Math.abs(l), Math.abs(r)));
                        for (int b = 0; b < 4; b++) sum[b] += env[b] * env[b];
                        if (++fill == HOP) {
                            for (int b = 0; b < 4; b++) {
                                made += (float) Math.sqrt(sum[b] / HOP);
                                sum[b] = 0;
                            }
                            fill = 0;
                            frames++;
                        }
                    }
                }
                codec.releaseOutputBuffer(o, false);
            }
        } finally {
            codec.stop();
            codec.release();
            x.release();
        }
        Assert.assertTrue("there is sound in it", made > 0 && top > 0);
        return frames;
    }

    /** An hour of AAC on two sides: one minute of chords and beats is made and laid down sixty times. */
    private File hour() throws Exception {
        List<byte[]> packets = new ArrayList<>();
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        enc.start();
        MediaFormat made = null;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        java.util.Random noise = new java.util.Random(7);
        long n = 0, end = 60L * RATE;
        for (boolean told = false, over = false; !over; ) {
            int in = told ? -1 : enc.dequeueInputBuffer(5000);
            if (in >= 0) {
                ByteBuffer b = enc.getInputBuffer(in);
                b.clear();
                long at = n;
                while (n < end && b.remaining() >= 4 && n - at < 1024) {
                    double s = n / (double) RATE, beat = Math.exp(-8 * (s * 2 % 1));
                    double v = 7000 * Math.sin(2 * Math.PI * 220 * s) + 5000 * Math.sin(2 * Math.PI * 1320 * s) + 9000 * beat * Math.sin(2 * Math.PI * 70 * s);
                    double h = 5000 * beat * noise.nextGaussian();
                    b.putShort((short) Math.max(-32768, Math.min(32767, v + h))).putShort((short) Math.max(-32768, Math.min(32767, v - h)));
                    n++;
                }
                told = n >= end;
                enc.queueInputBuffer(in, 0, (int) (n - at) * 4, at * 1_000_000L / RATE, told ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
            }
            int o = enc.dequeueOutputBuffer(info, 5000);
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) made = enc.getOutputFormat();
            if (o < 0) continue;
            if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                byte[] a = new byte[info.size];
                ByteBuffer b = enc.getOutputBuffer(o);
                b.position(info.offset);
                b.get(a);
                packets.add(a);
            }
            over = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            enc.releaseOutputBuffer(o, false);
        }
        enc.stop();
        enc.release();
        File to = new File(app.getFilesDir(), "TEST_heard_hour.m4a");
        MediaMuxer m = new MediaMuxer(to.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = m.addTrack(made);
        m.start();
        for (long k = 0, all = 3600L * RATE / 1024; k < all; k++) {
            byte[] a = packets.get((int) (k % packets.size()));
            info.set(0, a.length, k * 1024 * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_KEY_FRAME);
            m.writeSampleData(track, ByteBuffer.wrap(a), info);
        }
        m.stop();
        m.release();
        return to;
    }
}
