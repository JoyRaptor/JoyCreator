package com.fadcam.ui.faditor.export;

import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.util.GlProgram;

import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.MaskSdf;

/**
 * P010: a FRAME-SPACE mask for a bent PiP's export composite, written the way
 * {@code ImageBlendGlEffect}'s mesh branch writes it for a bent picture: the same uniform names,
 * the same {@link MaskSdf} field evaluated at the frame coordinate, the same packing. The
 * preview's composite masks a bent PiP in frame space too (its Pip mask, from the clip's
 * {@code CompositingSpec}), so a mask cuts the bent picture and never bends with it, on both.
 *
 * <p>Splice {@link #declarations} and {@link #GLSL_MASK_FN_ONCE} into a shader that has an alpha
 * variable {@code a} and the frame coordinate {@code vTexSamplingCoord}, then {@link #APPLY}
 * where the alpha should be cut.
 */
final class MeshMaskUniforms {

    private MeshMaskUniforms() { }

    /** The mask field functions, from the one shared source. */
    static final String GLSL_MASK_FN_ONCE = MaskSdf.GLSL_MASK_FN;

    /** Uniform declarations for {@code shapes} mask shapes. */
    @NonNull
    static String declarations(int shapes) {
        String n = Integer.toString(clampShapes(shapes));
        return "uniform float uMeshMaskOn;\n"
                + "uniform float uMeshMaskInvert;\n"
                + "uniform vec4 uMeshMaskGeo[" + n + "];\n"
                + "uniform vec2 uMeshMaskRot[" + n + "];\n"
                + "uniform float uMeshMaskCorner[" + n + "];\n"
                + "uniform float uMeshMaskFeather[" + n + "];\n"
                + "uniform float uMeshMaskOp[" + n + "];\n"
                + "uniform vec2 uMeshTexel;\n";
    }

    /** Cuts {@code a} by the mask; ImageBlendGlEffect's mesh-branch block, shape count spliced. */
    @NonNull
    static String apply(int shapes) {
        String n = Integer.toString(clampShapes(shapes));
        return "  if (uMeshMaskOn > 0.5) {\n"
                + "    vec2 frame = vec2(1.0) / uMeshTexel;\n"
                + "    float inside = 0.0;\n"
                + "    for (int i = 0; i < " + n + "; i++) {\n"
                + "      float sd = fxShapeSd(vTexSamplingCoord, frame, uMeshMaskGeo[i],\n"
                + "                           uMeshMaskRot[i], uMeshMaskCorner[i]);\n"
                + "      float c = fxCoverageOf(sd, uMeshMaskFeather[i]);\n"
                + "      if (i == 0) inside = c;\n"
                + "      else if (uMeshMaskOp[i] > 1.5) inside = min(inside, c);\n"
                + "      else if (uMeshMaskOp[i] > 0.5) inside = min(inside, 1.0 - c);\n"
                + "      else inside = max(inside, c);\n"
                + "    }\n"
                + "    a *= clamp(fxMaskCover(inside, uMeshMaskInvert), 0.0, 1.0);\n"
                + "  }\n";
    }

    /** Shapes the program is compiled for: the spec's own count, 1 when unmasked. */
    static int shapesFor(@Nullable CompositingSpec spec) {
        if (spec == null || spec.masks.isEmpty()) return 1;
        return clampShapes(MaskSdf.packOps(spec).length);
    }

    private static int clampShapes(int n) {
        return Math.max(1, Math.min(MaskSdf.MAX_SHAPES, n));
    }

    /** The scalar uniforms; call before {@code bindAttributesAndUniforms}. */
    static void setScalars(@NonNull GlProgram p, boolean on, @Nullable CompositingSpec spec,
                           int frameW, int frameH) {
        set(p, "uMeshMaskOn", on ? 1f : 0f);
        if (!on) return;
        set(p, "uMeshMaskInvert", (spec != null && spec.invertMasks) ? 1f : 0f);
        try {
            p.setFloatsUniform("uMeshTexel",
                    new float[]{1f / Math.max(1, frameW), 1f / Math.max(1, frameH)});
        } catch (RuntimeException ignored) { }
    }

    /** The array uniforms; call AFTER {@code bindAttributesAndUniforms} (GlProgram has no arrays). */
    static void uploadArrays(@NonNull GlProgram p, @Nullable CompositingSpec spec,
                             int frameW, int frameH, int compiledShapes) {
        if (spec == null || spec.masks.isEmpty()) return;
        float[] geo = MaskSdf.packShapes(spec, frameW, frameH);
        int shapes = Math.max(1, Math.min(clampShapes(compiledShapes),
                geo.length / MaskSdf.FLOATS_PER_SHAPE));
        int[] ops = MaskSdf.packOps(spec);
        float[] g4 = new float[shapes * 4];
        float[] r2 = new float[shapes * 2];
        float[] co = new float[shapes];
        float[] fe = new float[shapes];
        float[] op = new float[shapes];
        for (int i = 0; i < shapes; i++) {
            int o = i * MaskSdf.FLOATS_PER_SHAPE;
            g4[i * 4] = geo[o]; g4[i * 4 + 1] = geo[o + 1];
            g4[i * 4 + 2] = geo[o + 2]; g4[i * 4 + 3] = geo[o + 3];
            r2[i * 2] = geo[o + 4]; r2[i * 2 + 1] = geo[o + 5];
            co[i] = geo[o + 6]; fe[i] = geo[o + 7];
            op[i] = i < ops.length ? ops[i] : 0f;
        }
        uniform(p, "uMeshMaskGeo", () -> GLES20.glUniform4fv(p.getUniformLocation("uMeshMaskGeo"), shapes, g4, 0));
        uniform(p, "uMeshMaskRot", () -> GLES20.glUniform2fv(p.getUniformLocation("uMeshMaskRot"), shapes, r2, 0));
        uniform(p, "uMeshMaskCorner", () -> GLES20.glUniform1fv(p.getUniformLocation("uMeshMaskCorner"), shapes, co, 0));
        uniform(p, "uMeshMaskFeather", () -> GLES20.glUniform1fv(p.getUniformLocation("uMeshMaskFeather"), shapes, fe, 0));
        uniform(p, "uMeshMaskOp", () -> GLES20.glUniform1fv(p.getUniformLocation("uMeshMaskOp"), shapes, op, 0));
    }

    private static void uniform(@NonNull GlProgram p, @NonNull String name, @NonNull Runnable r) {
        try {
            r.run();
        } catch (RuntimeException ignored) {
            // Stripped by the driver; harmless.
        }
    }

    private static void set(@NonNull GlProgram p, @NonNull String name, float v) {
        try {
            p.setFloatUniform(name, v);
        } catch (RuntimeException ignored) {
            // Stripped by the driver; harmless.
        }
    }
}
