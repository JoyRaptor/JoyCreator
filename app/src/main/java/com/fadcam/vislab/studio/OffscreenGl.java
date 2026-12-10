package com.fadcam.vislab.studio;

import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * VisLab's own GL thread for Studio: an OpenGL ES 3 context, a framebuffer per size, and a
 * read-back into an Android {@link Bitmap}. Studio's preview draws Bitmaps and its export (Media3)
 * asks for a picture per frame ON MEDIA3'S GL THREAD with Media3's context current, so VisLab must
 * never touch that thread's GL state: it renders here and hands the picture over.
 *
 * <p>Two kinds (V2, tasks/VISLAB_REVIEW_V1_V5_20261101.md):</p>
 * <ul>
 *   <li>{@code new OffscreenGl()}: a context of its own. Pictures leave it only as Bitmaps
 *       ({@link #readInto}). The preview, and the export's fallback.</li>
 *   <li>{@code new OffscreenGl(media3Context)}: a context in Media3's share group, so a texture
 *       drawn here is sampled there directly, with no read-back and no upload. Sync objects are
 *       shared too: the hand-over is a pair of fences ({@link LookTextures}).</li>
 * </ul>
 *
 * <p>All GL work runs on {@link #handler()}. The output is premultiplied RGBA (VisLab blends ONE,
 * ONE_MINUS_SRC_ALPHA), which is what an ARGB_8888 Bitmap holds.</p>
 */
public final class OffscreenGl {

    private static final String TAG = "VisStudioGl";

    private final HandlerThread thread;
    private final Handler handler;
    @Nullable private final EGLContext share;
    private final CountDownLatch setUp = new CountDownLatch(1);
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surface = EGL14.EGL_NO_SURFACE;
    private volatile boolean ready;
    private int fbo, rbo, flipFbo, flipRbo, fbW, fbH;
    @Nullable private ByteBuffer pixels;
    /** Time spent in {@link #readInto}, nanoseconds: GPU wait (with the flip), read-back, into Bitmap. */
    long finishNs, readNs, flipNs, copyNs;

    public OffscreenGl() {
        this(null);
    }

    /** @param share a context to share textures and fences with (Media3's), or null for none */
    public OffscreenGl(@Nullable EGLContext share) {
        this.share = share;
        thread = new HandlerThread(share == null ? "vislab-studio-gl" : "vislab-studio-gl-shared");
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.post(this::setup);
    }

    @NonNull
    public Handler handler() {
        return handler;
    }

    /** The context is up (any thread; true only after {@link #setup} ran on the GL thread). */
    public boolean ready() {
        return ready;
    }

    /** Any thread but this one's: waits for set-up, then says whether the context is up. */
    boolean awaitReady(long ms) {
        try {
            setUp.await(ms, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return ready;
    }

    private void setup() {
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] v = new int[2];
            if (!EGL14.eglInitialize(display, v, 0, v, 1)) throw new IllegalStateException("eglInitialize");
            EGLConfig cfg = share != null ? sharedConfig() : null;
            if (cfg == null) cfg = config(EGL14.EGL_PBUFFER_BIT);
            if (cfg == null) cfg = config(0);
            if (cfg == null) throw new IllegalStateException("no ES3 config");
            context = EGL14.eglCreateContext(display, cfg, share != null ? share : EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
            if (context == null || context == EGL14.EGL_NO_CONTEXT) throw new IllegalStateException("no ES3 context");
            surface = EGL14.eglCreatePbufferSurface(display, cfg,
                    new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            if (surface == null) surface = EGL14.EGL_NO_SURFACE;
            // A config without pbuffers (Media3's may be one): surfaceless, which every ES 3 phone has.
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) throw new IllegalStateException("eglMakeCurrent");
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, share == null
                    ? "VisLab Studio GL setup failed: VisLab looks will not draw in Studio"
                    : "VisLab shared GL setup failed: the export reads looks back instead", e);
        } finally {
            setUp.countDown();
        }
    }

    @Nullable
    private EGLConfig config(int surfaceBit) {
        int[] attr = {
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, surfaceBit,
                EGL14.EGL_NONE
        };
        EGLConfig[] cfg = new EGLConfig[1];
        int[] num = new int[1];
        if (!EGL14.eglChooseConfig(display, attr, 0, cfg, 0, 1, num, 0) || num[0] == 0) return null;
        return cfg[0];
    }

    /** The config the shared context was made with, when it can carry ES 3 (sharing is surest then). */
    @Nullable
    private EGLConfig sharedConfig() {
        int[] id = new int[1];
        if (!EGL14.eglQueryContext(display, share, EGL14.EGL_CONFIG_ID, id, 0)) return null;
        EGLConfig[] cfg = new EGLConfig[1];
        int[] num = new int[1];
        if (!EGL14.eglChooseConfig(display, new int[]{EGL14.EGL_CONFIG_ID, id[0], EGL14.EGL_NONE}, 0,
                cfg, 0, 1, num, 0) || num[0] == 0) return null;
        int[] type = new int[1];
        EGL14.eglGetConfigAttrib(display, cfg[0], EGL14.EGL_RENDERABLE_TYPE, type, 0);
        return (type[0] & EGLExt.EGL_OPENGL_ES3_BIT_KHR) != 0 ? cfg[0] : null;
    }

    /** Ends the thread and the context (shared objects live on in the share group's other contexts). */
    public void quit() {
        handler.post(() -> {
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
            }
            ready = false;
            thread.quitSafely();
        });
    }

    /** GL thread: a framebuffer of {@code w} x {@code h} (re-made on a size change). */
    public int framebuffer(int w, int h) {
        if (fbo != 0 && w == fbW && h == fbH) return fbo;
        if (fbo != 0) {
            GLES30.glDeleteFramebuffers(2, new int[]{fbo, flipFbo}, 0);
            GLES30.glDeleteRenderbuffers(2, new int[]{rbo, flipRbo}, 0);
        }
        int[] fb = renderTarget(w, h);
        fbo = fb[0];
        rbo = fb[1];
        int[] flip = renderTarget(w, h);
        flipFbo = flip[0];
        flipRbo = flip[1];
        fbW = w;
        fbH = h;
        pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        return fbo;
    }

    private static int[] renderTarget(int w, int h) {
        int[] id = new int[1];
        GLES30.glGenRenderbuffers(1, id, 0);
        int rb = id[0];
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, rb);
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_RGBA8, w, h);
        GLES30.glGenFramebuffers(1, id, 0);
        int fb = id[0];
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fb);
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_RENDERBUFFER, rb);
        return new int[]{fb, rb};
    }

    /**
     * GL thread: the framebuffer's picture, the right way up, into {@code out} (w x h ARGB_8888).
     * GL rows run bottom-up and a Bitmap's top-down: the GPU turns the picture over (a blit into a
     * second framebuffer) so the CPU copies it straight, with no row-by-row flip.
     */
    void readInto(@NonNull Bitmap out) {
        int w = fbW, h = fbH;
        ByteBuffer px = pixels;
        if (px == null || out.getWidth() != w || out.getHeight() != h) return;
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fbo);
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, flipFbo);
        GLES30.glBlitFramebuffer(0, 0, w, h, 0, h, w, 0, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, flipFbo);
        px.clear();
        long t0 = System.nanoTime();
        GLES30.glFinish();
        long t1 = System.nanoTime();
        GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px);
        long t2 = System.nanoTime();
        px.position(0);
        out.copyPixelsFromBuffer(px);
        long t3 = System.nanoTime();
        finishNs += t1 - t0;
        readNs += t2 - t1;
        copyNs += t3 - t2;
    }
}
