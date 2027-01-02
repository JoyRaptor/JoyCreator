package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.media.FileLine;
import com.fadcam.media.FilmFile;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * CAP-soundafterhole: the ready-made silence in a film is of the same kind as the sound around it. For each kind the recorders
 * make (44100 and 48000 a second, one channel and two), in a take's first file and in one it goes on in, with the old file and with
 * ours: this phone's encoder makes a tone, fourteen seconds of it are left out, and this phone's reader and decoder must give the
 * tone, silence and the tone again, each at its time, with no change of kind between.
 */
@RunWith(AndroidJUnit4.class)
public class SilenceFitsTest {
    private final RecorderChoice recorder = new RecorderChoice(InstrumentationRegistry.getInstrumentation().getTargetContext());
    private static final double TONE = 3, HOLE = 14;

    @After public void back() { recorder.back(); }

    @Test public void oldMono44() throws Exception { fits(true, 44100, 1); }
    @Test public void oldMono48() throws Exception { fits(true, 48000, 1); }
    @Test public void oldStereo44() throws Exception { fits(true, 44100, 2); }
    @Test public void oldStereo48() throws Exception { fits(true, 48000, 2); }
    @Test public void oursMono44() throws Exception { fits(false, 44100, 1); }
    @Test public void oursMono48() throws Exception { fits(false, 48000, 1); }
    @Test public void oursStereo44() throws Exception { fits(false, 44100, 2); }
    @Test public void oursStereo48() throws Exception { fits(false, 48000, 2); }

    private void fits(boolean old, int rate, int channels) throws Exception {
        recorder.want(old);
        Coded sound = tone(rate, channels), picture = picture();
        for (boolean next : new boolean[]{false, true}) {
            File f = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(), "TEST_silence.mp4");
            f.delete();
            try {
                write(f, next, sound, picture, rate);
                SoundInFile in = SoundInFile.read(f);
                Heard h = new Heard(f);
                String what = (old ? "old, " : "ours, ") + rate + " x " + channels + (next ? ", next file: " : ", first file: ") + in + "; " + h;
                Log.i("SilenceFits", what);
                assertEquals("a piece of the file is without sound: " + what, 0, in.silentPieces);
                assertEquals("the kind changes: " + what, "[" + rate + " x " + channels + "]", h.kinds.toString());
                double again = next ? HOLE : TONE + HOLE;
                if (!next) assertTrue("LOST: the tone before the hole: " + what, h.loud(0.3, TONE - 0.3) > 0.95);
                assertEquals("the silence is not silent: " + what, 0, h.loud(next ? 0.1 : TONE + 0.2, again - 0.2), 0);
                assertTrue("LOST: the tone after the hole: " + what, h.loud(again + 0.3, again + TONE - 0.3) > 0.95);
                assertTrue("the hole is no silence but a jump: " + what, h.longest < 0.06);
            } finally {
                f.delete();
            }
        }
    }

    /** One picture ten times a second, a whole one each second; the sound in its place among them. */
    private static void write(File f, boolean next, Coded sound, Coded picture, int rate) throws Exception {
        FileLine line = new FileLine();
        FilmFile film = next ? FilmFile.next(line, () -> new FileOutputStream(f)) : FilmFile.at(f.getAbsolutePath(), line);
        if (next) film.goesOn();
        int p = film.addTrack(picture.format), s = film.addTrack(sound.format), n = 0;
        film.start();
        double end = next ? HOLE + TONE : 2 * TONE + HOLE;
        for (int i = 0; i < end * 10; i++) {
            put(film, p, picture.pieces.get(0), i * 100_000L, i % 10 == 0);
            while (n < sound.pieces.size()) {
                double at = n * 1024.0 / rate;
                if (next) at += HOLE; else if (at >= TONE) at += HOLE;
                if (at > i / 10.0 || at >= end) break;
                put(film, s, sound.pieces.get(n++), Math.round(at * 1e6), true);
            }
        }
        film.stop();
        film.release();
    }

    private static void put(FilmFile film, int track, byte[] data, long at, boolean key) {
        MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
        b.set(0, data.length, at, key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
        ByteBuffer d = ByteBuffer.allocateDirect(data.length);
        d.put(data).flip();
        film.writeSampleData(track, d, b);
    }

    private static final class Coded {
        MediaFormat format;
        final List<byte[]> pieces = new ArrayList<>();
    }

    private static Coded tone(int rate, int channels) throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
        long[] sample = {0};
        long all = Math.round(2 * TONE * rate);
        return code(f, b -> {
            ShortBuffer s = b.order(ByteOrder.nativeOrder()).asShortBuffer();
            int n = 0;
            for (; sample[0] < all && s.remaining() >= channels; sample[0]++, n += 2 * channels) {
                short v = (short) (Math.sin(sample[0] * 2 * Math.PI * 440 / rate) * 12_000);
                for (int c = 0; c < channels; c++) s.put(v);
            }
            return n;
        }, 2 * channels * (long) rate);
    }

    private static Coded picture() throws Exception {
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 320, 240);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 500_000);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, 10);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        int[] left = {3};
        return code(f, b -> left[0]-- > 0 ? 320 * 240 * 3 / 2 : 0, 320 * 240 * 15);
    }

    private interface From { int into(ByteBuffer b); }

    private static Coded code(MediaFormat f, From from, long bytesPerSecond) throws Exception {
        Coded out = new Coded();
        MediaCodec c = MediaCodec.createEncoderByType(f.getString(MediaFormat.KEY_MIME));
        try {
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            c.start();
            MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
            long given = 0, end = SystemClock.elapsedRealtime() + 60_000;
            boolean all = false;
            while ((b.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0) {
                assertTrue("this phone's encoder does not end", SystemClock.elapsedRealtime() < end);
                int in = all ? -1 : c.dequeueInputBuffer(10_000);
                if (in >= 0) {
                    int n = from.into(c.getInputBuffer(in));
                    all = n == 0;
                    c.queueInputBuffer(in, 0, n, given * 1_000_000 / bytesPerSecond, all ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    given += n;
                }
                int got = c.dequeueOutputBuffer(b, 10_000);
                if (got == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) out.format = c.getOutputFormat();
                if (got < 0) continue;
                if (b.size > 0 && (b.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    byte[] d = new byte[b.size];
                    ByteBuffer o = c.getOutputBuffer(got);
                    o.position(b.offset);
                    o.get(d);
                    out.pieces.add(d);
                }
                c.releaseOutputBuffer(got, false);
            }
        } finally {
            c.release();
        }
        return out;
    }

    /** What this phone's reader and decoder give of a film's sound. */
    private static final class Heard {
        final List<String> kinds = new ArrayList<>();
        final List<double[]> blocks = new ArrayList<>();        // at, loudest
        double longest;

        Heard(File film) throws Exception {
            MediaExtractor x = new MediaExtractor();
            MediaCodec c = null;
            try {
                x.setDataSource(film.getAbsolutePath());
                for (int i = 0; i < x.getTrackCount() && c == null; i++) {
                    MediaFormat f = x.getTrackFormat(i);
                    String mime = f.getString(MediaFormat.KEY_MIME);
                    if (!mime.startsWith("audio/")) continue;
                    x.selectTrack(i);
                    c = MediaCodec.createDecoderByType(mime);
                    c.configure(f, null, null, 0);
                    c.start();
                }
                assertTrue("no sound in it", c != null);
                MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
                boolean all = false;
                long end = SystemClock.elapsedRealtime() + 60_000;
                while ((b.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0) {
                    assertTrue("this phone's decoder does not end: " + this, SystemClock.elapsedRealtime() < end);
                    int in = all ? -1 : c.dequeueInputBuffer(10_000);
                    if (in >= 0) {
                        int n = x.readSampleData(c.getInputBuffer(in), 0);
                        all = n < 0;
                        c.queueInputBuffer(in, 0, Math.max(0, n), Math.max(0, x.getSampleTime()), all ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        x.advance();
                    }
                    int got = c.dequeueOutputBuffer(b, 10_000);
                    if (got < 0 || b.size == 0) {
                        if (got >= 0) c.releaseOutputBuffer(got, false);
                        continue;
                    }
                    MediaFormat as = c.getOutputFormat(got);
                    String kind = as.getInteger(MediaFormat.KEY_SAMPLE_RATE) + " x " + as.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (!kinds.contains(kind)) kinds.add(kind);
                    ShortBuffer s = c.getOutputBuffer(got).order(ByteOrder.nativeOrder()).asShortBuffer();
                    int loudest = 0;
                    for (int i = b.offset / 2; i < (b.offset + b.size) / 2; i++) loudest = Math.max(loudest, Math.abs((int) s.get(i)));
                    double at = b.presentationTimeUs / 1e6;
                    if (!blocks.isEmpty()) longest = Math.max(longest, at - blocks.get(blocks.size() - 1)[0]);
                    blocks.add(new double[]{at, loudest});
                    c.releaseOutputBuffer(got, false);
                }
            } finally {
                if (c != null) c.release();
                x.release();
            }
        }

        /** The part of the blocks between two moments that is loud; -1 when there are none. */
        double loud(double from, double to) {
            int n = 0, loud = 0;
            for (double[] b : blocks) {
                if (b[0] < from || b[0] > to) continue;
                n++;
                if (b[1] > 100) loud++;
            }
            return n == 0 ? -1 : loud / (double) n;
        }

        @Override public String toString() {
            return "decoded " + kinds + ", " + blocks.size() + " blocks to " + (blocks.isEmpty() ? -1 : blocks.get(blocks.size() - 1)[0]) + " s, longest step " + longest;
        }
    }
}
