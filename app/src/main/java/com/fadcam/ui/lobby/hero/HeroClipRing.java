package com.fadcam.ui.lobby.hero;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import android.util.Log;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * The last few seconds of a room's own picture, kept as a hero clip (HERO-1): the way a dash camera keeps its last
 * minutes. While the room runs, each frame (at most {@link HeroPrefs#FPS} a second) is copied by the GPU from the
 * room's window into the hardware H.264 encoder's own surface at the lobby card's real size, centre-cropped to the
 * card's shape; the encoded frames sit in memory and only the last few seconds are kept (a few MB). When the person
 * leaves, {@link #snapshot()} takes them and {@link Snapshot#writeTo} makes the {@code .hero.mp4}: no frame is ever
 * read back through the CPU, and nothing is written while the room is open.
 *
 * <p>The encoder setup is TextLab's quick export's ({@code textlab.LookVideo}): H.264 at the card's size, a keyframe
 * every second (so the clip can start cleanly on one), drawn into the codec's input surface on the room's GL thread.
 * One copy per frame (a {@code glBlitFramebuffer}) is all the room pays.</p>
 *
 * <p>GL-thread only, except {@link Snapshot}. Any failure turns recording off quietly: the room is never affected and
 * the hero falls back to its still.</p>
 */
public final class HeroClipRing {

    private static final String TAG = "HeroClip";
    private static final String MIME = MediaFormat.MIMETYPE_VIDEO_AVC;
    /** EGL_RECORDABLE_ANDROID: a config whose window surfaces an encoder can take. */
    public static final int EGL_RECORDABLE_ANDROID = 0x3142;

    private final int w, h, fps;
    private final long keepUs;
    private final long frameNs;
    @Nullable private MediaCodec codec;
    @Nullable private Surface input;
    private EGLSurface enc = EGL14.EGL_NO_SURFACE;
    @Nullable private MediaFormat format;
    private final ArrayDeque<Sample> kept = new ArrayDeque<>();
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    /** The clip's own clock: it runs only while frames come, so a pause leaves no frozen stretch. */
    private long ptsNs, lastNs = -1;
    /** When the next frame is wanted: a steady schedule, so a room drawing at 40 or 60 a second still gives 30. */
    private long nextNs;
    private boolean broken;

    /** One encoded frame. */
    static final class Sample {
        final byte[] data;
        final long ptsUs;
        final boolean key;

        Sample(byte[] data, long ptsUs, boolean key) {
            this.data = data;
            this.ptsUs = ptsUs;
            this.key = key;
        }
    }

    /**
     * @param w        the clip's width (even), {@link HeroPrefs#clipSize}
     * @param h        its height (even)
     * @param seconds  how much of the end to keep (the clip is about this long)
     */
    public HeroClipRing(int w, int h, int fps, double seconds) {
        this.w = w;
        this.h = h;
        this.fps = fps;
        this.keepUs = (long) (seconds * 1_000_000);
        this.frameNs = 1_000_000_000L / fps;
    }

    /** True once something went wrong: nothing more is recorded. */
    public boolean broken() {
        return broken;
    }

    /**
     * Copy the frame just drawn into {@code window} (not yet swapped) into the clip, if a frame is due. Call on the GL
     * thread right before {@code eglSwapBuffers(window)}; the context is current on {@code window} again afterwards.
     *
     * @param cfg a config made with {@link #EGL_RECORDABLE_ANDROID}; the room's own
     */
    public void frame(@NonNull EGLDisplay display, @NonNull EGLConfig cfg, @NonNull EGLContext ctx,
                      @NonNull EGLSurface window, int srcW, int srcH, long nowNs) {
        if (broken || srcW <= 0 || srcH <= 0) return;
        if (!due(nowNs)) return;
        try {
            if (codec == null) begin(display, cfg);
            if (!EGL14.eglMakeCurrent(display, enc, window, ctx)) throw new IllegalStateException("eglMakeCurrent");
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) { /* the room's own, not ours */ }
            int[] c = HeroPick.centreCrop(srcW, srcH, w, h);
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 0);
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, 0);
            GLES30.glViewport(0, 0, w, h);
            GLES30.glBlitFramebuffer(c[0], c[1], c[0] + c[2], c[1] + c[3], 0, 0, w, h,
                    GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_LINEAR);
            // e.g. a multisampled window cannot be copied with scaling: record nothing rather than a black clip
            int err = GLES30.glGetError();
            if (err != GLES30.GL_NO_ERROR) throw new IllegalStateException("the copy into the encoder failed: " + err);
            took(nowNs);
            EGLExt.eglPresentationTimeANDROID(display, enc, ptsNs);
            EGL14.eglSwapBuffers(display, enc);
            drain();
        } catch (Exception e) {
            Log.w(TAG, "hero recording stopped", e);
            broken = true;
            release(display);
        } finally {
            EGL14.eglMakeCurrent(display, window, window, ctx);
        }
    }

    /** True when a frame is due at {@code nowNs} (at most {@link #fps} a second). */
    public boolean due(long nowNs) {
        return !broken && (lastNs < 0 || nowNs >= nextNs - frameNs / 3);
    }

    /** A frame went in at {@code nowNs}: the clip's clock moves on by the real time between frames (a pause counts
     *  as at most four frames), and the next one is wanted a frame later on the schedule (never far behind it). */
    private void took(long nowNs) {
        ptsNs += lastNs < 0 ? frameNs : Math.min(nowNs - lastNs, 4 * frameNs);
        nextNs = lastNs < 0 ? nowNs + frameNs : Math.max(nextNs + frameNs, nowNs);
        lastNs = nowNs;
    }

    /**
     * Draw one frame of the clip with {@code draw} (it paints framebuffer 0, which is the encoder's surface, at the
     * clip's size), if a frame is due. For a room that cannot be copied from its window (a multisampled one): it draws
     * its picture once more for the clip. The encoder's surface is made current with {@code ctx} (a context of
     * {@code cfg}, which must be recordable); the caller makes its own surface current again afterwards.
     */
    public void frameDrawn(@NonNull EGLDisplay display, @NonNull EGLConfig cfg, @NonNull EGLContext ctx,
                           @NonNull Runnable draw, long nowNs) {
        if (!due(nowNs)) return;
        try {
            if (codec == null) begin(display, cfg);
            if (!EGL14.eglMakeCurrent(display, enc, enc, ctx)) throw new IllegalStateException("eglMakeCurrent");
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) { /* not ours */ }
            draw.run();
            int err = GLES30.glGetError();
            if (err != GLES30.GL_NO_ERROR) throw new IllegalStateException("the clip's drawing failed: " + err);
            took(nowNs);
            EGLExt.eglPresentationTimeANDROID(display, enc, ptsNs);
            EGL14.eglSwapBuffers(display, enc);
            drain();
        } catch (Exception e) {
            Log.w(TAG, "hero recording stopped", e);
            broken = true;
            release(display);
        }
    }

    /** The room's picture stopped for a while (paused): the next frame follows straight on, as a cut. */
    public void gap() {
        lastNs = -1;
    }

    private void begin(@NonNull EGLDisplay display, @NonNull EGLConfig cfg) throws Exception {
        MediaFormat f = MediaFormat.createVideoFormat(MIME, w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        // about 4 Mbit/s for a 1080 x 666 card: sharp on moving particles, about 1.5 MB for three seconds
        f.setInteger(MediaFormat.KEY_BIT_RATE, (int) Math.min(12_000_000L, (long) w * h * fps / 5));
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        String name = hardwareEncoder(f);
        if (name == null) throw new IllegalStateException("no hardware H.264 encoder: a software one would slow the room");
        MediaCodec mc = MediaCodec.createByCodecName(name);
        codec = mc;
        mc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        input = mc.createInputSurface();
        mc.start();
        enc = EGL14.eglCreateWindowSurface(display, cfg, input, new int[]{EGL14.EGL_NONE}, 0);
        if (enc == EGL14.EGL_NO_SURFACE) throw new IllegalStateException("the encoder's surface could not be drawn on");
    }

    /**
     * The phone's hardware H.264 encoder for this format, or null. A software encoder takes the CPU the room needs (on
     * an emulator it starved the whole app), so without a hardware one nothing is recorded and the hero keeps its still.
     */
    @Nullable
    static String hardwareEncoder(@NonNull MediaFormat f) {
        return hardwareEncoder(f.getInteger(MediaFormat.KEY_WIDTH), f.getInteger(MediaFormat.KEY_HEIGHT));
    }

    /** The same for a clip of this size; every room's lobby clip asks here ({@link HeroEncoderRule}). */
    @Nullable
    public static String hardwareEncoder(int w, int h) {
        java.util.List<HeroEncoderRule.Encoder> all = new java.util.ArrayList<>();
        for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (!info.isEncoder()) continue;
            for (String type : info.getSupportedTypes()) {
                if (!type.equalsIgnoreCase(MIME)) continue;
                all.add(new HeroEncoderRule.Encoder() {
                    @Override public String name() { return info.getName(); }

                    @Override public Boolean hardware() {
                        return android.os.Build.VERSION.SDK_INT >= 29 ? Boolean.valueOf(info.isHardwareAccelerated()) : null;
                    }

                    @Override public boolean takes(int cw, int ch) {
                        MediaCodecInfo.VideoCapabilities v = info.getCapabilitiesForType(MIME).getVideoCapabilities();
                        return v == null || v.isSizeSupported(cw, ch);
                    }
                });
            }
        }
        return HeroEncoderRule.pick(all, w, h);
    }
    /** Whatever the encoder has finished, into memory; frames older than the kept span go (from a keyframe on). */
    private void drain() {
        MediaCodec mc = codec;
        if (mc == null) return;
        while (true) {
            int i = mc.dequeueOutputBuffer(info, 0);
            if (i == MediaCodec.INFO_TRY_AGAIN_LATER) break;
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                format = mc.getOutputFormat();
                continue;
            }
            if (i < 0) continue;
            ByteBuffer b = mc.getOutputBuffer(i);
            boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
            if (b != null && info.size > 0 && !config && info.presentationTimeUs >= 0) {
                byte[] d = new byte[info.size];
                b.position(info.offset);
                b.get(d, 0, info.size);
                boolean key = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                // the kept frames always start on a keyframe, so the clip starts clean
                if (!kept.isEmpty() || key) {
                    kept.addLast(new Sample(d, info.presentationTimeUs, key));
                }
            }
            mc.releaseOutputBuffer(i, false);
        }
        trim();
    }

    /** Drop from the front while the next keyframe still leaves at least the kept span. */
    private void trim() {
        if (kept.isEmpty()) return;
        long newest = kept.peekLast().ptsUs;
        while (true) {
            Sample next = null;
            boolean first = true;
            for (Sample s : kept) {
                if (first) { first = false; continue; }
                if (s.key) { next = s; break; }
            }
            if (next == null || newest - next.ptsUs < keepUs) return;
            while (kept.peekFirst() != next) kept.removeFirst();
        }
    }

    /** What has been kept, for the lobby; null when there is not a second of it yet. */
    @Nullable
    public Snapshot snapshot() {
        drain();
        if (format == null || kept.isEmpty()) return null;
        long span = kept.peekLast().ptsUs - kept.peekFirst().ptsUs;
        if (span < 1_000_000L) return null;
        return new Snapshot(format, new ArrayList<>(kept), fps);
    }

    /** GL thread: the encoder and its surface go; what was kept goes too. */
    public void release(@NonNull EGLDisplay display) {
        if (enc != EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroySurface(display, enc);
            enc = EGL14.EGL_NO_SURFACE;
        }
        MediaCodec mc = codec;
        codec = null;
        if (mc != null) {
            try { mc.stop(); } catch (RuntimeException ignored) { }
            mc.release();
        }
        if (input != null) {
            input.release();
            input = null;
        }
        kept.clear();
        lastNs = -1;
        ptsNs = 0;
    }

    /** The kept frames, ready to be written on any thread. */
    public static final class Snapshot {
        private final MediaFormat format;
        private final List<Sample> samples;
        private final int fps;

        Snapshot(MediaFormat format, List<Sample> samples, int fps) {
            this.format = format;
            this.samples = samples;
            this.fps = fps;
        }

        /** How long the clip is, in seconds. */
        public double seconds() {
            return (samples.get(samples.size() - 1).ptsUs - samples.get(0).ptsUs) / 1e6 + 1.0 / fps;
        }

        /** Any thread: write the clip as an MP4 to {@code out}. False (and nothing left behind) when it fails. */
        public boolean writeTo(@NonNull File out) {
            MediaMuxer mux = null;
            boolean ok = false;
            try {
                mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                int track = mux.addTrack(format);
                mux.start();
                long t0 = samples.get(0).ptsUs;
                MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
                for (Sample s : samples) {
                    bi.set(0, s.data.length, s.ptsUs - t0, s.key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                    mux.writeSampleData(track, ByteBuffer.wrap(s.data), bi);
                }
                mux.stop();
                ok = true;
            } catch (Exception e) {
                Log.w(TAG, "the hero clip was not written", e);
            } finally {
                if (mux != null) {
                    try { mux.release(); } catch (RuntimeException ignored) { }
                }
                if (!ok) //noinspection ResultOfMethodCallIgnored
                    out.delete();
            }
            return ok;
        }
    }
}
