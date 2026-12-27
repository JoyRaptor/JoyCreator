package cc.joycreator.portal;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.projection.MediaProjection;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Takes this phone's screen and makes H.264 of it. The screen is drawn into the encoder only when the engine has room
 * for one more picture ({@link #want}), so nothing old ever waits. One thread does everything.
 */
final class PortalShowCam {

    /** A still picture is sent twice more, sharper each time. */
    private static final int SHARPER = 2;
    private static final long STILL_MS = 250;

    private final MediaProjection projection;
    private final DisplayManager displays;
    private final HandlerThread thread = new HandlerThread("portal-show", android.os.Process.THREAD_PRIORITY_DISPLAY);
    private final Handler on;
    private final Runnable sharper = this::sharper;

    // All of these: the thread's own.
    private int watch;
    private int longSide;
    private int fps;
    private int bps;
    private int credit;
    private int left;
    private boolean dirty;
    private boolean seen;
    private int width;
    private int height;
    private int screenW;
    private int screenH;
    private byte[] headers = new byte[0];
    @Nullable private VirtualDisplay display;
    @Nullable private MediaCodec codec;
    @Nullable private Surface into;
    @Nullable private SurfaceTexture texture;
    @Nullable private Surface from;
    private EGLDisplay egl = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface tiny = EGL14.EGL_NO_SURFACE;
    private EGLSurface target = EGL14.EGL_NO_SURFACE;
    private EGLConfig config;
    private int program;
    private int name;
    private final float[] matrix = new float[16];
    private final FloatBuffer corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();

    private final DisplayManager.DisplayListener turned = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { }

        @Override public void onDisplayRemoved(int id) { }

        @Override public void onDisplayChanged(int id) {
            if (id != Display.DEFAULT_DISPLAY || watch == 0) return;
            int[] now = screen(displays);
            if (now[0] != screenW || now[1] != screenH) build();
        }
    };

    PortalShowCam(Context app, MediaProjection projection) {
        this.projection = projection;
        displays = (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
        corners.put(new float[] {-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
        thread.start();
        on = new Handler(thread.getLooper());
        displays.registerDisplayListener(turned, on);
    }

    /** Width and height as the phone is held now, and its density. */
    static int[] screen(DisplayManager displays) {
        DisplayMetrics m = new DisplayMetrics();
        Display d = displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (d == null) return new int[] {0, 0, 0};
        d.getRealMetrics(m);
        return new int[] {m.widthPixels, m.heightPixels, m.densityDpi};
    }

    void start(int watch, int maxWidth, int fps, int bps) {
        on.post(() -> {
            int[] now = screen(displays);
            this.watch = watch;
            longSide = PortalShowRules.longSide(now[0], now[1], maxWidth);
            this.fps = fps;
            this.bps = bps;
            credit = 0;
            build();
        });
    }

    void want(int watch, boolean key) {
        on.post(() -> {
            if (watch != this.watch) return;
            credit = Math.min(2, credit + 1);
            if (key && codec != null) {
                set(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
                dirty = seen;
            }
            draw();
        });
    }

    void bitrate(int watch, int bps) {
        on.post(() -> {
            if (watch != this.watch) return;
            this.bps = bps;
            set(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bps);
        });
    }

    /** Nobody looks now. The permission stays with us; the phone does no work for it. */
    void end(int watch) {
        on.post(() -> {
            if (watch != this.watch) return;
            this.watch = 0;
            if (display != null) display.setSurface(null);
            dropEncoder();
        });
    }

    void close() {
        on.post(() -> {
            watch = 0;
            displays.unregisterDisplayListener(turned);
            on.removeCallbacksAndMessages(null);
            if (display != null) display.release();
            display = null;
            dropEncoder();
            if (from != null) from.release();
            if (texture != null) texture.release();
            if (egl != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(egl, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                if (tiny != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(egl, tiny);
                EGL14.eglDestroyContext(egl, context);
                EGL14.eglReleaseThread();
            }
            thread.quitSafely();
        });
    }

    private void set(String what, int to) {
        if (codec == null) return;
        Bundle b = new Bundle();
        b.putInt(what, to);
        try {
            codec.setParameters(b);
        } catch (IllegalStateException e) {
            FLog.w("Portal", "the encoder did not take " + what);
        }
    }

    /** An encoder for the screen as it is held now, and the screen drawn at that size. */
    private void build() {
        int[] now = screen(displays);
        if (now[0] <= 0 || now[1] <= 0) return;
        screenW = now[0];
        screenH = now[1];
        try {
            dropEncoder();
            if (egl == EGL14.EGL_NO_DISPLAY) openGl();
            MediaCodec made = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            codec = made;
            MediaCodecInfo.VideoCapabilities can =
                    made.getCodecInfo().getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).getVideoCapabilities();
            int stepW = can.getWidthAlignment(), stepH = can.getHeightAlignment();
            int[] size = PortalShowRules.fit(screenW, screenH, longSide, stepW, stepH);
            for (int l = longSide; !can.isSizeSupported(size[0], size[1]) && l > 480; ) {
                l = l * 3 / 4;
                size = PortalShowRules.fit(screenW, screenH, l, stepW, stepH);
            }
            width = size[0];
            height = size[1];
            headers = new byte[0];
            made.setCallback(new Out(watch, width, height), on);
            try {
                made.configure(format(true), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            } catch (IllegalArgumentException | IllegalStateException e) {
                // Not every encoder takes every wish.
                made.reset();
                made.setCallback(new Out(watch, width, height), on);
                made.configure(format(false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            }
            into = made.createInputSurface();
            target = EGL14.eglCreateWindowSurface(egl, config, into, new int[] {EGL14.EGL_NONE}, 0);
            made.start();
            texture.setDefaultBufferSize(width, height);
            int dpi = Math.max(60, now[2] * width / screenW);
            seen = false;
            dirty = false;
            if (display == null) {
                display = projection.createVirtualDisplay("Joy Portal", width, height, dpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, from, null, on);
            } else {
                display.setSurface(null);
                display.resize(width, height, dpi);
                display.setSurface(from);
            }
        } catch (IOException | RuntimeException e) {
            FLog.e("Portal", "this phone's screen could not be shown", e);
            int was = watch;
            watch = 0;
            dropEncoder();
            PortalNative.unshown(was);
        }
    }

    private MediaFormat format(boolean best) {
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        f.setInteger(MediaFormat.KEY_BIT_RATE, bps);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        // Asked for when needed; a big picture every few seconds would make the link stutter.
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 3600);
        if (!best) return f;
        // Baseline: no picture ever waits for a later one.
        f.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
        f.setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel42);
        f.setInteger(MediaFormat.KEY_PRIORITY, 0);
        f.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
        f.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
        f.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) f.setInteger(MediaFormat.KEY_LATENCY, 1);
        return f;
    }

    private void dropEncoder() {
        on.removeCallbacks(sharper);
        if (target != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(egl, tiny, tiny, context);
            EGL14.eglDestroySurface(egl, target);
            target = EGL14.EGL_NO_SURFACE;
        }
        if (codec != null) {
            try {
                codec.stop();
            } catch (IllegalStateException e) {
                FLog.w("Portal", "the encoder had stopped already");
            }
            codec.release();
            codec = null;
        }
        if (into != null) into.release();
        into = null;
    }

    private final class Out extends MediaCodec.Callback {
        private final int mine;
        private final int w;
        private final int h;

        Out(int mine, int w, int h) {
            this.mine = mine;
            this.w = w;
            this.h = h;
        }

        @Override public void onInputBufferAvailable(@NonNull MediaCodec c, int i) { }

        @Override public void onOutputFormatChanged(@NonNull MediaCodec c, @NonNull MediaFormat f) { }

        @Override public void onError(@NonNull MediaCodec c, @NonNull MediaCodec.CodecException e) {
            FLog.e("Portal", "the encoder failed", e);
            if (c == codec && mine == watch && mine != 0) on.postDelayed(() -> {
                if (mine == watch && c == codec) build();
            }, 300);
        }

        @Override public void onOutputBufferAvailable(@NonNull MediaCodec c, int i, @NonNull MediaCodec.BufferInfo info) {
            if (c != codec) return;
            try {
                ByteBuffer b = c.getOutputBuffer(i);
                if (b == null || info.size <= 0) return;
                b.position(info.offset);
                b.limit(info.offset + info.size);
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    headers = new byte[info.size];
                    b.get(headers);
                    return;
                }
                boolean key = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                int extra = key ? headers.length : 0;
                byte[] data = new byte[extra + info.size];
                System.arraycopy(headers, 0, data, 0, extra);
                b.get(data, extra, info.size);
                if (mine == watch) {
                    PortalNative.shown(mine, data, key ? headers : new byte[0], info.presentationTimeUs, key, w, h);
                }
            } catch (IllegalStateException e) {
                FLog.w("Portal", "a picture was lost with its encoder");
            } finally {
                try {
                    c.releaseOutputBuffer(i, false);
                } catch (IllegalStateException e) {
                    FLog.w("Portal", "the encoder was gone");
                }
            }
        }
    }

    /** The screen changed. */
    private void came(SurfaceTexture t) {
        if (t != texture || egl == EGL14.EGL_NO_DISPLAY) return;
        EGLSurface s = target != EGL14.EGL_NO_SURFACE ? target : tiny;
        if (!EGL14.eglMakeCurrent(egl, s, s, context)) return;
        try {
            t.updateTexImage();
        } catch (RuntimeException e) {
            FLog.w("Portal", "a picture of the screen was lost");
            return;
        }
        t.getTransformMatrix(matrix);
        seen = true;
        dirty = true;
        left = SHARPER;
        draw();
    }

    private void sharper() {
        dirty = seen;
        draw();
    }

    private void draw() {
        if (!dirty || credit <= 0 || watch == 0 || target == EGL14.EGL_NO_SURFACE) return;
        if (!EGL14.eglMakeCurrent(egl, target, target, context)) return;
        GLES20.glViewport(0, 0, width, height);
        GLES20.glUseProgram(program);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, name);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "m"), 1, false, matrix, 0);
        int p = GLES20.glGetAttribLocation(program, "p");
        GLES20.glEnableVertexAttribArray(p);
        GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, corners);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        EGLExt.eglPresentationTimeANDROID(egl, target, System.nanoTime());
        if (!EGL14.eglSwapBuffers(egl, target)) return;
        credit--;
        dirty = false;
        on.removeCallbacks(sharper);
        if (left-- > 0) on.postDelayed(sharper, STILL_MS);
    }

    private void openGl() {
        egl = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2];
        if (!EGL14.eglInitialize(egl, v, 0, v, 1)) throw new IllegalStateException("no EGL");
        EGLConfig[] found = new EGLConfig[1];
        int recordable = 0x3142;
        EGL14.eglChooseConfig(egl, new int[] {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, recordable, 1,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE}, 0, found, 0, 1, v, 0);
        if (v[0] < 1) throw new IllegalStateException("no picture format");
        config = found[0];
        context = EGL14.eglCreateContext(egl, config, EGL14.EGL_NO_CONTEXT,
                new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        tiny = EGL14.eglCreatePbufferSurface(egl, config,
                new int[] {EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        if (!EGL14.eglMakeCurrent(egl, tiny, tiny, context)) throw new IllegalStateException("no drawing");
        program = GLES20.glCreateProgram();
        shader(GLES20.GL_VERTEX_SHADER, "attribute vec2 p;uniform mat4 m;varying vec2 t;"
                + "void main(){gl_Position=vec4(p,0.,1.);t=(m*vec4(p*.5+.5,0.,1.)).xy;}");
        shader(GLES20.GL_FRAGMENT_SHADER, "#extension GL_OES_EGL_image_external:require\nprecision mediump float;"
                + "varying vec2 t;uniform samplerExternalOES s;void main(){gl_FragColor=texture2D(s,t);}");
        GLES20.glLinkProgram(program);
        int[] n = new int[1];
        GLES20.glGenTextures(1, n, 0);
        name = n[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, name);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        texture = new SurfaceTexture(name);
        texture.setOnFrameAvailableListener(this::came, on);
        from = new Surface(texture);
    }

    private void shader(int kind, String text) {
        int s = GLES20.glCreateShader(kind);
        GLES20.glShaderSource(s, text);
        GLES20.glCompileShader(s);
        GLES20.glAttachShader(program, s);
    }
}
