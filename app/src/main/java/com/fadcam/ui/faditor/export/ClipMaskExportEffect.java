package com.fadcam.ui.faditor.export;

import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.MaskAnimator;

/**
 * STU-maskwhere: a mask on a MAIN-TRACK clip. The clip's picture, already fitted and placed on the canvas, times the
 * mask's cover; the mask is in the canvas's frame, as every mask is. Nothing lies under the main track, so where the
 * clip is cut away the film is black (the owner, 2026-12-30: "if I'm masking on a main track clip, I'm probably just
 * trying to black something out"); under a clip set in front, or in a transition, what is cut away is see-through.
 *
 * <p>One step of {@code ClipPicture.effects}, so the film, a transition in the film and a transition in the editor all
 * run it. The editor's paused picture draws the same field in {@code FxPreviewTextureView.drawSpineMask}; both use
 * {@code MaskSdf}'s one shader text.</p>
 */
final class ClipMaskExportEffect implements GlEffect {

    private static final String VERTEX = "#version 100\nattribute vec4 aFramePosition;\nvarying vec2 vTexSamplingCoord;\n"
            + "void main() {\n  gl_Position = aFramePosition;\n  vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;\n}\n";

    @NonNull private final CompositingSpec spec;
    private final long editorOffsetMs;

    /** @param editorOffsetMs added to a presentation time it gives the editor's time: a mask's keys are on the film's clock */
    ClipMaskExportEffect(@NonNull CompositingSpec spec, long editorOffsetMs) {
        this.spec = spec;   // the live mask, not a copy: a transition in the editor keeps this object while the mask is edited
        this.editorOffsetMs = editorOffsetMs;
    }

    @NonNull
    @Override
    public GlShaderProgram toGlShaderProgram(@NonNull android.content.Context context, boolean useHdr)
            throws VideoFrameProcessingException {
        int shapes = MeshMaskUniforms.shapesFor(spec);
        String fragment = "#version 100\nprecision mediump float;\nvarying vec2 vTexSamplingCoord;\nuniform sampler2D uFrame;\n"
                + MeshMaskUniforms.declarations(shapes)
                + MeshMaskUniforms.GLSL_MASK_FN_ONCE
                + "void main() {\n  float a = 1.0;\n"
                + MeshMaskUniforms.apply(shapes)
                + "  gl_FragColor = texture2D(uFrame, vTexSamplingCoord) * a;\n}\n";
        try {
            GlProgram p = new GlProgram(VERTEX, fragment);
            p.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4);
            return new Program(p, shapes);
        } catch (GlUtil.GlException e) {
            throw new VideoFrameProcessingException(e);
        }
    }

    private final class Program extends BaseGlShaderProgram {
        @NonNull private final GlProgram program;
        private final int shapes;
        private int w, h;

        Program(@NonNull GlProgram program, int shapes) {
            super(false, 1);
            this.program = program;
            this.shapes = shapes;
        }

        @NonNull
        @Override
        public Size configure(int inputWidth, int inputHeight) {
            w = inputWidth;
            h = inputHeight;
            return new Size(inputWidth, inputHeight);
        }

        @Override
        public void drawFrame(int inputTexId, long presentationTimeUs) throws VideoFrameProcessingException {
            try {
                CompositingSpec now = MaskAnimator.resolve(spec, null, Math.max(0L, presentationTimeUs / 1000L + editorOffsetMs), w, h);
                GLES20.glDisable(GLES20.GL_BLEND);
                program.use();
                program.setSamplerTexIdUniform("uFrame", inputTexId, 0);
                MeshMaskUniforms.setScalars(program, now != null && now.hasMasks(), now, w, h);
                program.bindAttributesAndUniforms();
                MeshMaskUniforms.uploadArrays(program, now, w, h, shapes);
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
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
