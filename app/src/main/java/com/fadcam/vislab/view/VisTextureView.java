package com.fadcam.vislab.view;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Choreographer;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.audio.Features;
import com.fadcam.vislab.gl.VisRenderer;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.ui.lobby.hero.HeroClipRing;
import com.fadcam.ui.lobby.hero.HeroPrefs;

import java.util.function.Consumer;

/**
 * A live VisLab picture: its own GL thread, an OpenGL ES 3 context, paced by the display
 * (Choreographer), drawing whatever {@link FeatureSource} hears. See-through by default, so it
 * can float over other apps or sit over video. Keeps itself smooth: when frames run long it
 * lowers the resolution, and raises it again when there is room.
 *
 * <p>The resolution is lowered by asking for a smaller window buffer, not by drawing small and
 * stretching: Android scales the buffer up as it puts the view on screen, so EVERY pass,
 * the full-screen finish included, gets cheaper. (Measured on the Note 9, 2026-10-17: the finish
 * pass at full 1080x2220 cost 22 ms a frame while the scaler only shrank the passes before it,
 * so every look sat at the lowest scale and still ran at 30 fps.)</p>
 */
public class VisTextureView extends TextureView implements TextureView.SurfaceTextureListener {

    private static final String TAG = "VisTextureView";

    /** Supplies sound each frame, on the GL thread. */
    public interface FeatureSource {
        @NonNull Features next(double dtSec);
    }

    /** Optional: told about frame cost about once a second (for a stats readout). */
    public interface StatsListener {
        void onStats(int fps, float scale, @Nullable String error);
    }

    private HandlerThread thread;
    private volatile Handler handler;
    private volatile FeatureSource source;
    private volatile VisScene scene;
    private volatile boolean paused;
    private volatile boolean autoQuality = true;
    private volatile StatsListener stats;
    private final VisRenderer renderer;

    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surface = EGL14.EGL_NO_SURFACE;
    /** The context's config; recordable when {@link #recordable} (an encoder's surface can use it). */
    @Nullable private EGLConfig config;
    private boolean recordable;
    /** HERO-1: keep the last seconds of the picture for the lobby hero (the room asks; the overlay never does). */
    private volatile boolean heroWanted;
    @Nullable private HeroClipRing heroRing;   // GL thread only
    private boolean heroHot;                   // GL thread: the phone runs hot, no recording
    private int surfW, surfH;
    @Nullable private SurfaceTexture texture;
    /** Share of the view size the window buffer is asked to be (the auto-quality knob). */
    private volatile float scale = 1f;
    private int bufW, bufH;
    /** After a scale proves too slow, stay below it for a while: no sharpen-blur pumping. */
    private float ceiling = 1f;
    private long ceilingUntilNs;
    private int ceilingStrikes;
    private final int[] eglWH = new int[1];
    private boolean running;
    private long lastFrameNs;
    private double clock;
    private int frames, slow, fast;
    private long statsStartNs;
    private final Features silence = new Features();
    /**
     * Paused: the picture holds still and costs nothing (audit 10-18 V3: it kept rendering every
     * vsync, analysing sound, and echo looks brightened because their trails were re-lit each
     * frame). One frame is drawn on pausing, then only when the look is edited, the size changes or
     * {@link #requestRedraw()} asks.
     */
    private boolean framePosted, wasPaused;   // GL thread only
    private final Runnable wakeFrame = this::scheduleFrame;
    private final Runnable sceneEdited = () -> { if (paused) requestRedraw(); };
    private final Features held = new Features();
    private final HeatGuard heat;
    /** While the phone runs hot: a quarter of the pixels, so it cools without slowing down. */
    private static final float HOT_SCALE = 0.5f;

    public VisTextureView(@NonNull Context context) {
        this(context, null);
    }

    public VisTextureView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        renderer = VisLab.get(context).newRenderer();
        heat = new HeatGuard(context);
        renderer.setWords(com.fadcam.vislab.words.WordFeed.withDemo(context));   // until a transcript gives words
        // A Words layer's own words, and any layer's words in its own font.
        renderer.setWordsMaker(font -> new com.fadcam.vislab.words.WordFeed(context,
                com.fadcam.vislab.words.VisFonts.typeface(context, font)));
        renderer.setProfiling((context.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0);
        setOpaque(false);
        setSurfaceTextureListener(this);
    }

    @NonNull
    public VisRenderer renderer() {
        return renderer;
    }

    public void setScene(@Nullable VisScene s) {
        if (scene != null) scene.removeEditListener(sceneEdited);
        scene = s;
        renderer.setScene(s);
        if (s != null && handler != null) s.addEditListener(sceneEdited);
        requestRedraw();
        ceilingUntilNs = 0;   // a new look may be lighter: let it climb
        ceilingStrikes = 0;
    }

    @Nullable
    public VisScene scene() {
        return scene;
    }

    public void setFeatureSource(@Nullable FeatureSource src) {
        source = src;
    }

    public void setPaused(boolean p) {
        paused = p;
        requestRedraw();
    }

    /** Draw once more while paused (a change the scene's edit count does not show: brand colours). */
    public void requestRedraw() {
        Handler h = handler;
        if (h != null) {
            h.removeCallbacks(wakeFrame);
            h.post(wakeFrame);
        }
    }

    public boolean isPaused() {
        return paused;
    }

    public void setAutoQuality(boolean on) {
        autoQuality = on;
        if (!on) scale = 1f;
    }

    public void setStatsListener(@Nullable StatsListener l) {
        stats = l;
    }

    /**
     * HERO-1: keep (or stop keeping) the last few seconds of this picture for the lobby hero. The room turns it on while
     * it is in front; it costs one GPU copy a frame at the lobby card's size, into the hardware encoder, and nothing
     * while the phone runs hot.
     */
    public void recordHero(boolean on) {
        heroWanted = on;
    }

    /**
     * HERO-1: hand over what was kept (null when there is not a second of it, or recording was not possible) and stop
     * recording, which frees the encoder. {@code done} runs on the GL thread: write the file on another.
     */
    public void takeHeroClip(@NonNull Consumer<HeroClipRing.Snapshot> done) {
        heroWanted = false;
        Handler h = handler;
        if (h == null) { done.accept(null); return; }
        h.post(() -> {
            HeroClipRing r = heroRing;
            heroRing = null;
            HeroClipRing.Snapshot snap = null;
            if (r != null) {
                try {
                    snap = r.snapshot();
                } catch (RuntimeException e) {
                    Log.w(TAG, "hero clip not kept", e);
                }
                r.release(display);
            }
            done.accept(snap);
        });
    }

    /** GL thread, the frame drawn and not yet shown: copy it into the hero clip when one is wanted. */
    private void heroFrame(boolean hold, int w, int h, long nowNs) {
        HeroClipRing r = heroRing;
        if (!heroWanted || !recordable || heroHot || config == null) {
            if (r != null) {
                r.release(display);
                heroRing = null;
            }
            return;
        }
        if (hold) {
            if (r != null) r.gap();
            return;
        }
        if (r == null) {
            int[] size = HeroPrefs.clipSize(getContext());
            r = heroRing = new HeroClipRing(size[0], size[1], HeroPrefs.FPS, 3.0);
        }
        if (!r.broken()) r.frame(display, config, context, surface, w, h, nowNs);
    }

    // ------------------------------------------------------------------ surface

    @Override
    public void onSurfaceTextureAvailable(@NonNull SurfaceTexture st, int width, int height) {
        surfW = width;
        surfH = height;
        texture = st;
        bufW = bufH = 0;
        renderer.setRenderScale(1f);   // the buffer size carries the scale here
        thread = new HandlerThread("vislab-gl");
        thread.start();
        handler = new Handler(thread.getLooper());
        if (scene != null) scene.addEditListener(sceneEdited);
        handler.post(() -> {
            if (!setupEgl(st)) return;
            running = true;
            lastFrameNs = 0;
            scheduleFrame();
        });
    }

    @Override
    public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture st, int width, int height) {
        surfW = width;
        surfH = height;
        bufW = bufH = 0;   // TextureView reset the buffer to the view size: ask again
        requestRedraw();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture st) {
        HandlerThread t = thread;
        Handler h = handler;
        thread = null;
        handler = null;
        if (scene != null) scene.removeEditListener(sceneEdited);
        texture = null;
        if (h != null) {
            final Object done = new Object();
            final boolean[] finished = {false};
            h.post(() -> {
                running = false;
                framePosted = false;
                h.removeCallbacks(wakeFrame);
                Choreographer.getInstance().removeFrameCallback(frameCallback);
                teardownEgl();
                synchronized (done) {
                    finished[0] = true;
                    done.notifyAll();
                }
            });
            // Wait briefly so the context dies before the surface does (avoids a driver warning
            // flood on some phones). Never hang the UI thread for long.
            synchronized (done) {
                long until = System.currentTimeMillis() + 500;
                while (!finished[0] && System.currentTimeMillis() < until) {
                    try {
                        done.wait(50);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        if (t != null) t.quitSafely();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(@NonNull SurfaceTexture st) {
    }

    // ------------------------------------------------------------------ frames

    private void scheduleFrame() {
        if (running && !framePosted) {
            framePosted = true;
            Choreographer.getInstance().postFrameCallback(frameCallback);
        }
    }

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            framePosted = false;
            if (!running) return;
            drawFrame(frameTimeNanos);
            if (!paused) scheduleFrame();
        }
    };

    private void drawFrame(long nowNs) {
        boolean hold = paused;
        if (wasPaused && !hold) lastFrameNs = 0;
        wasPaused = hold;
        double dt = lastFrameNs == 0 ? 1.0 / 60 : (nowNs - lastFrameNs) / 1e9;
        lastFrameNs = nowNs;
        dt = Math.max(0, Math.min(0.1, dt));
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return;
        applyBufferSize();
        FeatureSource src = source;
        Features f;
        if (hold) {
            f = held;   // the sound as it was when paused: no analysis while paused
        } else {
            f = src != null ? src.next(dt) : silence;
            f.copyTo(held);
            clock += dt;
        }
        try {
            // The buffer we draw into may still be the old size for a frame after a change.
            EGL14.eglQuerySurface(display, surface, EGL14.EGL_WIDTH, eglWH, 0);
            int w = eglWH[0];
            EGL14.eglQuerySurface(display, surface, EGL14.EGL_HEIGHT, eglWH, 0);
            int h = eglWH[0];
            renderer.render(f, clock, hold ? 0 : dt, 0, w > 0 ? w : surfW, h > 0 ? h : surfH);
            heroFrame(hold, w > 0 ? w : surfW, h > 0 ? h : surfH, nowNs);
        } catch (RuntimeException e) {
            Log.w(TAG, "frame failed", e);
        }
        EGL14.eglSwapBuffers(display, surface);
        if (!hold) keepSmooth(dt, nowNs);
    }

    /** Ask for a window buffer of view size x scale; Android stretches it to the view. */
    private void applyBufferSize() {
        SurfaceTexture st = texture;
        if (st == null || surfW <= 0 || surfH <= 0) return;
        int w = Math.max(16, Math.round(surfW * scale));
        int h = Math.max(16, Math.round(surfH * scale));
        if (w == bufW && h == bufH) return;
        st.setDefaultBufferSize(w, h);
        bufW = w;
        bufH = h;
    }

    private final double[] frameTimes = new double[240];

    private void keepSmooth(double dt, long nowNs) {
        if (frames < frameTimes.length) frameTimes[frames] = dt;
        frames++;
        if (statsStartNs == 0) statsStartNs = nowNs;
        if (nowNs - statsStartNs < 1_000_000_000L) return;
        if (autoQuality && frames > 3) {
            // Judge the slower quarter of frames (75th percentile): one stall (an app switch, a
            // screenshot) changes nothing, but a look that drops every third frame (45 fps on a
            // 60 Hz screen, a visible stutter) is caught, not just one slow on every frame.
            // The pixel cost goes with scale squared, hence the square root.
            int n = Math.min(frames, frameTimes.length);
            double[] sorted = java.util.Arrays.copyOf(frameTimes, n);
            java.util.Arrays.sort(sorted);
            double median = sorted[(n * 3) / 4];
            float s = scale;
            if (median > 1.0 / 48 && s > 0.4f) {
                float want = (float) (s * Math.sqrt((1.0 / 56) / median));
                scale = Math.max(0.4f, Math.max(s - 0.25f, Math.min(s - 0.05f, want)));
                // Remember what failed; each repeat failure holds off longer (10, 20, 40 s...).
                ceiling = s - 0.05f;
                ceilingStrikes = Math.min(ceilingStrikes + 1, 5);
                ceilingUntilNs = nowNs + (10_000_000_000L << (ceilingStrikes - 1));
            } else if (median < 1.0 / 58 && s < 1f) {
                float cap = nowNs < ceilingUntilNs ? ceiling : 1f;
                if (s + 0.05f <= cap + 1e-4f) scale = Math.min(1f, s + 0.05f);
            }
        }
        // The phone says it is hot: ease off whatever the frame times say (see HeatGuard).
        heroHot = heat.check();
        if (heroHot && scale > HOT_SCALE) scale = HOT_SCALE;
        Log.i(TAG, "fps " + frames + " scale " + Math.round(scale * 100) + "% heat " + heat.status() + " cpu "
                + String.format(java.util.Locale.ROOT, "%.1f", renderer.lastFrameMs()) + "ms " + bufW + "x" + bufH
                + " " + renderer.gpuReport()
                + (renderer.lastError() != null ? " error: " + renderer.lastError() : ""));
        StatsListener l = stats;
        if (l != null) {
            final int fps = frames;
            final float sc = scale;
            final String err = renderer.lastError();
            post(() -> l.onStats(fps, sc, err));
        }
        frames = slow = fast = 0;
        statsStartNs = nowNs;
    }

    // ------------------------------------------------------------------ EGL

    private boolean setupEgl(@NonNull SurfaceTexture st) {
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] v = new int[2];
            if (!EGL14.eglInitialize(display, v, 0, v, 1)) throw new IllegalStateException("eglInitialize");
            // HERO-1: a recordable config when the phone has one, so the lobby's clip can be copied into the encoder
            int[] rec = {
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    HeroClipRing.EGL_RECORDABLE_ANDROID, 1,
                    EGL14.EGL_NONE
            };
            int[] attr = {
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_NONE
            };
            EGLConfig[] cfg = new EGLConfig[1];
            int[] num = new int[1];
            recordable = EGL14.eglChooseConfig(display, rec, 0, cfg, 0, 1, num, 0) && num[0] > 0;
            if (!recordable && (!EGL14.eglChooseConfig(display, attr, 0, cfg, 0, 1, num, 0) || num[0] == 0)) {
                throw new IllegalStateException("no ES3 RGBA8888 config");
            }
            config = cfg[0];
            context = EGL14.eglCreateContext(display, cfg[0], EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
            if (context == EGL14.EGL_NO_CONTEXT) throw new IllegalStateException("no ES3 context");
            surface = EGL14.eglCreateWindowSurface(display, cfg[0], st, new int[]{EGL14.EGL_NONE}, 0);
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) throw new IllegalStateException("eglMakeCurrent");
            renderer.init();
            GLES30.glClearColor(0, 0, 0, 0);
            return true;
        } catch (RuntimeException e) {
            Log.e(TAG, "VisLab GL setup failed", e);
            teardownEgl();
            return false;
        }
    }

    private void teardownEgl() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            if (heroRing != null) {
                heroRing.release(display);
                heroRing = null;
            }
            if (context != EGL14.EGL_NO_CONTEXT
                    && EGL14.eglMakeCurrent(display, surface, surface, context)) {
                renderer.release();
            } else {
                renderer.contextLost();
            }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
            // No eglTerminate: the default display is shared with every other GL user in the app.
        }
        display = EGL14.EGL_NO_DISPLAY;
        context = EGL14.EGL_NO_CONTEXT;
        surface = EGL14.EGL_NO_SURFACE;
    }
}
