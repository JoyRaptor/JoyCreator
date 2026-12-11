package com.fadcam.ui.faditor;

import android.content.Context;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * DEBUG BUILDS ONLY. STU-5a phone check: TEST projects of real (generated) video clips, so speed and blends play through
 * the player as a person's clips do. Used by RoomDoorActivity:
 * <pre>am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room studio --es seed_stu5a "TEST ..." --es seed_shape timing|trim</pre>
 * <b>timing</b>: A green 2x (5 s of media, 2.5 s on the timeline) -600 ms dissolve- B red 0.5x (2 s, 4 s) -600 ms dissolve-
 * C yellow (2 s) | D cyan looped (1.5 s + 1.5 s loop) | E white (2 s), a text 500-1500 ms into E. Clips overlap at
 * transitions, so the model's starts are 0, 1900, 5300, 7300, 10300. The editor opens with the per-tick playhead trace on.
 * <b>trim</b>: A green (5 s) | B red (5 s), a text "TEST TRIM" at 6-8 s (over B, not anchored).
 * Both log "stu5a seeded project=... shape=... starts=..." under StudioTestSeed. Cleanup is StudioTestSeed's (by name).
 */
public final class Stu5aSeed {
    private static final String TAG = "StudioTestSeed";
    private static final int W = 320, H = 240, FPS = 30;

    private Stu5aSeed() {}

    /** @return the new project's id, or null (logged). */
    @Nullable
    public static String seed(@NonNull Context app, @Nullable String name, @Nullable String shape) {
        if (!StudioTestSeed.isTestName(name)) { Log.w(TAG, "stu5a seed refused, not a TEST name: " + name); return null; }
        boolean trim = "trim".equals(shape);
        try {
            ProjectStorage st = new ProjectStorage(app);
            FaditorProject p = new FaditorProject(name.trim());
            File dir = new File(st.projectDir(p.getId()), "assets");
            if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("could not make " + dir);
            Timeline tl = p.getTimeline();
            tl.setClipsOverlapAtTransitions(true);
            if (trim) {
                tl.addClip(clip(video(dir, "TEST_stu5a_green.mp4", 0, 200, 0, 6000), 6000, 5000, 1f, "TEST green"));
                tl.addClip(clip(video(dir, "TEST_stu5a_red.mp4", 220, 0, 0, 6000), 6000, 5000, 1f, "TEST red"));
                tl.addTextOverlay(text("TEST TRIM", 6000, 8000));
            } else {
                tl.addClip(clip(video(dir, "TEST_stu5a_green.mp4", 0, 200, 0, 6000), 6000, 5000, 2f, "TEST A 2x"));
                tl.addClip(clip(video(dir, "TEST_stu5a_red.mp4", 220, 0, 0, 3000), 3000, 2000, 0.5f, "TEST B half"));
                tl.addClip(clip(video(dir, "TEST_stu5a_yellow.mp4", 220, 220, 0, 3000), 3000, 2000, 1f, "TEST C"));
                Clip d = clip(video(dir, "TEST_stu5a_cyan.mp4", 0, 200, 220, 3000), 3000, 1500, 1f, "TEST D loop");
                d.setLoopMode(Clip.LOOP_MODE_NORMAL);
                d.setLoopAfterMs(1500);
                tl.addClip(d);
                tl.addClip(clip(video(dir, "TEST_stu5a_white.mp4", 230, 230, 230, 3000), 3000, 2000, 1f, "TEST E"));
                tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 600, 0));
                tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 600, 1));
                tl.addTextOverlay(text("TEST WORD", 10800, 11800));
            }
            boolean ok = st.save(p);
            StringBuilder starts = new StringBuilder();
            for (int i = 0; i < tl.getClipCount(); i++) starts.append(i == 0 ? "" : ",").append(tl.getClipStartMs(i));
            Log.i(TAG, "stu5a seeded project=" + p.getId() + " name=\"" + p.getName() + "\" shape=" + (trim ? "trim" : "timing")
                    + " clips=" + tl.getClipCount() + " starts=" + starts + " total=" + tl.getTotalDurationMs() + " saved=" + ok);
            return ok ? p.getId() : null;
        } catch (Exception e) {
            Log.w(TAG, "stu5a seed failed: " + e, e);
            return null;
        }
    }

    private static Clip clip(File mp4, long sourceMs, long outMs, float speed, String label) {
        Clip c = new Clip(Uri.fromFile(mp4), sourceMs);
        c.setSourceDurationMs(sourceMs);
        c.setOutPointMs(outMs);
        c.setSpeedMultiplier(speed);
        c.setAudioMuted(true);
        c.setDisplayName(label);
        return c;
    }

    private static TextOverlayItem text(String s, long startMs, long endMs) {
        TextOverlayItem t = new TextOverlayItem(s, 0xFFFFFFFF, 0.5f, 0.3f, 0.12f, 0f);
        t.setTimeRange(startMs, endMs);
        return t;
    }

    /** A silent H.264 clip of one flat colour (BT.601 limited range), {@code ms} long at 30 fps. */
    private static File video(File dir, String file, int r, int g, int b, long ms) throws Exception {
        File out = new File(dir, file);
        int yv = clamp(16 + (66 * r + 129 * g + 25 * b + 128) / 256);
        int uv = clamp(128 + (-38 * r - 74 * g + 112 * b + 128) / 256);
        int vv = clamp(128 + (112 * r - 94 * g - 18 * b + 128) / 256);
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 400_000);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        MediaMuxer mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();
            int frames = (int) (ms * FPS / 1000), fed = 0, track = -1;
            boolean inDone = false, muxing = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long deadline = System.currentTimeMillis() + 60_000;
            while (System.currentTimeMillis() < deadline) {
                if (!inDone) {
                    int ii = enc.dequeueInputBuffer(10_000);
                    if (ii >= 0) {
                        long pts = fed * 1_000_000L / FPS;
                        if (fed >= frames) {
                            enc.queueInputBuffer(ii, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            Image img = enc.getInputImage(ii);
                            if (img == null) throw new IllegalStateException("no input image");
                            fill(img.getPlanes()[0], W, H, yv);
                            fill(img.getPlanes()[1], W / 2, H / 2, uv);
                            fill(img.getPlanes()[2], W / 2, H / 2, vv);
                            enc.queueInputBuffer(ii, 0, W * H * 3 / 2, pts, 0);
                            fed++;
                        }
                    }
                }
                int oi = enc.dequeueOutputBuffer(info, 10_000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.getOutputFormat());
                    mux.start();
                    muxing = true;
                } else if (oi >= 0) {
                    ByteBuffer bb = enc.getOutputBuffer(oi);
                    boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (bb != null && muxing && !config && info.size > 0) {
                        bb.position(info.offset).limit(info.offset + info.size);
                        mux.writeSampleData(track, bb, info);
                    }
                    enc.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            if (!muxing) throw new IllegalStateException("encoder gave no output format");
        } finally {
            try { enc.stop(); } catch (Exception ignored) { }
            enc.release();
            try { mux.stop(); } catch (Exception ignored) { }
            mux.release();
        }
        return out;
    }

    /** Every sample of one plane set to {@code v}, honouring the codec's row and pixel strides. */
    private static void fill(Image.Plane pl, int w, int h, int v) {
        ByteBuffer buf = pl.getBuffer();
        int rs = pl.getRowStride(), ps = pl.getPixelStride();
        byte bv = (byte) v;
        for (int y = 0; y < h; y++) {
            int row = y * rs;
            for (int x = 0; x < w; x++) {
                int at = row + x * ps;
                if (at < buf.limit()) buf.put(at, bv);
            }
        }
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }
}
