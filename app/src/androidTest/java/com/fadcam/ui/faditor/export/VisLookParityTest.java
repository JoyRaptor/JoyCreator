package com.fadcam.ui.faditor.export;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Bundle;
import android.util.Log;

import androidx.media3.common.util.GlProgram;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.vislab.studio.LookTexture;
import com.fadcam.vislab.studio.StudioVis;
import com.fadcam.vislab.studio.VisControls;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * VisLab V2 export-frame comparison: a look composited by the GPU route ({@link VisLookGlEffect},
 * the look's texture from {@link StudioVis#renderTexture}) must match the old route (the look read
 * back into a Bitmap by {@link StudioVis#renderBlocking} and drawn by a Canvas, as
 * {@link CompositeExportOverlay} does) pixel for pixel, within rounding.
 *
 * <p>Two checks per pose: (1) the look itself, texture read back vs Bitmap route; (2) the frame,
 * GPU composite vs Canvas composite of the same look over a colour ramp. Poses: plain, rotated,
 * faded (the filtering fade paint), and off the frame's edge. {@code -e fault shift} moves the GPU
 * route's look 2 px right: the test must then fail (proof it can).</p>
 *
 * <p>Run: {@code .\tools\cloud-build.ps1 avatar-emu <ref> com.fadcam.ui.faditor.export.VisLookParityTest}</p>
 */
@RunWith(AndroidJUnit4.class)
public final class VisLookParityTest {

    private static final String TAG = "VisLookParity";
    private static final int W = 320, H = 180;
    private static final String[] LOOKS = {"hypno", "mandala", "neon-bars"};

    private EGLDisplay display;
    private EGLContext context;
    private EGLSurface surface;
    private Context app;
    private boolean fault;

    @Before public void gl() {
        Bundle args = InstrumentationRegistry.getArguments();
        fault = "shift".equals(args.getString("fault"));
        app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        assertTrue("EGL init", EGL14.eglInitialize(display, version, 0, version, 1));
        int[] attrs = {EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT_KHR */,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE};
        EGLConfig[] configs = new EGLConfig[1];
        int[] n = new int[1];
        assertTrue("EGL config", EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, n, 0) && n[0] > 0);
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
        surface = EGL14.eglCreatePbufferSurface(display, configs[0],
                new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        assertTrue("EGL current", EGL14.eglMakeCurrent(display, surface, surface, context));
    }

    @After public void done() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        EGL14.eglDestroySurface(display, surface);
        EGL14.eglDestroyContext(display, context);
    }

    @Test public void gpuRouteMatchesCanvasRoute() throws Exception {
        // {px, py, sw, sh, rotDeg, alpha255}
        int[][] poses = {{40, 20, 160, 90, 0, 255}, {80, 30, 160, 100, 30, 255},
                {60, 40, 200, 110, 0, 160}, {220, -30, 160, 90, -20, 200}};
        Bitmap ramp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            ramp.setPixel(x, y, 0xFF000000 | ((x * 255 / W) << 16) | ((y * 255 / H) << 8) | (255 - x * 255 / W));
        }
        int input = texture(ramp, true);
        GlProgram program = VisLookGlEffect.Program.newProgram();
        int outTex = texture(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888), false);
        int[] f = new int[1];
        GLES20.glGenFramebuffers(1, f, 0);
        int outFbo = f[0];
        StudioVis vis = StudioVis.get(app);
        VisControls ctl = new VisControls(1f, 1f, 0f, 1f, 1f);
        boolean allOk = true;
        int checked = 0;
        for (String name : LOOKS) {
            String json = asset("vislab/scenes/" + name + ".vis.json");
            for (int pi = 0; pi < poses.length; pi++) {
                int[] p = poses[pi];
                int px = p[0], py = p[1], sw = p[2], sh = p[3], a255 = p[5];
                float rot = p[4];
                String id = name + "-" + pi;
                long ms = 1500;
                LookTexture t = vis.renderTexture(context, StudioVis.exportKey("parity-gpu-" + id), json, null,
                        ms, ms, sw, sh, ctl, null, null);
                Bitmap viaBitmap = vis.renderBlocking(StudioVis.exportKey("parity-bmp-" + id), json, null,
                        ms, ms, sw, sh, ctl, null, null);
                assertNotNull(name + ": the GPU route gave no texture (no shared context?)", t);
                assertNotNull(name + ": the Bitmap route gave no picture", viaBitmap);
                t.waitReady();
                Bitmap viaTexture = readTexture(t.texId, sw, sh);

                // (1) The look: same pixels either way.
                Diff look = diff(viaTexture, viaBitmap);
                // (2) The frame: GPU composite vs Canvas composite of the same look.
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outFbo);
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                        GLES20.GL_TEXTURE_2D, outTex, 0);
                GLES20.glViewport(0, 0, W, H);
                t.sampled();
                // The composite is checked on a copy of the look with colour clamped to alpha: where
                // a glow's colour runs past its alpha, Skia (the reference) clamps and a GPU does
                // not. The look's own pixels were compared unclamped in (1).
                Bitmap clean = clampPremul(viaTexture);
                int cleanTex = texture(clean, true);
                int filter = VisLookGlEffect.Program.filterFor(W, H, W, H, rot, a255);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, cleanTex);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter);
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outFbo);
                float[] m = LookQuad.frameToLook(W, H, px + (fault ? 2 : 0), py, sw, sh, rot);
                VisLookGlEffect.Program.composite(program, input, cleanTex, m, a255 / 255f);
                Bitmap gpu = readFramebuffer(W, H);

                // The Canvas route exactly as CompositeExportOverlay runs it: the look placed on a
                // clear frame-sized picture...
                Bitmap overlayPic = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(overlayPic);
                // Filtered always, as the preview draws a look (WaveformOverlayView's visPaint). The old
                // export drew a full-strength look with no paint, so unfiltered even when rotated;
                // at an upright 1:1 copy the two give the same pixels.
                Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
                paint.setAlpha(a255);
                c.save();
                c.rotate(rot, px + sw / 2f, py + sh / 2f);
                c.drawBitmap(clean, px, py, paint);
                c.restore();
                // ...then laid on the video as the preview shows it (premultiplied "over", what the
                // screen's GPU does with a Bitmap). The old export's Media3 overlay multiplied by
                // alpha a second time (GLUtils uploads premultiplied, its shader expects straight):
                // logged, not required, since V2 brings the export to the preview there.
                Bitmap canvasFrame = over(ramp, overlayPic, false);
                Diff frame = diff(gpu, canvasFrame);
                Diff oldExport = diff(over(ramp, overlayPic, true), canvasFrame);
                Log.i(TAG, String.format(java.util.Locale.ROOT, "%s pose %d: old export vs preview: max %d mean %.3f",
                        name, pi, oldExport.max, oldExport.mean));

                boolean plain = rot == 0 && a255 == 255;
                boolean ok = look.over8 <= look.total / 200 && look.mean < 1.0
                        && (plain ? frame.max <= 2 : frame.over8 <= frame.total / 100 && frame.mean < 1.5);
                Log.i(TAG, String.format(java.util.Locale.ROOT,
                        "%s pose %d: look max %d mean %.3f over8 %d | frame max %d mean %.3f over8 %d of %d -> %s",
                        name, pi, look.max, look.mean, look.over8, frame.max, frame.mean, frame.over8, frame.total,
                        ok ? "match" : "DIFFER"));
                if (!ok) {
                    save(name + "-" + pi + "-gpu", gpu);
                    save(name + "-" + pi + "-canvas", canvasFrame);
                    save(name + "-" + pi + "-look", viaTexture);
                    // Which offset of the GPU frame matches best: a shift shows up here.
                    StringBuilder sh2 = new StringBuilder();
                    for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                        sh2.append(String.format(java.util.Locale.ROOT, " (%d,%d)=%.2f", dx, dy, shifted(gpu, canvasFrame, dx, dy)));
                    }
                    Log.i(TAG, name + " pose " + pi + " mean diff by GPU offset:" + sh2);
                }
                allOk &= ok;
                checked++;
                viaBitmap.recycle();
            }
        }
        assertTrue("checked " + checked + " poses", checked == LOOKS.length * poses.length);
        assertTrue("the GPU route differs from the Canvas route (see " + TAG + " in logcat)"
                + (fault ? " [planted fault: this failure is expected]" : ""), allOk);
    }

    /** The same look with each colour no higher than its alpha (a valid premultiplied picture). */
    private static Bitmap clampPremul(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        ByteBuffer raw = ByteBuffer.allocate(w * h * 4);
        b.copyPixelsToBuffer(raw);
        byte[] r = raw.array();
        for (int i = 0; i < w * h; i++) {
            int a = r[i * 4 + 3] & 255;
            for (int ch = 0; ch < 3; ch++) if ((r[i * 4 + ch] & 255) > a) r[i * 4 + ch] = (byte) a;
        }
        Bitmap o = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        o.copyPixelsFromBuffer(ByteBuffer.wrap(r));
        return o;
    }

    /** {@code top} (premultiplied) over opaque {@code base}; {@code doubled}: Media3's overlay on a premultiplied upload. */
    private static Bitmap over(Bitmap base, Bitmap top, boolean doubled) {
        int w = base.getWidth(), h = base.getHeight();
        int[] b = new int[w * h], t = new int[w * h];
        base.getPixels(b, 0, w, 0, 0, w, h);
        // Raw premultiplied values, even where a glow's colour runs past its alpha (getPixels unpremultiplies).
        ByteBuffer raw = ByteBuffer.allocate(w * h * 4);
        top.copyPixelsToBuffer(raw);
        byte[] r = raw.array();
        for (int i = 0; i < w * h; i++) {
            int ta = r[i * 4 + 3] & 255;
            float k = 1f - ta / 255f;
            int out = 0xFF000000;
            for (int ch = 0; ch < 3; ch++) {
                int tv = r[i * 4 + ch] & 255;   // RGBA in memory
                int bv = (b[i] >>> (16 - ch * 8)) & 255;
                float v = (doubled ? tv * ta / 255f : tv) + bv * k;
                out |= Math.min(255, Math.round(v)) << (16 - ch * 8);
            }
            t[i] = out;
        }
        Bitmap o = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        o.setPixels(t, 0, w, 0, 0, w, h);
        return o;
    }

    /** Mean channel difference with {@code a} moved by (dx, dy), inner pixels only. */
    private static double shifted(Bitmap a, Bitmap b, int dx, int dy) {
        long sum = 0;
        int n = 0;
        for (int y = 2; y < b.getHeight() - 2; y++) for (int x = 2; x < b.getWidth() - 2; x++) {
            int pa = a.getPixel(x + dx, y + dy), pb = b.getPixel(x, y);
            for (int s = 0; s < 24; s += 8) sum += Math.abs(((pa >>> s) & 255) - ((pb >>> s) & 255));
            n += 3;
        }
        return sum / (double) n;
    }

    private void save(String name, Bitmap b) {
        try {
            java.io.File dir = new java.io.File(app.getFilesDir(), "avatar-emu");
            dir.mkdirs();
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, "vislook-" + name + ".png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        } catch (java.io.IOException e) {
            Log.w(TAG, "could not save " + name, e);
        }
    }

    private static final class Diff {
        int max, over8, total;
        double mean;
    }

    private static Diff diff(Bitmap a, Bitmap b) {
        Diff d = new Diff();
        long sum = 0;
        int w = a.getWidth(), h = a.getHeight();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int pa = a.getPixel(x, y), pb = b.getPixel(x, y);
            int m = 0;
            for (int s = 0; s < 32; s += 8) m = Math.max(m, Math.abs(((pa >>> s) & 255) - ((pb >>> s) & 255)));
            d.max = Math.max(d.max, m);
            if (m > 8) d.over8++;
            sum += m;
        }
        d.total = w * h;
        d.mean = sum / (double) d.total;
        return d;
    }

    /** A Bitmap as a texture; {@code glOrder}: rows turned over so row 0 is the bottom, as a video frame. */
    private static int texture(Bitmap b, boolean glOrder) {
        Bitmap src = b;
        if (glOrder) {
            android.graphics.Matrix flip = new android.graphics.Matrix();
            flip.setScale(1, -1);
            src = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), flip, false);
        }
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, src, 0);
        return t[0];
    }

    private static Bitmap readTexture(int tex, int w, int h) {
        int[] f = new int[1];
        GLES20.glGenFramebuffers(1, f, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0);
        Bitmap b = readFramebuffer(w, h);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glDeleteFramebuffers(1, f, 0);
        return b;
    }

    /** The bound framebuffer, the right way up, premultiplied as a Bitmap holds it. */
    private static Bitmap readFramebuffer(int w, int h) {
        ByteBuffer px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, px);
        Bitmap up = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        px.position(0);
        up.copyPixelsFromBuffer(px);
        android.graphics.Matrix flip = new android.graphics.Matrix();
        flip.setScale(1, -1);
        return Bitmap.createBitmap(up, 0, 0, w, h, flip, false);
    }

    private String asset(String path) throws Exception {
        try (InputStream in = app.getAssets().open(path)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
