package com.fadcam.vislab.room;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Surface;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.export.SequentialFrameReader;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * DEBUG ONLY. VL-c / review V3 on a real phone: two layers playing ONE video at 1x and 2x should settle on one hardware
 * decoder each ({@link VideoHeads}), not rebuild a decoder on every frame as before the fix.
 * <ol>
 *   <li>Makes a 10 s 720p test video in the app's own files (nothing of the owner's is read).</li>
 *   <li>Run "heads": 300 room frames (10 s at 30 fps), each asking the 1x and the 2x moment through {@link VideoHeads}
 *       with Studio's real decoder ({@link SequentialFrameReader}). Counts decoder opens and time a frame.</li>
 *   <li>Run "control": the same frames through ONE shared reader that restarts on every jump back (the old
 *       behaviour). It must rebuild far more often, which proves the count can see the fault.</li>
 * </ol>
 * Logs to tag {@code V3Bench}: "result run=heads opens=N msPerFrame=..." and "result run=control ...", then "done".
 */
public class VideoHeadsBenchActivity extends Activity {

    private static final String TAG = "V3Bench";
    private static final int W = 1280, H = 720, FPS = 30, SECONDS = 10;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        new Thread(this::run, "V3Bench").start();
    }

    private void run() {
        try {
            File f = new File(getFilesDir(), "v3bench.mp4");
            if (!f.exists() || f.length() < 10_000) makeVideo(f);
            Log.i(TAG, "video " + f.length() + " bytes");
            Uri uri = Uri.fromFile(f);
            long durUs = SECONDS * 1_000_000L;
            heads(uri, durUs);
            control(uri, durUs);
        } catch (Throwable t) {
            Log.e(TAG, "failed", t);
        }
        Log.i(TAG, "done");
        runOnUiThread(this::finish);
    }

    private void heads(@NonNull Uri uri, long durUs) {
        final int[] opens = {0};
        VideoHeads<SequentialFrameReader> h = new VideoHeads<>(new VideoHeads.Readers<SequentialFrameReader>() {
            @NonNull
            @Override
            public SequentialFrameReader open() {
                opens[0]++;
                return new SequentialFrameReader(getApplicationContext(), uri);
            }

            @Override
            public void close(@NonNull SequentialFrameReader r) {
                r.release();
            }
        });
        int missing = 0;
        long t0 = System.nanoTime();
        for (int i = 0; i < SECONDS * FPS; i++) {
            long room = i * 1_000_000L / FPS;
            for (int speed = 1; speed <= 2; speed++) {
                long us = (room * speed) % durUs;
                SequentialFrameReader r = h.readerFor(us);
                if (r.frameAt(us, 540, 540) == null) missing++;
            }
        }
        double ms = (System.nanoTime() - t0) / 1e6 / (SECONDS * FPS);
        Log.i(TAG, "result run=heads opens=" + opens[0] + " open_now=" + h.open() + " missing=" + missing
                + " msPerFrame=" + String.format(java.util.Locale.ROOT, "%.1f", ms));
        h.closeAll();
    }

    private void control(@NonNull Uri uri, long durUs) {
        int opens = 1, missing = 0;
        SequentialFrameReader r = new SequentialFrameReader(getApplicationContext(), uri);
        long last = -1;
        long t0 = System.nanoTime();
        int frames = 60;   // the old way is slow: 2 s of room time is enough to show it
        for (int i = 0; i < frames; i++) {
            long room = i * 1_000_000L / FPS;
            for (int speed = 1; speed <= 2; speed++) {
                long us = (room * speed) % durUs;
                if (us < last) {
                    r.release();
                    r = new SequentialFrameReader(getApplicationContext(), uri);
                    opens++;
                }
                last = us;
                if (r.frameAt(us, 540, 540) == null) missing++;
            }
        }
        double ms = (System.nanoTime() - t0) / 1e6 / frames;
        r.release();
        Log.i(TAG, "result run=control frames=" + frames + " opens=" + opens + " missing=" + missing
                + " msPerFrame=" + String.format(java.util.Locale.ROOT, "%.1f", ms));
    }

    /** A plain moving test pattern, H.264, drawn through the encoder's own surface. */
    private static void makeVideo(@NonNull File out) throws Exception {
        MediaFormat fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H);
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000);
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        Surface in = enc.createInputSurface();
        enc.start();
        MediaMuxer mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(120);
        int track = -1;
        boolean started = false;
        int written = 0;
        int total = SECONDS * FPS;
        for (int i = 0; i <= total; i++) {
            if (i < total) {
                Canvas c = in.lockHardwareCanvas();
                c.drawColor(Color.HSVToColor(new float[]{(i * 3) % 360, 0.6f, 0.5f}));
                p.setColor(Color.WHITE);
                c.drawCircle((i * 7) % W, H / 2f, 80, p);
                c.drawText("frame " + i, 80, 160, p);
                in.unlockCanvasAndPost(c);
            } else {
                enc.signalEndOfInputStream();
            }
            while (true) {
                int idx = enc.dequeueOutputBuffer(info, i < total ? 0 : 10_000);
                if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (i < total) break;
                    continue;
                }
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.getOutputFormat());
                    mux.start();
                    started = true;
                    continue;
                }
                if (idx < 0) continue;
                ByteBuffer buf = enc.getOutputBuffer(idx);
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                if (info.size > 0 && started && buf != null) {
                    info.presentationTimeUs = (long) written++ * 1_000_000L / FPS;   // surface stamps are wall time
                    mux.writeSampleData(track, buf, info);
                }
                enc.releaseOutputBuffer(idx, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    enc.stop();
                    enc.release();
                    in.release();
                    if (started) mux.stop();
                    mux.release();
                    return;
                }
            }
            Thread.sleep(5);
        }
    }
}
