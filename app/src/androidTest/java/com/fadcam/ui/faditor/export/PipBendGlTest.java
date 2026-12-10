package com.fadcam.ui.faditor.export;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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

import androidx.media3.common.util.GlProgram;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.compositor.MeshStampGl;
import com.fadcam.ui.faditor.compositor.OesFrameCopy;
import com.fadcam.ui.faditor.compositor.PipBend;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PipPlacement;
import com.fadcam.ui.faditor.transform.mesh.LatticeTopology;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * P010 stage 1 on a real Android GL stack: a BENT picture-in-picture video.
 *
 * <p>Preview ({@code FxPreviewTextureView.drawLiveMeshStamp}) and export
 * ({@code GlPipFrameOverlay.drawBent}) both take the decoded frame out of its OES texture with
 * {@link OesFrameCopy} and stamp it with {@link MeshStampGl#renderTextureToStamp}. This test feeds a
 * real {@link SurfaceTexture} (a Surface drawn with a known picture, as a decoder fills one) through
 * that pair and checks the result against the PICTURE path ({@link MeshStampGl#renderToStamp} with
 * the same pixels as a Bitmap), which is the bend pictures already ship with, device-proved. If
 * the frame copy were upside down or mirrored, the bent video would not match the bent picture.
 *
 * <p>First-fail: the same comparison is run on a copy fed an upside-down sampling matrix (the
 * fault an orientation slip in the copy would make); it must be caught.
 */
@RunWith(AndroidJUnit4.class)
public final class PipBendGlTest {

    private static final String TAG = "PipBendGl";
    /** The frame the stamp is drawn into. */
    private static final int W = 240, H = 160;
    /** The PiP's own picture: drawn at exactly its pixel size, so neither path resamples much. */
    private static final int PW = 96, PH = 64;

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
        // A real SurfaceTexture, filled through a Surface the way a decoder fills one.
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
        frames = new HandlerThread("pip-bend-frames");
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

    /** A 3x3 bend with its centre dot pulled right and down, a corner pulled in. */
    private static MeshWarpSpec bend(float du, float dv) {
        MeshWarpSpec s = MeshWarpSpec.lattice(LatticeTopology.L2);
        float[] h = s.handles();
        h[4 * 2] = du;          // centre dot
        h[4 * 2 + 1] = dv;
        h[0] = 0.08f;           // top-left corner, inward
        h[1] = 0.06f;
        assertTrue("the test bend is a warp", s.hasWarp());
        return s;
    }

    private static final float CX = 0.45f, CY = 0.55f, ROT = 12f;
    private static final float WN = PW / (float) W, HN = PH / (float) H;

    /** Pixels of a stamp texture (W x H RGBA). */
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

    /** Pixels where either picture is drawn and the two differ by more than {@code over}. */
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

    /** The video path: frame copy + texture stamp, as both renderers run it. */
    private int[] videoStamp(OesFrameCopy copy, MeshStampGl stamp, float[] matrix, MeshWarpSpec spec,
                             String name) {
        int[] size = OesFrameCopy.sizeFor(WN, HN, W, H);
        int frameTex = copy.copy(oesTex, matrix, size[0], size[1]);
        assertNotEquals(name + ": the frame copy ran", 0, frameTex);
        stamp.configure(W, H);
        return read(stamp.renderTextureToStamp(frameTex, spec, 0L, CX, CY, WN, HN, ROT, 1f, 1f, 1f), name);
    }

    @Test public void aBentVideoFrameMatchesTheSameBentPicture() {
        OesFrameCopy copy = new OesFrameCopy();
        MeshStampGl videoStamp = new MeshStampGl();
        MeshStampGl pictureStamp = new MeshStampGl();
        try {
            assertEquals("the copy is the drawn size", PW, OesFrameCopy.sizeFor(WN, HN, W, H)[0]);
            assertEquals("the copy is the drawn size", PH, OesFrameCopy.sizeFor(WN, HN, W, H)[1]);
            MeshWarpSpec spec = bend(0.18f, 0.12f);

            pictureStamp.configure(W, H);
            int[] pic = read(pictureStamp.renderToStamp(picture, spec.copy(), 0L, CX, CY, WN, HN,
                    0f, 0f, false, ROT, 1f, 1f, 0f, 0f, 1f, 1f, null, 1f, 1f), "picture");
            int[] vid = videoStamp(copy, videoStamp, texMatrix, spec.copy(), "video");

            int area = covered(pic);
            int off = countDiff(pic, vid, 64);
            Log.i(TAG, "covered " + area + " px; video vs picture differ by >64 at " + off + " px");
            assertTrue("the bent picture covers its box (" + area + " px)", area > PW * PH / 2);
            assertTrue("the bent video matches the bent picture: " + off + " of " + area
                    + " pixels differ by more than 64", off <= area / 20);

            // It really bends: a different bend moves the picture.
            int[] other = videoStamp(copy, videoStamp, texMatrix, bend(-0.18f, -0.12f), "other bend");
            int moved = countDiff(vid, other, 48);
            Log.i(TAG, "two bends differ at " + moved + " px");
            assertTrue("a different bend draws a different picture (" + moved + " px)", moved > area / 20);

            // FIRST-FAIL: an upside-down copy (the fault an orientation slip makes) is caught.
            float[] flipV = {1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f};
            float[] faulty = new float[16];
            Matrix.multiplyMM(faulty, 0, texMatrix, 0, flipV, 0);
            int[] upsideDown = videoStamp(copy, videoStamp, faulty, spec.copy(), "upside-down copy");
            int caught = countDiff(pic, upsideDown, 48);
            Log.i(TAG, "planted upside-down copy differs at " + caught + " px");
            assertTrue("the comparison catches an upside-down frame copy (" + caught + " px)",
                    caught > area / 5);
        } finally {
            copy.release();
            videoStamp.release();
            pictureStamp.release();
        }
    }

    @Test public void theBentCompositeCompilesAndOnlyBentClipsGetIt() throws Exception {
        Clip clip = new Clip(Uri.parse("file:///nowhere/pip.mp4"), 4_000L);
        clip.setLayerId("pip-lane");
        assertFalse("an unbent PiP keeps the shipped composite",
                BlendModeGlEffect.fragmentSource(clip).contains("uOverlayYUp"));
        clip.setMesh(bend(0.1f, 0.05f));
        assertTrue("a bent video PiP bends", PipBend.bends(clip));
        String bent = BlendModeGlEffect.fragmentSource(clip);
        assertTrue("the bent composite can sample a stamp unflipped",
                bent.contains("uOverlayYUp > 0.5 ? vTexSamplingCoord : ovc"));
        new GlProgram(BlendModeGlEffect.vertexSource(), bent).delete();
        // With an effect on it too: the FX splice and the stamp sampling compose.
        clip.getOrCreateFx().add("invert");
        String withFx = BlendModeGlEffect.fragmentSource(clip);
        assertTrue("FX + bend keeps the stamp sampling", withFx.contains("uOverlayYUp"));
        new GlProgram(BlendModeGlEffect.vertexSource(), withFx).delete();
        assertEquals("compiled without a GL error", GLES20.GL_NO_ERROR, GLES20.glGetError());
    }

    /**
     * A MASKED bent PiP, through the export's own bent composite ({@code fragmentSource} and
     * {@link MeshMaskUniforms}), against the masked picture stamp: the bent picture with the
     * mask's hole cut by hand in frame space, which is what the preview's Pip composite draws.
     * The hole is the frame's TOP-LEFT quadrant (authored Y-down), so a mask that sat flipped
     * would fail as surely as one ignored.
     *
     * <p>First-fail: the same composite with the mask switched off (the fault this closes: the
     * export used to keep a masked PiP on its flat Canvas path) must be caught.</p>
     */
    @Test public void aMaskedBentFrameMatchesTheMaskedPictureStamp() throws Exception {
        Clip clip = new Clip(Uri.parse("file:///nowhere/pip.mp4"), 4_000L);
        clip.setLayerId("pip-lane");
        clip.setMesh(bend(0.18f, 0.12f));
        com.fadcam.ui.faditor.model.CompositingSpec cs =
                new com.fadcam.ui.faditor.model.CompositingSpec();
        com.fadcam.ui.faditor.model.CompositingSpec.MaskShape m = cs.addShape();
        m.cx = 0.25f; m.cy = 0.25f; m.w = 0.5f; m.h = 0.5f;
        m.corner = 0f; m.rotationDeg = 0f; m.feather = 0f;
        m.mode = com.fadcam.ui.faditor.model.CompositingSpec.MODE_ADD;
        clip.setCompositing(cs);
        assertTrue("a masked video PiP still bends", PipBend.bends(clip));

        OesFrameCopy copy = new OesFrameCopy();
        MeshStampGl videoStamp = new MeshStampGl();
        MeshStampGl pictureStamp = new MeshStampGl();
        GlProgram program = new GlProgram(BlendModeGlEffect.vertexSource(),
                BlendModeGlEffect.fragmentSource(clip));
        int[] tex = new int[2];
        GLES20.glGenTextures(2, tex, 0);
        int black = tex[0], out = tex[1];
        try {
            pictureStamp.configure(W, H);
            int[] pic = read(pictureStamp.renderToStamp(picture, clip.getMesh().copy(), 0L, CX, CY,
                    WN, HN, 0f, 0f, false, ROT, 1f, 1f, 0f, 0f, 1f, 1f, null, 1f, 1f), "picture");
            int[] size = OesFrameCopy.sizeFor(WN, HN, W, H);
            int frameTex = copy.copy(oesTex, texMatrix, size[0], size[1]);
            assertNotEquals("the frame copy ran", 0, frameTex);
            videoStamp.configure(W, H);
            int stampTex = videoStamp.renderTextureToStamp(frameTex, clip.getMesh().copy(), 0L,
                    CX, CY, WN, HN, ROT, 1f, 1f, 1f);
            assertNotEquals("the video stamp ran", 0, stampTex);
            solid(black, 0xFF000000);
            solid(out, 0);

            // Expected: the bent picture, with the hole (top-left quadrant) back to the black base.
            // Readback rows are bottom-up, so the top of the frame is rows >= H/2.
            int[] expected = pic.clone();
            int hole = 0;
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    int i = (y * W + x) * 4;
                    if (x < W / 2 && y >= H / 2) {
                        if (pic[i + 3] > 128) hole++;
                        expected[i] = 0; expected[i + 1] = 0; expected[i + 2] = 0;
                    }
                    expected[i + 3] = 255;
                }
            }
            assertTrue("the hole cuts into the PiP (" + hole + " px)", hole > 500);

            int area = covered(pic);
            int[] masked = composite(program, clip, black, stampTex, out, true);
            int off = countDiffAwayFromEdges(masked, expected, 64);
            Log.i(TAG, "masked bent composite vs masked picture stamp: " + off
                    + " px differ; hole " + hole + " of " + area + " px");
            // The same allowance as the unmasked match (video vs picture resampling at the edges).
            assertTrue("the masked bent export matches the masked picture: " + off
                    + " pixels differ by more than 64", off <= area / 20);
            assertTrue("the allowance is far below what a missing mask costs",
                    area / 20 < hole / 2);

            // FIRST-FAIL: the mask ignored is caught.
            int[] unmasked = composite(program, clip, black, stampTex, out, false);
            int caught = countDiffAwayFromEdges(unmasked, expected, 64);
            Log.i(TAG, "planted mask-ignored composite differs at " + caught + " px");
            assertTrue("the comparison catches a mask that is ignored (" + caught + " px)",
                    caught > hole / 2);
        } finally {
            program.delete();
            GLES20.glDeleteTextures(2, tex, 0);
            copy.release();
            videoStamp.release();
            pictureStamp.release();
        }
    }

    /** The bent composite as BlendModeGlEffect.drawFrame runs it for a stamp frame. */
    private int[] composite(GlProgram program, Clip clip, int base, int stampTex, int out,
                            boolean maskOn) throws Exception {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, readFbo);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, out, 0);
        GLES20.glViewport(0, 0, W, H);
        GLES20.glDisable(GLES20.GL_BLEND);
        program.use();
        program.setBufferAttribute("aFramePosition",
                androidx.media3.common.util.GlUtil.getNormalizedCoordinateBounds(), 4);
        program.setSamplerTexIdUniform("uVideoTexSampler0", base, 0);
        program.setSamplerTexIdUniform("uOverlayTexSampler0", stampTex, 1);
        program.setSamplerTexIdUniform("uMatteTexSampler0", stampTex, 2);
        program.setFloatUniform("uOverlayYUp", 1f);
        program.setFloatUniform("uBlendMode",
                com.fadcam.ui.faditor.model.BlendModes.modeCode(clip.getOverlayBlendMode()));
        program.setFloatsUniform("uKeyColor",
                com.fadcam.ui.faditor.model.ChromaKey.packColor(clip.getCompositing()));
        program.setFloatsUniform("uKeyParams",
                com.fadcam.ui.faditor.model.ChromaKey.packParams(clip.getCompositing()));
        program.setFloatUniform("uMatteOn", 0f);
        MeshMaskUniforms.setScalars(program, maskOn, clip.getCompositing(), W, H);
        program.bindAttributesAndUniforms();
        if (maskOn) {
            MeshMaskUniforms.uploadArrays(program, clip.getCompositing(), W, H,
                    MeshMaskUniforms.shapesFor(clip.getCompositing()));
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        assertEquals("no GL error compositing", GLES20.GL_NO_ERROR, GLES20.glGetError());
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        return read(out, maskOn ? "masked composite" : "unmasked composite");
    }

    /** A W x H texture of one colour (ARGB). */
    private static void solid(int tex, int argb) {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        b.eraseColor(argb);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
        b.recycle();
    }

    /** RGB differences over {@code over}, skipping a 2 px band along the mask's edges. */
    private static int countDiffAwayFromEdges(int[] a, int[] b, int over) {
        int n = 0;
        for (int y = 0; y < H; y++) {
            if (Math.abs(y - H / 2) <= 2) continue;
            for (int x = 0; x < W; x++) {
                if (Math.abs(x - W / 2) <= 2) continue;
                int i = (y * W + x) * 4;
                int d = 0;
                for (int k = 0; k < 3; k++) d = Math.max(d, Math.abs(a[i + k] - b[i + k]));
                if (d > over) n++;
            }
        }
        return n;
    }

    @Test public void aKeyedOrMattedPipDrawsUnbentOnBothSides() {
        Clip clip = new Clip(Uri.parse("file:///nowhere/pip.mp4"), 4_000L);
        clip.setLayerId("pip-lane");
        clip.setMesh(bend(0.1f, 0.05f));
        assertTrue("bent without a key", PipBend.bends(clip));
        com.fadcam.ui.faditor.model.CompositingSpec cs =
                new com.fadcam.ui.faditor.model.CompositingSpec();
        cs.keyEnabled = true;
        clip.setCompositing(cs);
        assertEquals(PipBend.Off.KEY, PipBend.offReason(clip));
        assertFalse("a keyed PiP does not bend", PipBend.bends(clip));
        assertEquals("nor does any renderer see a bend", null, PipBend.frameSpec(clip));
        assertFalse("its export composite is the unbent one",
                BlendModeGlEffect.fragmentSource(clip).contains("uOverlayYUp"));
        cs.keyEnabled = false;
        cs.mattePeerId = "matte-source";
        clip.setCompositing(cs);
        assertEquals(PipBend.Off.MATTE, PipBend.offReason(clip));
        assertFalse("a matted PiP does not bend", PipBend.bends(clip));
        cs.mattePeerId = null;
        clip.setCompositing(cs);
        assertTrue("the stored bend comes back when both are off", PipBend.bends(clip));
    }

    @Test public void previewAndExportPlaceTheBentPipAlike() {
        Clip clip = new Clip(Uri.parse("file:///nowhere/pip.mp4"), 4_000L);
        clip.setLayerId("pip-lane");
        assertTrue("a video PiP can bend", PipBend.canBend(clip));
        assertFalse("an unbent one does not", PipBend.bends(clip));
        // The preview's box (OverlayVideoPreviewView.pipFor): fit into the view's canvas rect at
        // scale 1, times the PiP's scale, over the rect. The export's (GlPipFrameOverlay.drawBent):
        // fit into the output frame at the PiP's scale, over the frame. Same fractions.
        float[][] cases = {{1080, 1920, 1920, 1080, 0.5f}, {1920, 1080, 720, 1280, 0.8f},
                {1000, 1000, 640, 480, 1.3f}};
        float[][] exportFrames = {{720, 1280}, {1280, 720}, {1080, 1080}};
        for (int i = 0; i < cases.length; i++) {
            float[] c = cases[i];
            float[] base = PipPlacement.fitSize(c[0], c[1], c[2], c[3], 1f);
            float pw = base[0] * c[4] / c[0], ph = base[1] * c[4] / c[1];
            float fw = exportFrames[i][0], fh = exportFrames[i][1];
            float[] out = PipPlacement.fitSize(fw, fh, c[2], c[3], c[4]);
            assertEquals("width fraction, case " + i, pw, out[0] / fw, 1e-5f);
            assertEquals("height fraction, case " + i, ph, out[1] / fh, 1e-5f);
        }
        // The copy size rule clamps and keeps shape.
        int[] big = OesFrameCopy.sizeFor(1.5f, 0.75f, 3840, 2160);
        assertEquals(OesFrameCopy.MAX_SIDE, big[0]);
        assertEquals(Math.round(OesFrameCopy.MAX_SIDE * (0.75f * 2160) / (1.5f * 3840)), big[1]);
        int[] tiny = OesFrameCopy.sizeFor(0.001f, 0.001f, 100, 100);
        assertEquals(OesFrameCopy.MIN_SIDE, tiny[0]);
    }
}
