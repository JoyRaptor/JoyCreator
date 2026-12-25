package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.util.GlProgram;

import com.fadcam.ui.faditor.fx.FxCompiler;
import com.fadcam.ui.faditor.fx.FxInstance;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.fx.FxUniforms;

/**
 * An object's own effects inside an export shader that draws the object itself: the ONE statement for videos on top,
 * bent pictures, titles and sprites, as {@code PipGl} is for the preview.
 *
 * <p>Each of those four had a copy, and all four copies left out what the preview gives an effect (12-25): the time, the
 * picture's proportions and the size of a pixel (all read zero, so a pattern smeared into bars and a flash never
 * ended), the object's own space with its top up, and the transparency an effect returns (Burn Away burned nothing
 * away).</p>
 */
final class ObjectFx {

    private static final String VARYING = "varying vec2 vTexSamplingCoord;\n";
    /** The whole frame, bottom up: where a title, or anything drawn as a frame-sized picture, has its effects. */
    private static final float[] FRAME = {1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f};

    private ObjectFx() { }

    /** The one pass an object's shader can hold; an effect that samples around a pixel needs a layer (FxPreviewTier). */
    @Nullable
    private static FxCompiler.Pass fused(@Nullable FxStack stack) {
        if (stack == null || stack.active().isEmpty()) return null;
        for (FxCompiler.Pass p : FxCompiler.plan(stack).passes) if (!p.sampler) return p;
        return null;
    }

    /**
     * {@code shader} with the effects folded over the object's straight colour {@code sc} and its alpha {@code a}, just
     * before {@code anchor}. Without effects the shader comes back untouched.
     */
    @NonNull
    static String splice(@NonNull String shader, @Nullable FxStack stack, @NonNull String anchor) {
        FxCompiler.Pass fused = fused(stack);
        if (fused == null) return shader;
        String emitted = FxCompiler.emitGlsl(fused, 8);
        int mainAt = emitted.indexOf("void main()");
        if (mainAt < 0) return shader;
        // What the compiler declared ahead of its own main(), less what the shader already has.
        String decls = emitted.substring(0, mainAt)
                .replace("uniform sampler2D uTexSampler;\n", "")
                .replace("varying vec2 vFxUv;\n", "")
                .replace("precision mediump float;\n", "")
                .replace("precision highp float;\n", "");
        StringBuilder fold = new StringBuilder(
                "  vec3 fxAt = vec3(vTexSamplingCoord, 1.0);\n"
                + "  float fxW = dot(uFxW, fxAt);\n"
                + "  if (abs(fxW) < 0.0001) fxW = 0.0001;\n"
                + "  vec2 fxUv = vec2(dot(uFxX, fxAt), dot(uFxY, fxAt)) / fxW;\n"
                + "  vec4 fxc = vec4(sc, a);\n");
        for (FxInstance card : fused.cards) {
            fold.append("  fxc = fxBlendOver(fxc, fx").append(card.slot).append("(fxUv, fxc), ")
                    .append(FxCompiler.foldOpacityName(card)).append(", ")
                    .append(FxCompiler.foldBlendName(card)).append(");\n");
        }
        fold.append("  sc = fxc.rgb;\n  a = fxc.a;\n");
        return shader
                // The patterns hash with large numbers, which half precision cannot hold (a layer's effects are highp too).
                .replace("precision mediump float;\n", "precision highp float;\n")
                .replace(VARYING, VARYING + "uniform vec3 uFxX, uFxY, uFxW;\n" + decls)
                .replace(anchor, fold + anchor);
    }

    /**
     * This frame's values.
     *
     * @param space where the object lies ({@code Pip.frameToObject}), or null for effects laid over the whole frame
     */
    static void uniforms(@NonNull GlProgram program, @Nullable FxStack stack, long editorMs, int frameW, int frameH,
                         @Nullable float[] space) {
        FxCompiler.Pass pass = stack == null ? null : fused(stack.resolveAt(editorMs));
        if (pass == null) return;
        int w = Math.max(1, frameW), h = Math.max(1, frameH);
        float[] m = space == null ? FRAME : space;
        set(program, "uFxX", m[0], m[1], m[2]);
        set(program, "uFxY", m[3], m[4], m[5]);
        set(program, "uFxW", m[6], m[7], m[8]);
        set(program, FxCompiler.U_TEXEL, 1f / w, 1f / h);
        set(program, FxCompiler.U_ASPECT, (float) w / h);
        set(program, FxCompiler.U_TIME, editorMs / 1000f);
        for (FxUniforms.Value v : FxUniforms.forPass(pass)) set(program, v.name, v.data);
    }

    private static void set(@NonNull GlProgram program, @NonNull String name, @NonNull float... v) {
        try {
            if (v.length == 1) program.setFloatUniform(name, v[0]);
            else program.setFloatsUniform(name, v);
        } catch (RuntimeException ignored) {
            // The driver strips a value the effect does not read, and Media3 then does not know its name.
        }
    }
}
