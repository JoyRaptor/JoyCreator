package com.fadcam.ui.faditor.export;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * AUD-first, by the phone's OWN reader: a film made as an export makes it (this phone's encoder with its run-up dropped, and
 * Android's muxer) opens from nothing; with the packet back ({@link LeadPacket}) its first 12 ms are there, and every sound is
 * at the same moment as before.
 */
@RunWith(AndroidJUnit4.class)
public final class FirstSoundReaderTest {
    private static final int RATE = 48_000, PACKET = 1024;

    @Test public void theFirstMomentIsWholeAndNothingMoves() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File dir = new File(app.getCacheDir(), "first-sound-test");
        dir.mkdirs();
        short[] src = new short[RATE * 2];
        Random r = new Random(5);
        for (int i = 0; i < src.length; i++) src[i] = (short) (r.nextGaussian() * 4_000);
        MediaFormat[] made = new MediaFormat[1];
        List<byte[]> packets = encode(src, made);
        // The run-up in whole packets: where the source is found in what all the packets decode to.
        File all = new File(dir, "all.mp4"), film = new File(dir, "film.mp4");
        mux(all, packets, made[0], 0);
        int runUp = Math.round(offset(decode(all).pcm, src) / (float) PACKET);
        assertTrue("a run-up of " + runUp + " packets", runUp >= 1 && runUp <= 4);
        mux(film, packets, made[0], runUp);
        Heard before = decode(film);
        File leads = new File(dir, "leads");
        LeadPacket.keep(leads, packets.get(runUp), packets.get(runUp - 1));
        try (RandomAccessFile f = new RandomAccessFile(film, "rw")) {
            assertNull("the packet goes back", LeadPacket.putBack(f.getChannel(), f.getChannel(), leads));
        }
        Heard after = decode(film);
        int was = offset(before.pcm, src), is = offset(after.pcm, src);
        double openWas = db(before.pcm, was, src), openIs = db(after.pcm, is, src);
        // What a player goes by: the time stamped on the sound, at the same half second of the source.
        double msWas = before.msAt(was + RATE / 2), msIs = after.msAt(is + RATE / 2);
        String said = "first-sound: run-up " + runUp + " packets; the source starts at sample " + was + " before, " + is + " after; its half second is stamped "
                + msWas + " ms before, " + msIs + " ms after; first 12 ms " + openWas + " dB before, " + openIs + " dB after; first stamp " + before.firstUs + " / " + after.firstUs + " us";
        Log.i("MotionEmu", said);
        android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever();
        m.setDataSource(film.getPath());
        String length = m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
        m.release();
        Log.i("MotionEmu", "first-sound: the phone calls it " + length + " ms long");
        assertTrue("the fault is there without it: " + said, openWas < -3);
        assertTrue("the opening is whole: " + said, openIs > -3);
        assertEquals("nothing moves by its stamp: " + said, msWas, msIs, 3.0);
        assertEquals("nothing moves by its place: " + said, was, is, 144);
    }

    private static List<byte[]> encode(short[] mono, MediaFormat[] made) throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        MediaCodec c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        c.start();
        List<byte[]> out = new ArrayList<>();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int at = 0;
        boolean said = false;
        for (long until = System.nanoTime() + 20_000_000_000L; System.nanoTime() < until; ) {
            int in = said ? -1 : c.dequeueInputBuffer(5_000);
            if (in >= 0) {
                ByteBuffer b = c.getInputBuffer(in).order(ByteOrder.nativeOrder());
                b.clear();
                int n = Math.min(b.remaining() / 2, mono.length - at);
                for (int i = 0; i < n; i++) b.putShort(mono[at + i]);
                said = n == 0;
                c.queueInputBuffer(in, 0, n * 2, at * 1_000_000L / RATE, said ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                at += n;
            }
            int o = c.dequeueOutputBuffer(info, 5_000);
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) made[0] = c.getOutputFormat();
            if (o < 0) continue;
            if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                byte[] p = new byte[info.size];
                ByteBuffer b = c.getOutputBuffer(o);
                b.position(info.offset);
                b.get(p);
                out.add(p);
            }
            c.releaseOutputBuffer(o, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
        }
        c.stop();
        c.release();
        return out;
    }

    private static void mux(File to, List<byte[]> packets, MediaFormat f, int from) throws Exception {
        to.delete();
        MediaMuxer m = new MediaMuxer(to.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int t = m.addTrack(f);
        m.start();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        for (int i = from; i < packets.size(); i++) {
            info.set(0, packets.get(i).length, (i - from) * (long) PACKET * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_KEY_FRAME);
            m.writeSampleData(t, ByteBuffer.wrap(packets.get(i)), info);
        }
        m.stop();
        m.release();
    }

    private static final class Heard {
        short[] pcm = new short[0];
        long firstUs = Long.MIN_VALUE;
        final List<long[]> stamps = new ArrayList<>();   // {sample, us}

        double msAt(int sample) {
            long[] s = stamps.get(0);
            for (long[] x : stamps) if (x[0] <= sample) s = x;
            return s[1] / 1000.0 + (sample - s[0]) * 1000.0 / RATE;
        }
    }

    private static Heard decode(File film) throws Exception {
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(film.getPath());
        MediaFormat f = x.getTrackFormat(0);
        x.selectTrack(0);
        MediaCodec c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
        c.configure(f, null, null, 0);
        c.start();
        Heard h = new Heard();
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean said = false;
        int channels = 1;
        for (long until = System.nanoTime() + 20_000_000_000L; System.nanoTime() < until; ) {
            int in = said ? -1 : c.dequeueInputBuffer(5_000);
            if (in >= 0) {
                int n = x.readSampleData(c.getInputBuffer(in), 0);
                said = n < 0;
                c.queueInputBuffer(in, 0, Math.max(0, n), said ? 0 : x.getSampleTime(), said ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                if (!said) x.advance();
            }
            int o = c.dequeueOutputBuffer(info, 5_000);
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) channels = c.getOutputFormat().getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            if (o < 0) continue;
            if (info.size > 0) {
                if (h.firstUs == Long.MIN_VALUE) h.firstUs = info.presentationTimeUs;
                h.stamps.add(new long[]{all.size() / 2 / channels, info.presentationTimeUs});
                byte[] p = new byte[info.size];
                ByteBuffer b = c.getOutputBuffer(o);
                b.position(info.offset);
                b.get(p);
                all.write(p);
            }
            c.releaseOutputBuffer(o, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
        }
        c.stop();
        c.release();
        x.release();
        java.nio.ShortBuffer s = ByteBuffer.wrap(all.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer();
        h.pcm = new short[s.remaining() / channels];
        for (int i = 0; i < h.pcm.length; i++) h.pcm[i] = s.get(i * channels);
        return h;
    }

    /** Where sample 0 of the source is in what was heard: half a second of it, looked for 6000 samples either way. */
    private static int offset(short[] heard, short[] src) {
        int from = RATE / 2, n = 4_096, best = 0;
        double top = -1;
        for (int d = -6_000; d <= 6_000; d++) {
            if (from + d < 0 || from + d + n > heard.length) continue;
            double s = 0;
            for (int i = 0; i < n; i += 2) s += (double) heard[from + d + i] * src[from + i];
            if (s > top) {
                top = s;
                best = d;
            }
        }
        return best;
    }

    /** How loud the source's first 12 ms were heard, against the source. */
    private static double db(short[] heard, int at, short[] src) {
        double a = 1, b = 1;
        for (int i = 0; i < 576; i++) {
            double h = at + i >= 0 && at + i < heard.length ? heard[at + i] : 0;
            a += h * h;
            b += (double) src[i] * src[i];
        }
        return Math.round(100 * Math.log10(a / b)) / 10.0;
    }
}
