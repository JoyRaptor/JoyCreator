package com.fadcam.looks;

import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.SystemClock;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * The walk's own films, painted straight into the encoder's pictures. Drawn through the emulator's graphics chip some
 * pictures reached the encoder black (12-30: the first two of every film and now and then one more).
 */
public final class StateWalkFilmMaker {
    static final int W = 640, H = 360, SIDE = 120;

    private StateWalkFilmMaker() {}

    /** Grey bars, and a chequered block: orange, 2 pixels to the right each picture, or blue, higher up and to the left. */
    private static void paint(Image im, int frame, boolean blue) {
        int left = blue ? 460 - 2 * frame : 20 + 2 * frame, top = blue ? 20 : 120;
        for (int p = 0; p < 3; p++) {
            Image.Plane plane = im.getPlanes()[p];
            ByteBuffer b = plane.getBuffer();
            int step = p == 0 ? 1 : 2;
            for (int y = 0; y < H / step; y++) for (int x = 0; x < W / step; x++) {
                int px = x * step, py = y * step, v;
                if (px >= left && px < left + SIDE && py >= top && py < top + SIDE) {
                    int cell = ((px - left) / 20 * 7 + (py - top) / 20 * 5) % 4 * 12;       // four shades, so the block has edges inside it
                    v = p == 0 ? (blue ? 70 : 130) + cell : p == 1 ? (blue ? 200 : 60) : blue ? 100 : 180;
                } else {
                    v = p == 0 ? (px % 40 < 10 ? 110 : 64) : 128;
                }
                b.put(y * plane.getRowStride() + x * plane.getPixelStride(), (byte) v);
            }
        }
    }

    static void make(File out, int fps, int frames, boolean blue) throws Exception { make(out, fps, frames, blue, i -> i); }

    /** The same, with {@code which} of the block's places for each picture: a film played backwards, say. */
    public static void make(File out, int fps, int frames, boolean blue, java.util.function.IntUnaryOperator which) throws Exception {
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        MediaMuxer muxer = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = -1;
        try {
            encoder.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long until = SystemClock.uptimeMillis() + 120_000;
            for (int sent = 0; ; ) {
                if (SystemClock.uptimeMillis() > until) throw new AssertionError("the test's film was not made in two minutes");
                int in = sent <= frames ? encoder.dequeueInputBuffer(10_000) : -1;
                if (in >= 0) {
                    long at = sent * 1_000_000L / fps;
                    if (sent < frames) {
                        paint(encoder.getInputImage(in), which.applyAsInt(sent), blue);
                        encoder.queueInputBuffer(in, 0, W * H * 3 / 2, at, 0);
                    } else {
                        encoder.queueInputBuffer(in, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    }
                    sent++;
                }
                int o = encoder.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                } else if (o >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) muxer.writeSampleData(track, encoder.getOutputBuffer(o), info);
                    encoder.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
        } finally {
            encoder.release();
            if (track >= 0) muxer.stop();
            muxer.release();
        }
    }
}
