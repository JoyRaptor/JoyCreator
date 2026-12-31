package com.fadcam.ui.faditor.export;

import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.compositor.MeshStampGl;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.SpineTransform;
import com.fadcam.ui.faditor.transform.mesh.MeshPlacement;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

/**
 * A bent main-track clip in the film (STU-bendmain), as two steps of {@link ClipPicture}'s list that share one box:
 *
 * <ol>
 * <li>{@link Fit} stands where the clip's picture is otherwise fitted on the canvas, does that fit and notes how much
 * of the canvas the picture covers (the box the main clip's handles hug).</li>
 * <li>{@link Place} stands where the clip is otherwise put at its place on the canvas, after its effect cards. It lifts
 * the box out of the canvas, bends it with {@link MeshStampGl} (the one pictures, sprites and a video on top use) and
 * draws it at the clip's place, size and turn in the same stroke, so a bend pulled outward on a shrunk clip is not cut
 * at the canvas's edge.</li>
 * </ol>
 *
 * <p>A bend that will not draw on this GPU is filmed flat, at its place. A bent clip that moves is filmed sharp: the
 * moving-shutter pass of a placed clip reads a flat picture.</p>
 */
final class ClipBendExportEffect {

    private ClipBendExportEffect() { }

    private static final String TAG = "ClipBendExport";
    /** A quad of half extents uPos put through uPlace, showing the part of the frame of half extents uUv about its middle. */
    private static final String VERTEX = "#version 100\nattribute vec4 aFramePosition;\nuniform vec2 uPos;\n"
            + "uniform mat3 uPlace;\nuniform vec2 uUv;\nuniform float uFlip;\nvarying vec2 vUv;\nvoid main() {\n"
            + "  vec3 p = uPlace * vec3(aFramePosition.xy * uPos, 1.0);\n  gl_Position = vec4(p.xy, 0.0, 1.0);\n"
            + "  vec2 uv = aFramePosition.xy * uUv * 0.5;\n  vUv = vec2(0.5 + uv.x, 0.5 + mix(uv.y, -uv.y, uFlip));\n}\n";
    private static final String FRAGMENT = "#version 100\nprecision mediump float;\nvarying vec2 vUv;\n"
            + "uniform sampler2D uFrame;\nvoid main() { gl_FragColor = texture2D(uFrame, vUv); }\n";
    private static final float[] WHOLE = {1f, 1f};
    private static final float[] STILL = {1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f};

    private static GlProgram quad() throws GlUtil.GlException {
        GlProgram p = new GlProgram(VERTEX, FRAGMENT);
        p.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4);
        return p;
    }

    private static void draw(GlProgram p, int texture, float[] pos, float[] placeColumns, float[] uv, boolean flip)
            throws GlUtil.GlException {
        p.use();
        p.setSamplerTexIdUniform("uFrame", texture, 0);
        p.setFloatsUniform("uPos", pos);
        p.setFloatsUniform("uPlace", placeColumns);
        p.setFloatsUniform("uUv", uv);
        p.setFloatUniform("uFlip", flip ? 1f : 0f);
        p.bindAttributesAndUniforms();
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    /** The fit on the canvas, noting in {@code box} the fraction of the canvas's width and height the picture covers. */
    static final class Fit implements GlEffect {
        private final int canvasW, canvasH;
        @NonNull private final float[] box;

        Fit(int canvasW, int canvasH, @NonNull float[] box) {
            this.canvasW = canvasW;
            this.canvasH = canvasH;
            this.box = box;
        }

        @NonNull
        @Override
        public GlShaderProgram toGlShaderProgram(@NonNull android.content.Context context, boolean useHdr)
                throws VideoFrameProcessingException {
            try {
                return new Program(quad());
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
        }

        private final class Program extends BaseGlShaderProgram {
            @NonNull private final GlProgram program;

            Program(@NonNull GlProgram program) {
                super(false, 1);
                this.program = program;
            }

            @NonNull
            @Override
            public Size configure(int inputWidth, int inputHeight) {
                ClipBend.fit(inputWidth, inputHeight, canvasW, canvasH, box);
                return new Size(canvasW, canvasH);
            }

            @Override
            public void drawFrame(int inputTexId, long presentationTimeUs) throws VideoFrameProcessingException {
                try {
                    GLES20.glDisable(GLES20.GL_BLEND);
                    draw(program, inputTexId, box, STILL, WHOLE, false);
                    GlUtil.checkGlError();
                } catch (GlUtil.GlException e) {
                    throw new VideoFrameProcessingException(e);
                }
            }

            @Override
            public void release() throws VideoFrameProcessingException {
                super.release();
                try {
                    program.delete();
                } catch (GlUtil.GlException e) {
                    throw new VideoFrameProcessingException(e);
                }
            }
        }
    }

    /** The box out of the canvas, bent, at the clip's place. */
    static final class Place implements GlEffect {
        @NonNull private final Clip clip;
        private final long originMs;
        @NonNull private final float[] box;

        /** @param originMs the presentation time at which the clip's own clock reads 0 */
        Place(@NonNull Clip clip, long originMs, @NonNull float[] box) {
            this.clip = clip;
            this.originMs = originMs;
            this.box = box;
        }

        @NonNull
        @Override
        public GlShaderProgram toGlShaderProgram(@NonNull android.content.Context context, boolean useHdr)
                throws VideoFrameProcessingException {
            try {
                return new Program(quad());
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
        }

        private final class Program extends BaseGlShaderProgram {
            @NonNull private final GlProgram program;
            @Nullable private MeshStampGl stamp;
            /** {texture, frame buffer, width, height}: the box laid as an uploaded bitmap is, its top row first. */
            @Nullable private int[] top;
            private final float[] pose = new float[SpineTransform.POSE];
            private final float[] rows = new float[9], columns = new float[9];
            private int w = 1, h = 1;
            private boolean flat;

            Program(@NonNull GlProgram program) {
                super(false, 1);
                this.program = program;
            }

            @NonNull
            @Override
            public Size configure(int inputWidth, int inputHeight) {
                w = Math.max(1, inputWidth);
                h = Math.max(1, inputHeight);
                return new Size(w, h);
            }

            @Override
            public void drawFrame(int inputTexId, long presentationTimeUs) throws VideoFrameProcessingException {
                int[] frame = new int[1], port = new int[4];
                GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, frame, 0);
                GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, port, 0);
                try {
                    clip.spinePoseAt(ExportManager.clipMsFor(presentationTimeUs, originMs), pose);
                    // A pose that cannot be drawn leaves the picture where the fit put it, as the flat pass does.
                    if (!SpineTransform.forward(pose, (float) w / h, rows)) {
                        SpineTransform.identity(pose);
                        SpineTransform.forward(pose, (float) w / h, rows);
                    }
                    int bent = flat ? 0 : bent(inputTexId, presentationTimeUs);
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]);
                    GLES20.glViewport(port[0], port[1], port[2], port[3]);
                    GLES20.glDisable(GLES20.GL_BLEND);
                    if (bent != 0) {
                        draw(program, bent, WHOLE, STILL, WHOLE, false);   // the stamp is the canvas already
                    } else {
                        // Flat, at its place: the box as a quad through the map the flat pass inverts.
                        MeshPlacement.transpose9(rows, columns);
                        draw(program, inputTexId, box, columns, box, false);
                    }
                    GlUtil.checkGlError();
                } catch (GlUtil.GlException e) {
                    throw new VideoFrameProcessingException(e);
                } finally {
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]);
                    GLES20.glViewport(port[0], port[1], port[2], port[3]);
                }
            }

            /** The canvas with the bent picture at its place, as a texture with its foot at 0, or 0 when it cannot be made. */
            private int bent(int inputTexId, long presentationTimeUs) {
                MeshWarpSpec spec = ClipBend.frameSpec(clip);
                if (spec == null) return 0;
                try {
                    int bw = Math.max(1, Math.round(box[0] * w)), bh = Math.max(1, Math.round(box[1] * h));
                    if (top == null || top[2] != bw || top[3] != bh) {
                        drop();
                        int tex = GlUtil.createTexture(bw, bh, false);
                        top = new int[]{tex, GlUtil.createFboForTexture(tex), bw, bh};
                    }
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, top[1]);
                    GLES20.glViewport(0, 0, bw, bh);
                    GLES20.glDisable(GLES20.GL_BLEND);
                    GLES20.glClearColor(0f, 0f, 0f, 0f);
                    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                    draw(program, inputTexId, WHOLE, STILL, box, true);
                    if (stamp == null) stamp = new MeshStampGl();
                    stamp.configure(w, h);
                    int out = stamp.renderTextureToStamp(top[0], spec,
                            Math.max(0L, ExportManager.clipMsFor(presentationTimeUs, originMs)),
                            pose[SpineTransform.CX], pose[SpineTransform.CY],
                            ClipBend.across(pose) * box[0], ClipBend.down(pose) * box[1], pose[SpineTransform.ROT], 1f,
                            ClipBend.mirrorX(pose), ClipBend.mirrorY(pose));
                    if (out == 0 && stamp.isDegraded()) flat = true;
                    return out;
                } catch (GlUtil.GlException | RuntimeException e) {
                    flat = true;
                    FLog.w(TAG, "a bent clip did not draw; it is filmed flat", e);
                    return 0;
                }
            }

            private void drop() {
                if (top == null) return;
                GLES20.glDeleteFramebuffers(1, new int[]{top[1]}, 0);
                GLES20.glDeleteTextures(1, new int[]{top[0]}, 0);
                top = null;
            }

            @Override
            public void release() throws VideoFrameProcessingException {
                super.release();
                try {
                    program.delete();
                    drop();
                    if (stamp != null) stamp.release();
                    stamp = null;
                } catch (GlUtil.GlException | RuntimeException e) {
                    throw new VideoFrameProcessingException(e);
                }
            }
        }
    }
}
