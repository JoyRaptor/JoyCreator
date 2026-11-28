package com.fadcam.ui.faditor.compositor.emu;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.compositor.MeshStampGl;
import com.fadcam.ui.faditor.transform.mesh.MeshEngine;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * ANI-1 (Note 9, 11-28): during a live take a puppet collapsed on screen (head and body gone, legs a spike) though the
 * saved mesh, the solver and the engine are all sound on the host. This stamps that very puppet (the mesh, pins and keys
 * saved by the phone, numbers only) through the preview's own MeshStampGl onto a 640x360 frame and checks that what it
 * draws is as wide as the engine says the figure is.
 */
@RunWith(AndroidJUnit4.class)
public final class PuppetStampGlTest {

    private static final String TAG = "PuppetStampGl";
    private static final int W = 640, H = 360, IMG_W = 600, IMG_H = 900;
    /** The puppet of project "Untitled 11" (Note 9, 11-28): two pins (Neck, R.Knee dangle), the take's five keys. */
    private static final String MESH = "{\"k\":\"puppet\",\"tp\":[5.0,7.0,2.0,2.0,0.5,66.0,16.0,0.0,0.0,0.0,0.0,0.0,0.0,1.0,1.0,0.49876544,0.2713816,0.91358024,0.6875,0.42960718,0.18898438,0.5784711,0.18898438,0.6018713,0.21243027,0.6018713,0.225636,0.58771926,0.21618293,0.60504574,0.20460938,0.7809192,0.20460938,0.8182456,0.2295423,0.8182456,0.26642185,0.80504644,0.2840552,0.76701653,0.2992969,0.6185552,0.2992969,0.5896577,0.28642848,0.6018713,0.27827024,0.6018713,0.47334096,0.767396,0.5470512,0.89433753,0.63991964,0.91181284,0.6632656,0.91181284,0.6839227,0.92350876,0.70345396,0.92350876,0.7242306,0.9410526,0.7632931,0.9410526,0.8742656,0.9567095,0.8794947,0.9702924,0.8976406,0.9702924,0.9345202,0.9388139,0.95554686,0.90025723,0.95554686,0.8795478,0.9486303,0.86011696,0.9226719,0.86011696,0.7692023,0.8484211,0.74967104,0.8484211,0.7301398,0.8377255,0.7122791,0.83267945,0.68531424,0.71215355,0.59748787,0.5808352,0.53901017,0.59756804,0.53342164,0.5960234,0.53204596,0.5960234,0.84077024,0.5586969,0.8657031,0.5303581,0.8657031,0.4916959,0.8463343,0.4916959,0.52251107,0.48460466,0.535166,0.4876443,0.5420703,0.5126151,0.5253906,0.5083041,0.522511,0.5083041,0.8463343,0.46644944,0.8673025,0.40982455,0.84839064,0.40982455,0.522511,0.40818125,0.5236087,0.39812866,0.51521516,0.39812866,0.2782702,0.41113713,0.28695944,0.38804954,0.2992969,0.23165074,0.2992969,0.1817544,0.27152255,0.1817544,0.23478483,0.21789435,0.20460938,0.3936185,0.20460938,0.41084176,0.21323784,0.39812866,0.22172979,0.3981287,0.21001105,0.41871557,0.19625962,0.48409733,0.028941676,0.5440363,0.033390272,0.5712643,0.042484,0.6108054,0.06889621,0.63258404,0.10284031,0.63258404,0.14432041,0.5978673,0.18606195,0.5575553,0.2085012,0.48718917,0.2170471,0.42329457,0.19997527,0.39483243,0.18096344,0.36741593,0.13518001,0.36741593,0.112032965,0.38195506,0.07804216,0.4229949,0.046059914,0.47620755,0.03421179],\"h\":[0.0,0.0,0.0,0.0],\"keys\":[{\"t\":0,\"e\":\"LINEAR\",\"h\":[0.04262951,-0.006625831,0.0,0.0]},{\"t\":1320,\"e\":\"EASE_IN_OUT\",\"h\":[0.14748141,-0.022922724,0.0,0.0]},{\"t\":1387,\"e\":\"EASE_IN_OUT\",\"h\":[0.10924549,-0.016979795,0.0,0.0]},{\"t\":1453,\"e\":\"EASE_IN_OUT\",\"h\":[0.038235918,-0.0059429277,0.0,0.0]},{\"t\":1520,\"e\":\"EASE_IN_OUT\",\"h\":[0.0,0.0,0.0,0.0]}]}";

    private EGLDisplay display;
    private EGLContext context;
    private EGLSurface surface;

    @Before public void gl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        assertTrue("EGL init", EGL14.eglInitialize(display, version, 0, version, 1));
        int[] attrs = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE};
        EGLConfig[] configs = new EGLConfig[1];
        int[] n = new int[1];
        assertTrue("EGL config", EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, n, 0) && n[0] > 0);
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        surface = EGL14.eglCreatePbufferSurface(display, configs[0], new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        assertTrue("EGL current", EGL14.eglMakeCurrent(display, surface, surface, context));
    }

    @After public void release() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        EGL14.eglDestroySurface(display, surface);
        EGL14.eglDestroyContext(display, context);
        EGL14.eglTerminate(display);
    }

    /** The figure as a fully opaque gradient: wherever the mesh draws, the stamp is opaque. */
    private static Bitmap source() {
        Bitmap b = Bitmap.createBitmap(IMG_W, IMG_H, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < IMG_H; y++) for (int x = 0; x < IMG_W; x++)
            b.setPixel(x, y, 0xFF000000 | ((x * 255 / IMG_W) << 16) | ((y * 255 / IMG_H) << 8) | 0x80);
        return b;
    }

    /** Leftmost and rightmost opaque column of the stamp texture [tex]. */
    private static int[] opaqueColumns(int tex) {
        int[] f = new int[1];
        GLES20.glGenFramebuffers(1, f, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0);
        ByteBuffer buf = ByteBuffer.allocateDirect(W * H * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, W, H, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glDeleteFramebuffers(1, f, 0);
        int lo = W, hi = -1;
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            if ((buf.get((y * W + x) * 4 + 3) & 0xFF) > 128) { lo = Math.min(lo, x); hi = Math.max(hi, x); }
        }
        return new int[]{lo, hi};
    }

    @Test public void aTakesPuppetIsStampedAsWideAsItsMesh() {
        MeshWarpSpec spec = MeshWarpSpec.fromJson(JsonParser.parseString(MESH).getAsJsonObject());
        assertTrue("the saved puppet reads", spec != null && spec.hasWarp());
        Bitmap src = source();
        float hNorm = 1f, wNorm = (IMG_W / (float) IMG_H) / (W / (float) H);
        for (long t : new long[]{0L, 700L, 1320L}) {
            // What the engine says: the figure's left and right edge, as fractions of the picture.
            MeshEngine e = new MeshEngine();
            assertTrue("the engine solves t=" + t, e.update(spec, t));
            float[] p = e.buffers().positions;
            float x0 = 1e9f, x1 = -1e9f;
            for (int v = 0; v < e.buffers().vertexCount(); v++) { x0 = Math.min(x0, p[v * 2]); x1 = Math.max(x1, p[v * 2]); }
            float expected = (x1 - x0) * wNorm * W;
            MeshStampGl stamp = new MeshStampGl();
            stamp.configure(W, H);
            int tex = stamp.renderToStamp(src, spec, t, 0.5f, 0.5f, wNorm, hNorm, 0f, 0f, false, 0f,
                    1f, 1f, 0f, 0f, 1f, 1f, null, 1f, 1f);
            assertTrue("the stamp draws at t=" + t, tex != 0);
            int[] cols = opaqueColumns(tex);
            int got = cols[1] - cols[0] + 1;
            Log.i(TAG, "t=" + t + ": engine width " + expected + " px, stamped " + got + " px (" + cols[0] + ".." + cols[1] + ")");
            assertTrue("t=" + t + ": the stamped puppet is as wide as its mesh: " + got + " px drawn, " + expected + " px expected",
                    got >= 0.85f * expected && got <= 1.15f * expected + 4);
            stamp.release();
        }
    }
}
