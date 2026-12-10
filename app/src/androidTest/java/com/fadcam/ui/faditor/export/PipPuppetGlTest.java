package com.fadcam.ui.faditor.export;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Surface;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.compositor.MeshStampGl;
import com.fadcam.ui.faditor.compositor.OesFrameCopy;
import com.fadcam.ui.faditor.compositor.PipBend;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.puppet.PuppetKeys;
import com.fadcam.ui.faditor.puppet.PuppetMeshBuilder;
import com.fadcam.ui.faditor.puppet.PuppetPin;
import com.fadcam.ui.faditor.puppet.PuppetRig;
import com.fadcam.ui.faditor.puppet.PuppetSubject;
import com.fadcam.ui.faditor.puppet.PuppetSubjects;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.transform.mesh.PuppetTopology;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * P010 stage 2 on a real Android GL stack: a PINNED picture-in-picture video.
 *
 * <p>The pin tool builds a puppet mesh for the video ({@link PuppetMeshBuilder#buildFrame}: the
 * frame's rectangle through the picture path's own triangulation and weights) and stores it in
 * the clip's mesh. Both renderers then draw it exactly as a stage-1 bend: the decoded frame out of
 * its OES texture ({@link OesFrameCopy}) into {@link MeshStampGl#renderTextureToStamp}. This test
 * feeds a real {@link SurfaceTexture} through that pair with a pinned pose, and with a pose that
 * is KEYED and read between two keys, and checks the pixels against the PICTURE path
 * ({@link MeshStampGl#renderToStamp}, the pins pictures ship with) on the same pixels.
 *
 * <p>Planted faults, each must be caught by the same comparison: the pins mirrored (pose
 * negated), the frame copied upside down, and the keyed video read on the wrong clock (the key
 * at 0 instead of between the keys).
 */
@RunWith(AndroidJUnit4.class)
public final class PipPuppetGlTest {

    private static final String TAG = "PipPuppetGl";
    private static final int W = 240, H = 160;
    private static final int PW = 96, PH = 64;
    private static final float CX = 0.45f, CY = 0.55f, ROT = 12f;
    private static final float WN = PW / (float) W, HN = PH / (float) H;

    private EGLDisplay display;
    private EGLContext context;
    private EGLSurface surface;
    private int readFbo;
    private int oesTex;
    private SurfaceTexture surfaceTexture;
    private Surface producer;
    private HandlerThread frames;
    private final float[] texMatrix = new float[16];
    private Bitmap picture;

    @Before public void gl() throws Exception {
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
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        surface = EGL14.eglCreatePbufferSurface(display, configs[0],
                new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        assertTrue("EGL current", EGL14.eglMakeCurrent(display, surface, surface, context));
        int[] f = new int[1];
        GLES20.glGenFramebuffers(1, f, 0);
        readFbo = f[0];

        picture = testPicture();
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        oesTex = t[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        surfaceTexture = new SurfaceTexture(oesTex);
        surfaceTexture.setDefaultBufferSize(PW, PH);
        frames = new HandlerThread("pip-puppet-frames");
        frames.start();
        CountDownLatch arrived = new CountDownLatch(1);
        surfaceTexture.setOnFrameAvailableListener(st -> arrived.countDown(), new Handler(frames.getLooper()));
        producer = new Surface(surfaceTexture);
        Canvas c = producer.lockCanvas(null);
        c.drawBitmap(picture, 0f, 0f, null);
        producer.unlockCanvasAndPost(c);
        assertTrue("a frame reached the SurfaceTexture", arrived.await(5, TimeUnit.SECONDS));
        surfaceTexture.updateTexImage();
        surfaceTexture.getTransformMatrix(texMatrix);
    }

    @After public void release() {
        if (producer != null) producer.release();
        if (surfaceTexture != null) surfaceTexture.release();
        if (frames != null) frames.quitSafely();
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        EGL14.eglDestroySurface(display, surface);
        EGL14.eglDestroyContext(display, context);
        EGL14.eglTerminate(display);
    }

    /** Top half red with a white bar at its left; bottom half green on the left, blue on the right. */
    private static Bitmap testPicture() {
        Bitmap b = Bitmap.createBitmap(PW, PH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setColor(Color.RED);
        c.drawRect(0, 0, PW, PH / 2f, p);
        p.setColor(Color.WHITE);
        c.drawRect(4, 4, PW / 3f, 14, p);
        p.setColor(Color.GREEN);
        c.drawRect(0, PH / 2f, PW / 2f, PH, p);
        p.setColor(Color.BLUE);
        c.drawRect(PW / 2f, PH / 2f, PW, PH, p);
        return b;
    }

    /** Three pins: an anchor at the left, two free pins the test drags. */
    private static PuppetRig rig() {
        PuppetRig r = new PuppetRig();
        r.addPin(PuppetPin.Type.PIN, 0.18f, 0.5f);
        r.addPin(PuppetPin.Type.FREE, 0.55f, 0.25f);
        r.addPin(PuppetPin.Type.FREE, 0.85f, 0.6f);
        return r;
    }

    /** The frame's puppet with pin 1 and pin 2 dragged by {@code k} times a fixed offset. */
    private static MeshWarpSpec pinned(float k) {
        MeshWarpSpec s = PuppetMeshBuilder.buildFrame(rig());
        assertNotNull("a frame puppet is built", s);
        assertTrue("it is a pin puppet", s.topology() instanceof PuppetTopology);
        float[] h = s.handles();
        h[2] = -0.06f * k; h[3] = 0.10f * k;     // pin 1 down and left
        h[4] = 0.12f * k;  h[5] = -0.09f * k;    // pin 2 up and right
        assertTrue("the dragged pins are a warp", s.hasWarp());
        return s;
    }

    private int[] read(int stampTex, String name) {
        assertNotEquals(name + " drew a stamp", 0, stampTex);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, readFbo);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, stampTex, 0);
        assertEquals("read framebuffer complete", GLES20.GL_FRAMEBUFFER_COMPLETE,
                GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER));
        ByteBuffer buf = ByteBuffer.allocateDirect(W * H * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, W, H, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf);
        assertEquals("no GL error reading " + name, GLES20.GL_NO_ERROR, GLES20.glGetError());
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        int[] px = new int[W * H * 4];
        for (int i = 0; i < px.length; i++) px[i] = buf.get(i) & 0xFF;
        return px;
    }

    private static int countDiff(int[] a, int[] b, int over) {
        int n = 0;
        for (int i = 0; i < a.length; i += 4) {
            int d = 0;
            for (int k = 0; k < 4; k++) d = Math.max(d, Math.abs(a[i + k] - b[i + k]));
            if (d > over) n++;
        }
        return n;
    }

    private static int covered(int[] a) {
        int n = 0;
        for (int i = 3; i < a.length; i += 4) if (a[i] > 128) n++;
        return n;
    }

    private int[] pictureStamp(MeshStampGl stamp, MeshWarpSpec spec, long localMs, String name) {
        stamp.configure(W, H);
        return read(stamp.renderToStamp(picture, spec, localMs, CX, CY, WN, HN,
                0f, 0f, false, ROT, 1f, 1f, 0f, 0f, 1f, 1f, null, 1f, 1f), name);
    }

    /** The video path: frame copy + texture stamp, as both renderers run it. */
    private int[] videoStamp(OesFrameCopy copy, MeshStampGl stamp, float[] matrix, MeshWarpSpec spec,
                             long localMs, String name) {
        int[] size = OesFrameCopy.sizeFor(WN, HN, W, H);
        int frameTex = copy.copy(oesTex, matrix, size[0], size[1]);
        assertNotEquals(name + ": the frame copy ran", 0, frameTex);
        stamp.configure(W, H);
        return read(stamp.renderTextureToStamp(frameTex, spec, localMs, CX, CY, WN, HN, ROT,
                1f, 1f, 1f), name);
    }

    @Test public void aPinnedVideoFrameMatchesTheSamePinnedPicture() {
        OesFrameCopy copy = new OesFrameCopy();
        MeshStampGl videoStamp = new MeshStampGl();
        MeshStampGl pictureStamp = new MeshStampGl();
        try {
            MeshWarpSpec spec = pinned(1f);
            int[] pic = pictureStamp(pictureStamp, spec.copy(), 0L, "pinned picture");
            int[] vid = videoStamp(copy, videoStamp, texMatrix, spec.copy(), 0L, "pinned video");
            int area = covered(pic);
            int off = countDiff(pic, vid, 64);
            Log.i(TAG, "covered " + area + " px; pinned video vs pinned picture differ by >64 at "
                    + off + " px");
            assertTrue("the pinned picture covers its box (" + area + " px)", area > PW * PH / 2);
            // The same allowance stage 1 used for the bend (PipBendGlTest).
            assertTrue("the pinned video matches the pinned picture: " + off + " of " + area
                    + " pixels differ by more than 64", off <= area / 20);

            // FIRST-FAIL 1: the pins mirrored (the pose negated) is caught.
            int[] mirrored = videoStamp(copy, videoStamp, texMatrix, pinned(-1f), 0L, "mirrored pins");
            int caughtMirror = countDiff(pic, mirrored, 48);
            Log.i(TAG, "planted mirrored pins differ at " + caughtMirror + " px");
            assertTrue("the comparison catches pins posed the wrong way (" + caughtMirror + " px)",
                    caughtMirror > area / 20);

            // FIRST-FAIL 2: an upside-down frame copy is caught.
            float[] flipV = {1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f};
            float[] faulty = new float[16];
            Matrix.multiplyMM(faulty, 0, texMatrix, 0, flipV, 0);
            int[] upsideDown = videoStamp(copy, videoStamp, faulty, spec.copy(), 0L, "upside-down copy");
            int caughtFlip = countDiff(pic, upsideDown, 48);
            Log.i(TAG, "planted upside-down copy differs at " + caughtFlip + " px");
            assertTrue("the comparison catches an upside-down frame copy (" + caughtFlip + " px)",
                    caughtFlip > area / 5);
        } finally {
            copy.release();
            videoStamp.release();
            pictureStamp.release();
        }
    }

    /**
     * Pins on pictures KEYFRAME (a take, or a key at the playhead), so pins on video must too:
     * a pose keyed at 0 ms (rest) and at 1000 ms (dragged), read at 500 ms, through the video
     * path against the picture path at the same instant.
     */
    @Test public void aKeyedPinnedVideoMatchesTheKeyedPictureBetweenKeys() {
        OesFrameCopy copy = new OesFrameCopy();
        MeshStampGl videoStamp = new MeshStampGl();
        MeshStampGl pictureStamp = new MeshStampGl();
        try {
            MeshWarpSpec spec = PuppetMeshBuilder.buildFrame(rig());
            assertNotNull(spec);
            int[] comps = {2, 3, 4, 5};
            assertTrue(PuppetKeys.writeOffsets(spec, comps, new float[]{0f, 0f, 0f, 0f}, 0L, true));
            assertTrue(PuppetKeys.writeOffsets(spec, comps,
                    new float[]{-0.08f, 0.14f, 0.16f, -0.12f}, 1000L, true));
            assertTrue("a keyed rig is a warp", spec.hasWarp());

            int[] pic = pictureStamp(pictureStamp, spec.copy(), 500L, "keyed picture at 500");
            int[] vid = videoStamp(copy, videoStamp, texMatrix, spec.copy(), 500L, "keyed video at 500");
            int area = covered(pic);
            int off = countDiff(pic, vid, 64);
            Log.i(TAG, "keyed: video vs picture at 500 ms differ by >64 at " + off + " of " + area);
            assertTrue("the keyed pinned video matches the keyed picture between keys: " + off
                    + " of " + area, off <= area / 20);

            // It really moves between keys: the same video at the end key differs.
            int[] end = videoStamp(copy, videoStamp, texMatrix, spec.copy(), 1000L, "keyed video at 1000");
            int moved = countDiff(vid, end, 48);
            Log.i(TAG, "keyed: 500 vs 1000 ms differ at " + moved + " px");
            assertTrue("the pose moves between the keys (" + moved + " px)", moved > area / 20);

            // FIRST-FAIL 3: the video read on the wrong clock (timeline time instead of clip-local:
            // 999 ms for a clip-local 500) is caught.
            int[] wrongClock = videoStamp(copy, videoStamp, texMatrix, spec.copy(), 999L,
                    "keyed video on the wrong clock");
            int caught = countDiff(pic, wrongClock, 48);
            Log.i(TAG, "planted wrong clock differs at " + caught + " px");
            assertTrue("the comparison catches a pose read at the wrong time (" + caught + " px)",
                    caught > area / 20);
        } finally {
            copy.release();
            videoStamp.release();
            pictureStamp.release();
        }
    }

    @Test public void pinsOnAVideoClipFollowTheStageOneRules() {
        Clip clip = new Clip(Uri.parse("file:///nowhere/pip.mp4"), 4_000L);
        clip.setLayerId("pip-lane");
        clip.setOverlayStartMs(2_000L);
        PuppetSubject pins = PuppetSubjects.of(clip);
        assertTrue("a video PiP is a video frame to the pin tool", pins.isVideoFrame());
        assertEquals("pins key on clip-local time", 500L, pins.meshLocalTime(2_500L));
        assertEquals("before the clip the clock holds at 0", 0L, pins.meshLocalTime(1_000L));
        assertEquals(2_000L, pins.getStartMs());

        PuppetRig r = rig();
        pins.setPuppet(r);
        pins.setMesh(pinned(1f));
        assertTrue("the clip's mesh is a pin puppet", PipBend.meshIsPuppet(clip));
        assertTrue("a pinned video PiP draws bent (both renderers' gate)", PipBend.bends(clip));
        assertNotNull("renderers get a private copy of the pins' mesh", PipBend.frameSpec(clip));

        // A copy of the clip carries the rig, deep.
        Clip twin = new Clip(clip);
        assertNotNull("a copied clip keeps its pins", twin.getPuppet());
        assertEquals(r.pinCount(), twin.getPuppet().pinCount());
        twin.getPuppet().pin(0).restX = 0.9f;
        assertEquals("the copy's rig is its own", 0.18f, clip.getPuppet().pin(0).restX, 1e-6f);

        // The KEY/MATTE rule from stage 1 holds for pins.
        com.fadcam.ui.faditor.model.CompositingSpec cs = new com.fadcam.ui.faditor.model.CompositingSpec();
        cs.keyEnabled = true;
        clip.setCompositing(cs);
        assertFalse("a keyed PiP takes no pins", PipBend.canBend(clip));
        assertFalse("and draws without them", PipBend.bends(clip));
        assertNull(PipBend.frameSpec(clip));
        cs.keyEnabled = false;
        cs.mattePeerId = "matte-source";
        clip.setCompositing(cs);
        assertFalse("a matted PiP takes no pins", PipBend.canBend(clip));
        cs.mattePeerId = null;
        clip.setCompositing(cs);
        assertTrue("the stored pins come back when both are off", PipBend.bends(clip));
    }
}
