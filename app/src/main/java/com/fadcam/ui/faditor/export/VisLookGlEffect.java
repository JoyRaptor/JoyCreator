package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.opengl.EGL14;
import android.opengl.EGLContext;
import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;

import com.fadcam.FLog;
import com.fadcam.vislab.studio.LookTexture;
import com.fadcam.vislab.studio.StudioVis;

/**
 * One VisLab visualizer in the export, composited on the GPU from the look's own texture (V2,
 * tasks/VISLAB_REVIEW_V1_V5_20261101.md): VisLab draws the look in a context that shares Media3's
 * textures ({@link StudioVis#renderTexture}) and this pass samples it directly. Before, every frame
 * of every look was read back to the CPU, turned over, copied into a Bitmap, drawn on a Canvas and
 * uploaded again.
 *
 * <p><b>Same picture as the Canvas route.</b> Time, placement, rotation, link, fades and host
 * opacity come from the one-visualizer {@link CompositeExportOverlay} it holds
 * ({@link CompositeExportOverlay#visLookFrame}); {@link LookQuad} inverts the Canvas placement;
 * {@link Program#filterFor} samples as the Canvas did. The look is premultiplied and laid on with
 * the preview's "over". (The old route's Media3 overlay multiplied by alpha a second time, since
 * GLUtils uploads premultiplied and its shader expects straight alpha, so soft glows came out
 * darker in the video than on screen. Measured in VisLookParityTest; V2 fixes it.)</p>
 *
 * <p><b>Falls back, never fails over.</b> Wherever this route cannot give the frame (the classic
 * style at this moment, no ES 3 context to share, a look VisLab cannot draw), it draws that
 * overlay's own Bitmap instead, which is exactly the old route. A look that stops drawing part way
 * still fails the export, as before.</p>
 */
final class VisLookGlEffect implements GlEffect {

    private final CompositeExportOverlay overlay;

    VisLookGlEffect(@NonNull CompositeExportOverlay overlay) {
        this.overlay = overlay;
    }

    @NonNull
    @Override
    public BaseGlShaderProgram toGlShaderProgram(@NonNull Context context, boolean useHdr)
            throws VideoFrameProcessingException {
        if (useHdr) throw new VideoFrameProcessingException("HDR MusicScape looks are not supported");
        return new Program(context, overlay);
    }

    static final class Program extends BaseGlShaderProgram {

        private static final String TAG = "VisLookGl";

        private static final String VERTEX_SHADER =
                "#version 100\n"
                + "attribute vec4 aFramePosition;\n"
                + "varying vec2 vUv;\n"
                + "void main() {\n"
                + "  gl_Position = aFramePosition;\n"
                + "  vUv = aFramePosition.xy * 0.5 + 0.5;\n"
                + "}\n";

        private static final String FRAGMENT_SHADER =
                "#version 100\n"
                + "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
                + "precision highp float;\n"
                + "#else\n"
                + "precision mediump float;\n"
                + "#endif\n"
                + "varying vec2 vUv;\n"
                + "uniform sampler2D uVideoTexSampler0;\n"
                + "uniform sampler2D uLookSampler;\n"
                + "uniform vec3 uRowU;\n"   // frame (u, v, 1) -> look u
                + "uniform vec3 uRowV;\n"   // frame (u, v, 1) -> look v
                + "uniform float uAlpha;\n"
                + "void main() {\n"
                + "  vec4 base = texture2D(uVideoTexSampler0, vUv);\n"
                + "  vec3 p = vec3(vUv, 1.0);\n"
                + "  vec2 l = vec2(dot(uRowU, p), dot(uRowV, p));\n"
                + "  vec4 src = vec4(0.0);\n"
                + "  if (l.x >= 0.0 && l.x < 1.0 && l.y > 0.0 && l.y <= 1.0) src = texture2D(uLookSampler, l) * uAlpha;\n"
                + "  gl_FragColor = vec4(src.rgb + base.rgb * (1.0 - src.a), base.a);\n"
                + "}\n";

        /** The Bitmap overlay drawn full frame: rows top-down, so v turns over. */
        private static final float[] BITMAP_U = {1f, 0f, 0f};
        private static final float[] BITMAP_V = {0f, -1f, 1f};

        private final Context context;
        private final GlProgram glProgram;
        private final CompositeExportOverlay overlay;
        /** Media3's context, when it can share with an ES 3 VisLab context (checked on the first frame). */
        @Nullable private EGLContext media3;
        private boolean checked;
        private int gpuFrames, bitmapFrames;
        /** Test only: moves the look this many pixels right, to prove the parity test can fail. */
        int faultShiftPx;

        Program(@NonNull Context context, @NonNull CompositeExportOverlay overlay)
                throws VideoFrameProcessingException {
            super(/* useHighPrecisionColorComponents= */ false, /* texturePoolCapacity= */ 1);
            this.context = context.getApplicationContext();
            this.overlay = overlay;
            try {
                glProgram = newProgram();
            } catch (Exception e) {
                throw new VideoFrameProcessingException(e);
            }
        }

        /** The compositing program (also built by the parity test, VisLookParityTest). */
        @NonNull
        static GlProgram newProgram() throws GlUtil.GlException {
            GlProgram g = new GlProgram(VERTEX_SHADER, FRAGMENT_SHADER);
            g.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4);
            return g;
        }

        private int frameW, frameH;

        /**
         * How to sample the look: filtered, as the preview draws it (WaveformOverlayView's visPaint),
         * except an upright full-strength look in a frame the canvas's size, which is a pixel-for-pixel
         * copy either way and stays unfiltered so it cannot soften. (The old Canvas route drew a
         * full-strength rotated look unfiltered, unlike the preview.)
         */
        static int filterFor(int outW, int outH, int frameW, int frameH, float rotDeg, int alpha255) {
            boolean oneToOne = alpha255 >= 255 && rotDeg % 360f == 0f && frameW == outW && frameH == outH;
            return oneToOne ? GLES20.GL_NEAREST : GLES20.GL_LINEAR;
        }

        @NonNull
        @Override
        public Size configure(int inputWidth, int inputHeight) {
            Size size = new Size(Math.max(1, inputWidth), Math.max(1, inputHeight));
            frameW = size.getWidth();
            frameH = size.getHeight();
            overlay.configure(size);
            return size;
        }

        @Override
        public void drawFrame(int inputTexId, long presentationTimeUs) throws VideoFrameProcessingException {
            GlErrors.drain("pending when VisLookGlEffect began (left by an earlier step)");
            if (!checked) {
                checked = true;
                media3 = shareableContext();
            }
            LookTexture look = null;
            CompositeExportOverlay.VisLookFrame f = overlay.visLookFrame(presentationTimeUs);
            try {
                if (f == CompositeExportOverlay.VisLookFrame.NOTHING) {
                    draw(inputTexId, 0, null, 0f);   // the frame as it came
                    return;
                }
                if (f != null && media3 != null) {
                    CompositeExportOverlay.SlotPose p = f.pose;
                    look = StudioVis.get(context).renderTexture(media3,
                            StudioVis.exportKey(f.slot.instance.getId()), f.lookJson, f.slot.visUri,
                            f.sourceMs, f.timelineMs, p.sw, p.sh, f.ctl, f.slot.visWords, f.slot.visCancelled);
                }
                if (look != null) {
                    CompositeExportOverlay.SlotPose p = f.pose;
                    look.waitReady();
                    int filter = filterFor(f.outW, f.outH, frameW, frameH, p.rot, f.alpha255);
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, look.texId);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter);
                    float[] m = LookQuad.frameToLook(f.outW, f.outH, p.px + faultShiftPx, p.py, p.sw, p.sh, p.rot);
                    draw(inputTexId, look.texId, m, f.alpha255 / 255f);
                    look.sampled();
                    gpuFrames++;
                } else {
                    // The old route: the classic style, or a look this route cannot give.
                    int tex = overlay.getTextureId(presentationTimeUs);
                    draw(inputTexId, tex, null, 1f);
                    bitmapFrames++;
                }
                if ((gpuFrames + bitmapFrames) % 300 == 1) {
                    FLog.d(TAG, "frames on the GPU route " + gpuFrames + ", Bitmap route " + bitmapFrames);
                }
            } catch (StudioVis.LookFailed e) {
                throw new VideoFrameProcessingException(e);
            } catch (VideoFrameProcessingException e) {
                throw e;
            } catch (Exception e) {
                throw new VideoFrameProcessingException(e);
            }
        }

        /** {@code m} null with a texture: a full-frame Bitmap overlay; texture 0: no overlay. */
        private void draw(int inputTexId, int overlayTex, @Nullable float[] m, float alpha)
                throws GlUtil.GlException {
            composite(glProgram, inputTexId, overlayTex, m, alpha);
        }

        /** Into the bound framebuffer: the frame, with a look texture ({@code m} from LookQuad) or a full-frame Bitmap overlay over it. */
        static void composite(@NonNull GlProgram glProgram, int inputTexId, int overlayTex, @Nullable float[] m,
                              float alpha) throws GlUtil.GlException {
            glProgram.use();
            glProgram.setSamplerTexIdUniform("uVideoTexSampler0", inputTexId, 0);
            if (overlayTex == 0) {
                // Nothing to sample: every frame position falls outside the look.
                glProgram.setSamplerTexIdUniform("uLookSampler", inputTexId, 1);
                glProgram.setFloatsUniform("uRowU", new float[]{0f, 0f, -1f});
                glProgram.setFloatsUniform("uRowV", BITMAP_V);
                glProgram.setFloatUniform("uAlpha", 0f);
            } else {
                glProgram.setSamplerTexIdUniform("uLookSampler", overlayTex, 1);
                glProgram.setFloatsUniform("uRowU", m == null ? BITMAP_U : new float[]{m[0], m[1], m[2]});
                glProgram.setFloatsUniform("uRowV", m == null ? BITMAP_V : new float[]{m[3], m[4], m[5]});
                glProgram.setFloatUniform("uAlpha", alpha);
            }
            glProgram.bindAttributesAndUniforms();
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GlUtil.checkGlError();
        }

        /** Media3's current context, if it is ES 3 (fences and a shared ES 3 VisLab context need it). */
        @Nullable
        private static EGLContext shareableContext() {
            EGLContext ctx = EGL14.eglGetCurrentContext();
            if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) return null;
            int[] v = new int[1];
            if (!EGL14.eglQueryContext(EGL14.eglGetCurrentDisplay(), ctx, EGL14.EGL_CONTEXT_CLIENT_VERSION, v, 0)
                    || v[0] < 3) {
                FLog.w(TAG, "Media3's context is not ES 3: VisLab looks use the Bitmap route");
                return null;
            }
            return ctx;
        }

        @Override
        public void release() throws VideoFrameProcessingException {
            try {
                FLog.d(TAG, "released: frames on the GPU route " + gpuFrames + ", Bitmap route " + bitmapFrames);
                overlay.release();
                glProgram.delete();
                super.release();
            } catch (Exception e) {
                throw new VideoFrameProcessingException(e);
            }
        }
    }
}
