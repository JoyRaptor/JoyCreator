package cc.joycreator.ffmpegplan;

import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * P105 (tasks/audits/FFMPEG_REPLACEMENT_PLAN.md): the test films and what a finished file holds, read with Android's own
 * decoders. Each frame carries its number in two grey blocks; the sound changes from quiet to loud at 3 s, with frame 90
 * (tools/ffmpeg-plan/calls.py makes the films and measures the same things on the PC). Results are kept in
 * files/avatar-emu/ffmpeg-plan, which the emulator run brings back.
 */
final class Film {
    static final String TAG = "AvatarEmu";
    static final int FRAMES = 180;
    private static final long LIMIT_MS = 120_000;

    private Film() {}

    static File out(String name) {
        File d = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getFilesDir(), "avatar-emu/ffmpeg-plan");
        d.mkdirs();
        return new File(d, name);
    }

    static File asset(String name) throws IOException {
        File f = out("in-" + name);
        try (InputStream i = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("ffmpegplan/" + name);
             OutputStream o = new FileOutputStream(f)) {
            byte[] b = new byte[65536];
            for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
        }
        return f;
    }

    static void say(String line) {
        Log.i(TAG, "P105 " + line);
        try (FileOutputStream o = new FileOutputStream(out("report.txt"), true)) {
            o.write((line + "\n").getBytes("UTF-8"));
        } catch (IOException e) {
            Log.w(TAG, "report: " + e);
        }
    }

    interface FrameTaker { void take(byte[] i420, int width, int height, long timeUs) throws Exception; }

    static int track(MediaExtractor x, String kind) {
        for (int i = 0; i < x.getTrackCount(); i++) {
            if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(kind)) return i;
        }
        throw new IllegalStateException("no " + kind + " track");
    }

    /** Every packet's own time, in the order shown, in microseconds. */
    static long[] times(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getPath());
            x.selectTrack(track(x, "video/"));
            long[] t = new long[64];
            int n = 0;
            for (long at; (at = x.getSampleTime()) >= 0; x.advance()) {
                if (n == t.length) t = Arrays.copyOf(t, n * 2);
                t[n++] = at;
            }
            t = Arrays.copyOf(t, n);
            Arrays.sort(t);
            return t;
        } finally {
            x.release();
        }
    }

    /** Decodes the frames whose own time is in [fromUs, toUs], in the order shown. */
    static void frames(File f, long fromUs, long toUs, FrameTaker taker) throws Exception {
        MediaExtractor x = new MediaExtractor();
        MediaCodec c = null;
        try {
            x.setDataSource(f.getPath());
            int t = track(x, "video/");
            MediaFormat format = x.getTrackFormat(t);
            x.selectTrack(t);
            x.seekTo(Math.max(0, fromUs), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            c.configure(format, null, null, 0);
            c.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean fed = false;
            long until = SystemClock.elapsedRealtime() + LIMIT_MS;
            while (true) {
                if (SystemClock.elapsedRealtime() > until) throw new IllegalStateException("decoding took too long");
                int in = fed ? -1 : c.dequeueInputBuffer(5_000);
                if (in >= 0) {
                    int n = x.readSampleData(c.getInputBuffer(in), 0);
                    fed = n < 0;
                    c.queueInputBuffer(in, 0, Math.max(0, n), fed ? 0 : x.getSampleTime(), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    x.advance();
                }
                int o = c.dequeueOutputBuffer(info, 5_000);
                if (o < 0) continue;
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                boolean past = info.size > 0 && info.presentationTimeUs > toUs;
                if (info.size > 0 && !past && info.presentationTimeUs >= fromUs) {
                    try (Image image = c.getOutputImage(o)) {
                        Rect r = image.getCropRect();
                        taker.take(i420(image, r), r.width(), r.height(), info.presentationTimeUs);
                    }
                }
                c.releaseOutputBuffer(o, false);
                if (end || past) return;
            }
        } finally {
            if (c != null) c.release();
            x.release();
        }
    }

    private static byte[] i420(Image image, Rect r) {
        int w = r.width(), h = r.height(), at = 0;
        byte[] out = new byte[w * h * 3 / 2];
        for (int p = 0; p < 3; p++) {
            Image.Plane plane = image.getPlanes()[p];
            ByteBuffer b = plane.getBuffer();
            int half = p == 0 ? 1 : 2, step = plane.getPixelStride(), row = plane.getRowStride();
            for (int y = 0; y < h / half; y++) {
                int from = (r.top / half + y) * row + r.left / half * step;
                for (int i = 0; i < w / half; i++) out[at++] = b.get(from + i * step);
            }
        }
        return out;
    }

    /** The number a frame carries (0..179). */
    static int number(byte[] i420, int width, int height) {
        int row = height / 2 * width, fine = 0, coarse = 0;
        for (int i = 0; i < 80; i++) {
            fine += i420[row + 40 + i] & 0xff;
            coarse += i420[row + 200 + i] & 0xff;
        }
        return Math.round((fine / 80f - 20) / 5) + 40 * Math.round((coarse / 80f - 20) / 40);
    }

    /** Sound, decoded: interleaved samples. */
    static final class Pcm {
        short[] s;
        int rate, channels;
    }

    static Pcm sound(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        MediaCodec c = null;
        try {
            x.setDataSource(f.getPath());
            int t = track(x, "audio/");
            MediaFormat format = x.getTrackFormat(t);
            x.selectTrack(t);
            Pcm pcm = new Pcm();
            pcm.rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            pcm.channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            c.configure(format, null, null, 0);
            c.start();
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean fed = false;
            long until = SystemClock.elapsedRealtime() + LIMIT_MS;
            while (true) {
                if (SystemClock.elapsedRealtime() > until) throw new IllegalStateException("decoding took too long");
                int in = fed ? -1 : c.dequeueInputBuffer(5_000);
                if (in >= 0) {
                    int n = x.readSampleData(c.getInputBuffer(in), 0);
                    fed = n < 0;
                    c.queueInputBuffer(in, 0, Math.max(0, n), fed ? 0 : x.getSampleTime(), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    x.advance();
                }
                int o = c.dequeueOutputBuffer(info, 5_000);
                if (o < 0) continue;
                byte[] b = new byte[info.size];
                ByteBuffer from = c.getOutputBuffer(o);
                from.position(info.offset);
                from.get(b);
                all.write(b);
                c.releaseOutputBuffer(o, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
            byte[] raw = all.toByteArray();
            pcm.s = new short[raw.length / 2];
            ByteBuffer.wrap(raw).order(ByteOrder.nativeOrder()).asShortBuffer().get(pcm.s);
            return pcm;
        } finally {
            if (c != null) c.release();
            x.release();
        }
    }

    /** What a finished film holds. */
    static final class Facts {
        final List<Integer> order = new ArrayList<>();
        double pictureStart, picture90, soundSeconds, soundChange;
        long bytes;
        boolean indexFirst;

        boolean forward() { return inOrder(false); }

        boolean backward() { return inOrder(true); }

        private boolean inOrder(boolean back) {
            if (order.size() != FRAMES) return false;
            for (int i = 0; i < FRAMES; i++) if (order.get(i) != (back ? FRAMES - 1 - i : i)) return false;
            return true;
        }

        /** How late the sound is against the picture, in ms: both change half way, the picture at its 91st frame. */
        double lateMs() { return (soundChange - picture90) * 1000; }

        @Override
        public String toString() {
            return String.format(Locale.US, "%d bytes, %d frames in order %s, first at %.3f s; sound %.3f s, %.1f ms late against the picture; index %s",
                    bytes, order.size(), forward() ? "0..179" : backward() ? "179..0" : "WRONG " + order, pictureStart, soundSeconds, lateMs(),
                    indexFirst ? "first" : "last");
        }
    }

    static Facts read(File f) throws Exception {
        Facts a = new Facts();
        a.bytes = f.length();
        a.indexFirst = indexFirst(f);
        long[] t = times(f);
        a.pictureStart = t[0] / 1e6;
        a.picture90 = t.length > 90 ? t[90] / 1e6 : Double.NaN;
        frames(f, Long.MIN_VALUE, Long.MAX_VALUE, (yuv, w, h, at) -> a.order.add(number(yuv, w, h)));
        Pcm p = sound(f);
        int n = p.s.length / p.channels, first = -1, last = -1;
        a.soundSeconds = n / (double) p.rate;
        for (int i = 0; i < n; i++) {
            if (Math.abs(p.s[i * p.channels]) > 0.2 * 32768) {
                if (first < 0) first = i;
                last = i;
            }
        }
        a.soundChange = (first > n / 4 ? first : last) / (double) p.rate;   // a film played backward starts loud
        return a;
    }

    private static boolean indexFirst(File f) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long at = 0;
            byte[] kind = new byte[4];
            while (at + 8 <= r.length()) {
                r.seek(at);
                long size = r.readInt() & 0xffffffffL;
                r.readFully(kind);
                String k = new String(kind, "US-ASCII");
                if (k.equals("moov")) return true;
                if (k.equals("mdat")) return false;
                if (size == 1) size = r.readLong();
                if (size < 8) return false;
                at += size;
            }
            return false;
        }
    }
}
