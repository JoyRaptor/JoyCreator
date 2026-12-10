package com.fadcam.ui.faditor.export;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.util.Size;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.compositor.PipBend;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.transform.mesh.LatticeTopology;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * P010 stage 1, the export half on its real path: a BENT video PiP must reach the export as the
 * mesh stamp even while the process's main thread is busy.
 *
 * <p>Device bench 213 (12-10): the preview was bent, the export flat. The export ran
 * {@code BlendModeGlEffect -> GlPipFrameOverlay.getTextureId -> SurfaceFrameReader.updateTo}, and
 * the reader's "frame arrived" signal was delivered on the MAIN looper. ExportManager owns the
 * export process's main thread and kept it busy for ~400 ms around the first PiP frame, so the
 * reader's 250 ms latch timed out, it degraded, and the clip fell to the Canvas path, which has no
 * bend. {@link PipBendGlTest} never saw this: it drives the copy and the stamp directly.
 *
 * <p>This test calls {@link GlPipFrameOverlay#getTextureId}, the exporter's own call, on a real
 * H.264 file while the main looper is held, as ExportManager holds it. Before the fix it degrades
 * and returns 0; after it, it returns the bent stamp.
 */
@RunWith(AndroidJUnit4.class)
public final class PipBendExportLatchTest {

    private static final int W = 1280, H = 720;

    private Context context;
    private File film;
    private EGLDisplay display;
    private EGLContext eglContext;
    private EGLSurface surface;

    @Before public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        film = new File(context.getCacheDir(), "pip_bend_latch.mp4");
        // Encoded first: it sets up and tears down its own EGL on the default display.
        MotionFootageTransitionTest.film(film);
        assertTrue("the test film was written", film.length() > 0);

        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        assertTrue("EGL init", EGL14.eglInitialize(display, version, 0, version, 1));
        int[] attrs = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE};
        EGLConfig[] configs = new EGLConfig[1];
        int[] n = new int[1];
        assertTrue("EGL config", EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, n, 0) && n[0] > 0);
        eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        surface = EGL14.eglCreatePbufferSurface(display, configs[0],
                new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        assertTrue("EGL current", EGL14.eglMakeCurrent(display, surface, surface, eglContext));
    }

    @After public void tearDown() {
        if (display != null) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surface != null) EGL14.eglDestroySurface(display, surface);
            if (eglContext != null) EGL14.eglDestroyContext(display, eglContext);
            EGL14.eglTerminate(display);
        }
        if (film != null) //noinspection ResultOfMethodCallIgnored
            film.delete();
    }

    /** A 3x3 bend with its centre dot pulled right and down, a corner pulled in (PipBendGlTest's). */
    private static MeshWarpSpec bend() {
        MeshWarpSpec s = MeshWarpSpec.lattice(LatticeTopology.L2);
        float[] h = s.handles();
        h[4 * 2] = 0.12f;
        h[4 * 2 + 1] = 0.08f;
        h[0] = 0.08f;
        h[1] = 0.06f;
        assertTrue("the test bend is a warp", s.hasWarp());
        return s;
    }

    @Test public void aBentPipStillStampsWhileTheMainThreadIsBusy() throws Exception {
        Clip clip = new Clip(Uri.fromFile(film), 2_000L);
        clip.setLayerId("pip-lane");
        clip.setOverlayStartMs(0L);
        clip.setMesh(bend());
        assertTrue("the clip bends", PipBend.bends(clip));

        GlPipFrameOverlay overlay = new GlPipFrameOverlay(context, clip, 0L, 0L, 0L);
        overlay.configure(new Size(W, H));
        // Hold the main looper the way ExportManager holds the export process's main thread.
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch letGo = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> {
            held.countDown();
            try { letGo.await(10, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        });
        try {
            assertTrue("the main looper is held", held.await(5, TimeUnit.SECONDS));
            // Several frames, so the first latch and the steady state are both covered.
            for (long us = 0L; us <= 1_000_000L; us += 250_000L) {
                int tex = overlay.getTextureId(us);
                assertFalse("the PiP decoder degraded at " + us + " us while the main thread was busy"
                        + " (the export would draw this bent clip flat)", overlay.isDegraded());
                assertNotEquals("a texture at " + us + " us", 0, tex);
                assertTrue("the frame at " + us + " us is the bent mesh stamp, not the flat blit",
                        overlay.lastTextureYUp());
            }
        } finally {
            letGo.countDown();
            overlay.release();
        }
    }
}
