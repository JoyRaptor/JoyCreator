package cc.joycreator.ffmpegplan;

import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.util.MediaFormatUtil;
import androidx.media3.muxer.BufferInfo;
import androidx.media3.muxer.Mp4Muxer;

import com.fadcam.ui.faditor.export.EncoderDelay;
import com.fadcam.ui.faditor.export.ReversePieces;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * P105: three of the app's hard FFmpeg calls done with what the app already ships besides FFmpeg: Android's extractor and
 * codecs, and Media3's MP4 writer. A proof for tasks/audits/FFMPEG_REPLACEMENT_PLAN.md, not code the app uses.
 */
final class AndroidRoute {
    private static final int FPS = 30;

    private AndroidRoute() {}

    /** One track's packets on their way into the new file. */
    private static final class Lane implements AutoCloseable {
        final MediaExtractor x = new MediaExtractor();
        final int track;
        final long shiftUs;

        /**
         * {@code baseUs}: where this file starts in the new one. A sound's run-up (what its encoder put in front, which the
         * file's edit list hides) belongs before zero, where the writer hides it again. Android 11's extractor already
         * gives those packets a time below zero; one that starts at zero and only names the run-up is moved here.
         */
        Lane(File f, String kind, long baseUs, Mp4Muxer mux, int into) throws Exception {
            x.setDataSource(f.getPath());
            int t = Film.track(x, kind);
            MediaFormat format = x.getTrackFormat(t);
            x.selectTrack(t);
            long runUp = kind.startsWith("audio/") && format.containsKey(MediaFormat.KEY_ENCODER_DELAY)
                    ? format.getInteger(MediaFormat.KEY_ENCODER_DELAY) * 1_000_000L / format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0;
            shiftUs = baseUs - (x.getSampleTime() < 0 ? 0 : runUp);
            track = into >= 0 ? into : mux.addTrack(MediaFormatUtil.createFormatFromMediaFormat(format));
        }

        long next() {
            // the end is told by the track, not by a time below zero: a run-up has those
            return x.getSampleTrackIndex() < 0 ? Long.MAX_VALUE : x.getSampleTime() + shiftUs;
        }

        void copy(Mp4Muxer mux) throws Exception {
            ByteBuffer b = ByteBuffer.allocateDirect((int) Math.max(1, x.getSampleSize()));
            int n = x.readSampleData(b, 0);
            b.position(0).limit(n);
            int flags = (x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? C.BUFFER_FLAG_KEY_FRAME : 0;
            mux.writeSampleData(track, b, new BufferInfo(next(), n, flags));
            x.advance();
        }

        @Override
        public void close() { x.release(); }
    }

    private static Mp4Muxer mux(File out) throws Exception {
        return new Mp4Muxer.Builder(new FileOutputStream(out)).build();
    }

    /** A recording in fragments made an ordinary MP4 (playback/FragmentedMp4Remuxer), nothing encoded again. */
    static void standardCopy(File in, File out) throws Exception {
        Mp4Muxer mux = mux(out);
        try (Lane v = new Lane(in, "video/", 0, mux, -1); Lane a = new Lane(in, "audio/", 0, mux, -1)) {
            while (true) {
                Lane l = v.next() <= a.next() ? v : a;
                if (l.next() == Long.MAX_VALUE) break;
                l.copy(mux);
            }
        } finally {
            mux.close();
        }
    }

    /** A long export's parts and its sound joined (ExportManager, "Joining the parts and sound"), nothing encoded again. */
    static void join(List<File> parts, List<Long> startsUs, File sound, File out) throws Exception {
        Mp4Muxer mux = mux(out);
        try {
            int track = -1;
            try (Lane a = new Lane(sound, "audio/", 0, mux, -1)) {
                for (int i = 0; i < parts.size(); i++) {
                    try (Lane v = new Lane(parts.get(i), "video/", startsUs.get(i), mux, track)) {
                        track = v.track;
                        while (v.next() != Long.MAX_VALUE) (a.next() < v.next() ? a : v).copy(mux);
                    }
                }
                while (a.next() != Long.MAX_VALUE) a.copy(mux);
            }
        } finally {
            mux.close();
        }
    }

    /** A ping-pong clip's backward copy (ReversedSegmentCache): the same pieces, each decoded, turned round and encoded. */
    static void reverse(File in, File out, int framesPerPiece) throws Exception {
        long[] t = Film.times(in);
        StringBuilder probe = new StringBuilder("start_time=0\nwidth=640\nheight=360\n");
        for (long at : t) probe.append(String.format(Locale.US, "pts_time=%.6f\n", at / 1e6));
        List<ReversePieces.Piece> pieces = ReversePieces.plan(ReversePieces.parseProbe(probe.toString()), 0, 1e6, framesPerPiece);
        long end = Math.round(pieces.get(pieces.size() - 1).next * 1e6);
        Mp4Muxer mux = mux(out);
        Encoder[] video = {null};
        try {
            for (int k = pieces.size() - 1; k >= 0; k--) {
                ReversePieces.Piece p = pieces.get(k);
                List<byte[]> held = new ArrayList<>();
                List<Long> times = new ArrayList<>();
                int[] size = new int[2];
                Film.frames(in, Math.round(p.first * 1e6) - 100, Math.round(p.last * 1e6) + 100, (yuv, w, h, at) -> {
                    held.add(yuv);
                    times.add(at);
                    size[0] = w;
                    size[1] = h;
                });
                if (video[0] == null) {
                    MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, size[0], size[1]);
                    f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
                    f.setInteger(MediaFormat.KEY_BIT_RATE, 3_000_000);
                    f.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
                    f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
                    video[0] = new Encoder(f, mux, 0);
                }
                for (int i = held.size() - 1; i >= 0; i--) {
                    long shownUntil = i + 1 < times.size() ? times.get(i + 1) : Math.round(p.next * 1e6);
                    video[0].frame(held.get(i), size[0], size[1], end - shownUntil);
                }
            }
            video[0].end();

            Film.Pcm s = Film.sound(in);
            int n = s.s.length / s.channels;
            ByteBuffer back = ByteBuffer.allocate(s.s.length * 2).order(ByteOrder.nativeOrder());
            for (int i = n - 1; i >= 0; i--) for (int ch = 0; ch < s.channels; ch++) back.putShort(s.s[i * s.channels + ch]);
            MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, s.rate, s.channels);
            f.setInteger(MediaFormat.KEY_BIT_RATE, 192_000);
            f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            MediaCodec named = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            int runUp = EncoderDelay.known(null, named.getName(), s.rate, s.channels);
            Film.say("the AAC encoder is " + named.getName() + ", its run-up " + runUp + " samples");
            named.release();
            Encoder audio = new Encoder(f, mux, -runUp * 1_000_000L / s.rate);
            byte[] bytes = back.array();
            for (int at = 0; at < bytes.length; ) {
                at += audio.sound(bytes, at, at / 2 / s.channels * 1_000_000L / s.rate);
            }
            audio.end();
        } finally {
            if (video[0] != null) video[0].close();
            mux.close();
        }
    }

    /** One of the phone's encoders writing into the file. */
    private static final class Encoder implements AutoCloseable {
        private final MediaCodec c;
        private final Mp4Muxer mux;
        private final long shiftUs;
        private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        private int track = -1;

        Encoder(MediaFormat f, Mp4Muxer mux, long shiftUs) throws Exception {
            this.mux = mux;
            this.shiftUs = shiftUs;
            c = MediaCodec.createEncoderByType(f.getString(MediaFormat.KEY_MIME));
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            c.start();
        }

        private int input() throws Exception {
            long until = SystemClock.elapsedRealtime() + 30_000;
            for (int i; ; drain(0)) {
                if ((i = c.dequeueInputBuffer(5_000)) >= 0) return i;
                if (SystemClock.elapsedRealtime() > until) throw new IllegalStateException("the encoder took nothing in for 30 s");
            }
        }

        void frame(byte[] yuv, int w, int h, long timeUs) throws Exception {
            int in = input();
            Image image = c.getInputImage(in);
            Rect r = image.getCropRect();
            int at = 0;
            for (int p = 0; p < 3; p++) {
                Image.Plane plane = image.getPlanes()[p];
                ByteBuffer b = plane.getBuffer();
                int half = p == 0 ? 1 : 2;
                for (int y = 0; y < h / half; y++) {
                    int to = (r.top / half + y) * plane.getRowStride() + r.left / half * plane.getPixelStride();
                    for (int i = 0; i < w / half; i++) b.put(to + i * plane.getPixelStride(), yuv[at++]);
                }
            }
            c.queueInputBuffer(in, 0, w * h * 3 / 2, timeUs, 0);
            drain(0);
        }

        int sound(byte[] pcm, int at, long timeUs) throws Exception {
            int in = input();
            ByteBuffer b = c.getInputBuffer(in);
            b.clear();
            int n = Math.min(pcm.length - at, b.remaining() / 4 * 4);
            b.put(pcm, at, n);
            c.queueInputBuffer(in, 0, n, timeUs, 0);
            drain(0);
            return n;
        }

        void end() throws Exception {
            c.queueInputBuffer(input(), 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            long until = SystemClock.elapsedRealtime() + 60_000;
            while (!drain(5_000)) if (SystemClock.elapsedRealtime() > until) throw new IllegalStateException("the encoder did not finish");
        }

        /** Writes what is ready; true at the end. */
        private boolean drain(long waitUs) throws Exception {
            while (true) {
                int o = c.dequeueOutputBuffer(info, waitUs);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    Format f = MediaFormatUtil.createFormatFromMediaFormat(c.getOutputFormat());
                    track = mux.addTrack(f);
                    continue;
                }
                if (o < 0) return false;
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    ByteBuffer from = c.getOutputBuffer(o);
                    from.position(info.offset).limit(info.offset + info.size);
                    ByteBuffer copy = ByteBuffer.allocateDirect(info.size);
                    copy.put(from).flip();
                    boolean key = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                    mux.writeSampleData(track, copy, new BufferInfo(info.presentationTimeUs + shiftUs, info.size, key ? C.BUFFER_FLAG_KEY_FRAME : 0));
                }
                c.releaseOutputBuffer(o, false);
                if (end) return true;
            }
        }

        @Override
        public void close() { c.release(); }
    }

    /**
     * Loudness as FFmpeg's ebur128 gives it (LoudnessAnalyzer.measure): ITU-R BS.1770-4, integrated, in LUFS. Blocks of 400 ms
     * every 100 ms; those under -70 LUFS, then those more than 10 LU under the rest, are left out. Mono and stereo.
     */
    static double loudness(Film.Pcm p) {
        int n = p.s.length / p.channels, hop = p.rate / 10, hops = n / hop;
        double[] power = new double[hops];
        for (int ch = 0; ch < p.channels; ch++) {
            double[] a = shelf(p.rate), b = highPass(p.rate);
            double x1 = 0, x2 = 0, y1 = 0, y2 = 0, z1 = 0, z2 = 0;
            for (int i = 0; i < hops * hop; i++) {
                double x = p.s[i * p.channels + ch] / 32768.0;
                double y = a[0] * x + a[1] * x1 + a[2] * x2 - a[3] * y1 - a[4] * y2;
                double z = b[0] * y + b[1] * y1 + b[2] * y2 - b[3] * z1 - b[4] * z2;
                x2 = x1; x1 = x; y2 = y1; y1 = y; z2 = z1; z1 = z;
                power[i / hop] += z * z / hop;
            }
        }
        double[] blocks = new double[Math.max(0, hops - 3)];
        for (int i = 0; i < blocks.length; i++) blocks[i] = (power[i] + power[i + 1] + power[i + 2] + power[i + 3]) / 4;
        double gate = mean(blocks, lufsToPower(-70));
        return powerToLufs(mean(blocks, Math.max(lufsToPower(-70), gate / 10)));
    }

    private static double mean(double[] blocks, double over) {
        return Arrays.stream(blocks).filter(b -> b > over).average().orElse(0);
    }

    private static double lufsToPower(double l) { return Math.pow(10, (l + 0.691) / 10); }

    private static double powerToLufs(double p) { return p <= 0 ? Double.NEGATIVE_INFINITY : -0.691 + 10 * Math.log10(p); }

    /** BS.1770's first filter (the head), for any rate. */
    private static double[] shelf(int rate) {
        double k = Math.tan(Math.PI * 1681.974450955533 / rate), q = 0.7071752369554196;
        double vh = Math.pow(10, 3.999843853973347 / 20), vb = Math.pow(vh, 0.4996667741545416), a0 = 1 + k / q + k * k;
        return new double[] {(vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0,
                2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0};
    }

    /** BS.1770's second filter (low sounds count less). */
    private static double[] highPass(int rate) {
        double k = Math.tan(Math.PI * 38.13547087602444 / rate), q = 0.5003270373238773, a0 = 1 + k / q + k * k;
        return new double[] {1, -2, 1, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0};
    }

    static List<File> list(File... f) { return Collections.unmodifiableList(Arrays.asList(f)); }
}
