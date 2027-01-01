package com.fadcam.ui.faditor.compositor;

import android.content.Context;
import com.fadcam.R;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.AttributeSet;
import android.view.Surface;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.effect.DefaultVideoFrameProcessor;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.fx.FxCompiler;
import com.fadcam.ui.faditor.fx.FxGlSource;
import com.fadcam.ui.faditor.fx.FxHistory;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.fx.FxUniforms;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.MaskSdf;
import com.fadcam.ui.faditor.motion.ItemMotionSampler;
import com.fadcam.ui.faditor.motion.MotionBreaks;
import com.fadcam.ui.faditor.motion.MotionShutter;
import com.fadcam.ui.faditor.motion.PreviewMotionClock;
import com.fadcam.ui.faditor.motion.RigidShutterPlan;
import com.fadcam.ui.faditor.motion.SweptBounds;
import com.fadcam.ui.faditor.motion.flow.FastFootageGatherGl;
import com.fadcam.ui.faditor.motion.flow.FastFootagePreviewOwner;
import com.fadcam.ui.faditor.motion.flow.LiveFlowGl;
import com.fadcam.ui.faditor.motion.flow.IndexedFootageMedia;
import com.fadcam.ui.faditor.motion.flow.PreviewIndexedFlow;
import com.fadcam.ui.faditor.motion.flow.FlowPairTexturesGl;
import com.fadcam.ui.faditor.motion.flow.HighFootageGatherGl;
import com.fadcam.ui.faditor.motion.flow.FootageTrailRings;
import com.fadcam.ui.faditor.motion.FootageTrailPlan;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * The LIVE adjustment-layer preview: decoder frames through the SAME effect chain the export
 * runs, on the phone's GPU, at any API level this app ships to.
 *
 * <p><b>Why this exists.</b> {@code AdjustmentPreviewController} previews through
 * {@code RenderEffect}, which is API 31, and AGSL {@code RuntimeShader}, which is API 33. That
 * was read as a hardware floor and it is not one — it is a floor on that one API. This project's
 * {@code minSdk} is 24 and its own sandbox device is a Note 9 on API 29 with an Adreno 630 doing
 * OpenGL ES 3.2, which runs these shaders without complaint. Two features in this same package
 * already proved it on that exact phone: {@link ChromaKeyTextureView} runs a live per-pixel key
 * on decoder frames, and {@code GlTransitionPreviewView} blends two live decoders. This is the
 * third, and the one that makes the editor honest — if it renders on export, it shows here.</p>
 *
 * <p><b>It cannot drift from the export.</b> Every fragment program is
 * {@link FxGlSource#fragment}, the identical text {@code AdjustmentLayerGlEffect} compiles, with
 * the identical {@link FxGlSource#KERNEL_HALF}. The pass loop below is the same loop: one program
 * per render, ping-pong FBOs between them, only the LAST render composites the grade back over
 * its own input by mask coverage and layer opacity. Nothing here re-states what an effect means;
 * if it did, this class would eventually lie, and a preview that lies is worse than none.</p>
 *
 * <p><b>The chain runs at VIDEO resolution, not view resolution</b>, and that is not an
 * efficiency note — it is correctness. Sampler effects offset by {@code uTexel}, so a blur of
 * radius 20 run over a 540-px-wide preview covers twice the picture it covers in a 1080-px
 * export. Rendering the chain video-sized and blitting the finished frame down to the view is the
 * only arrangement where the slider means the same thing in both places.</p>
 *
 * <p><b>Uniform lookups cannot throw here.</b> Drivers strip uniforms no code path reads, and the
 * export path had to guard every setter because media3's {@code GlProgram} resolves names against
 * the linked program and NPEs on a missing one. Raw {@code glGetUniformLocation} returns -1
 * instead, and {@code glUniform*} on -1 is a defined no-op — so the whole class of crash that the
 * first export A/B found does not exist on this path.</p>
 *
 * <p><b>Cost is opt-in.</b> Nothing constructs this view until a project actually has a live
 * adjustment layer with active effects. A project that never used one never allocates an EGL
 * context and renders through the ordinary {@code PlayerView} exactly as before.</p>
 */
public class FxPreviewTextureView extends TextureView
        implements TextureView.SurfaceTextureListener, SurfaceTexture.OnFrameAvailableListener {

    private static final String TAG = "FxPreviewGl";

    /**
     * How many overlay clips may be LIVE (their own decoder) in the composite at once.
     *
     * <p>This is a hardware limit dressed as a constant. Phones expose a small fixed number of
     * concurrent AVC/HEVC decoder instances — commonly 2–4 — and going past it fails at
     * codec-init rather than degrading, so the cap has to be conservative and the overflow has
     * to have somewhere to go. The Part-10 probe measured the Note 9 comfortably running THREE
     * simultaneous 1080p HEVC decoders; the master owns one, so two overlays is exactly that
     * budget and not a frame more. Every visible overlay beyond the cap keeps the cached-still
     * path that has always been there, which is a worse picture but never a black PiP.</p>
     *
     * <p>Raising it is this one number plus a device probe — the input array, the pool and the
     * plan all size themselves from here.</p>
     */
    public static final int MAX_LIVE_PIPS = 2;

    /**
     * Decoder frames arrive on an external-OES texture, but every effect body the compiler emits
     * reads a plain {@code sampler2D uTexSampler} — because that is what media3 hands the export.
     * Rather than teach the compiler a second sampler type, one staging pass copies OES into an
     * ordinary 2D texture and the entire chain downstream is then byte-identical to export's.
     * The decoder's transform matrix (rotation, crop, and on some devices a vertical flip) is
     * applied HERE, once, so no effect body ever has to know about it.
     */
    static final String STAGE_FRAGMENT =
            "#version 100\n"
            + "#extension GL_OES_EGL_image_external : require\n"
            + "precision mediump float;\n"
            + "varying vec2 vFxUv;\n"
            + "uniform samplerExternalOES uOesTexture;\n"
            + "uniform mat4 uTexMatrix;\n"
            + "uniform float uRotation;\n"
            + "uniform vec2 uMirror;\n"   // 1 where the decoded frame is read from its other end, once turned
            + "void main() {\n"
            // Rotate FIRST, into the decoder's own frame, then let uTexMatrix crop in that
            // space — the matrix describes the OES image as decoded, so cropping before
            // rotating would crop along the wrong axis.
            + "  vec2 s = vFxUv;\n"
            + "  if (uRotation > 269.0) s = vec2(1.0 - vFxUv.y, vFxUv.x);\n"
            + "  else if (uRotation > 179.0) s = vec2(1.0 - vFxUv.x, 1.0 - vFxUv.y);\n"
            + "  else if (uRotation > 89.0) s = vec2(vFxUv.y, 1.0 - vFxUv.x);\n"
            + "  s = mix(s, 1.0 - s, uMirror);\n"
            + "  vec2 uv = (uTexMatrix * vec4(s, 0.0, 1.0)).xy;\n"
            + "  gl_FragColor = texture2D(uOesTexture, uv);\n"
            + "}\n";

    /**
     * {@link #STAGE_FRAGMENT} with the base swapped from the decoder's OES texture to an uploaded
     * 2D bitmap — how an IMAGE master clip enters the chain.
     *
     * <p>An image never reaches the player, so {@code setVideoSurface} routing cannot show it and
     * the whole chain below was blind to it: an adjustment layer graded the video clips and left
     * the photo untouched, while the EXPORT graded both (image clips get the same
     * {@code videoEffects} list — {@code ExportManager.assembleClipVideoEffects}). This is the
     * sampler that closes that gap.</p>
     *
     * <p>Derived textually, for the reason {@link #PIP_STILL_FRAGMENT} is: the rotation branch and
     * everything downstream must stay one authority. Only the sampling differs — a {@code GLUtils}
     * upload is top-row-first where the OES decoder texture is not, so the still variant flips v
     * itself instead of running a decoder transform matrix. The caller passes rotation 0 for a
     * bitmap base (see {@code FxLivePreviewController}), which is also what export does: its
     * rotate/flip stage is gated on {@code isVideo}.</p>
     */
    private static final String STAGE_STILL_FRAGMENT = STAGE_FRAGMENT
            .replace("#extension GL_OES_EGL_image_external : require\n", "")
            .replace("uniform samplerExternalOES uOesTexture;", "uniform sampler2D uOesTexture;")
            .replace("vec2 uv = (uTexMatrix * vec4(s, 0.0, 1.0)).xy;",
                     "vec2 uv = vec2(s.x, 1.0 - s.y);");

    /**
     * Composite one PiP over the frame, in the MASTER frame's normalised space.
     *
     * <p>This is {@code OverlayVideoPreviewView.applyTransform}'s maths, moved into a shader.
     * There it is a chain of View properties — scale, rotation, alpha, translation on a box
     * fit-sized into the video content rect. Here the same numbers place a quad, because a PiP
     * has to BE in this chain for an adjustment layer above it to grade it, which is what the
     * export does ({@code BlendModeGlEffect} at ExportManager:2723, adjustment layers at :2789).
     * A PiP left as a sibling View can only ever be drawn over the graded result.</p>
     *
     * <p><b>Rotation is aspect-corrected.</b> The View rotates in SCREEN space; normalised uv is
     * not square, so rotating it directly would shear the PiP. Multiplying x by the aspect before
     * the rotation and dividing after is what keeps a rotated PiP rectangular.</p>
     */
    private static final String PIP_FRAGMENT =
            "#version 100\n"
            + "#extension GL_OES_EGL_image_external : require\n"
            + "precision mediump float;\n"
            + "varying vec2 vFxUv;\n"
            + "uniform sampler2D uTexSampler;\n"       // the frame so far
            + "uniform samplerExternalOES uPipTexture;\n"
            + "uniform mat4 uPipTexMatrix;\n"
            + "uniform vec2 uPipCentre;\n"
            + "uniform vec2 uPipHalf;\n"
            + "uniform float uPipCos;\n"
            + "uniform float uPipSin;\n"
            + "uniform float uPipAspect;\n"
            + "uniform float uPipAlpha;\n"
            + "uniform float uPipRotation;\n"
            + "uniform float uPipBlend;\n"
            // 1 = the picture's colour is PREMULTIPLIED (a Canvas drawn into a Surface or a GLUtils upload
            // of the export's text frame), 0 = straight colour. Unset reads 0, the old maths.
            + "uniform float uPipPremul;\n"
            + "uniform float uPipMaskOn;\n"
            // ONE SLOT PER PACKED SHAPE. __MASKN__ is substituted with this object's shape
            // count by pipFragment, so a single-mask object compiles the identical shader it
            // always did (arrays of one, no loop cost) while an 8-shape mask finally previews
            // as all eight — the export's Path.op fold has always applied every one of them.
            + "uniform vec4 uPipMaskGeo[__MASKN__];\n"
            + "uniform vec2 uPipMaskRot[__MASKN__];\n"
            + "uniform float uPipMaskCorner[__MASKN__];\n"
            + "uniform float uPipMaskFeather[__MASKN__];\n"
            + "uniform float uPipMaskOp[__MASKN__];\n"
            + "uniform float uPipMaskInvert;\n"
            // MaskAids: the least the mask may hide the object to while its Mask tab is open (0 otherwise, and
            // always 0 in the film, which has no such uniform).
            + "uniform float uPipMaskFaint;\n"
            + "uniform vec2 uPipTexel;\n"
            + "uniform float uMatteOn;\n"
            + "uniform sampler2D uMatteSampler;\n"
            + "uniform vec2 uMatteCentre;\n"
            + "uniform vec2 uMatteHalf;\n"
            + "uniform float uMatteCos;\n"
            + "uniform float uMatteSin;\n"
            + "uniform float uMatteAspect;\n"
            + com.fadcam.ui.faditor.model.BlendModes.glslBlendFnWithModeParam()
            + com.fadcam.ui.faditor.model.MaskSdf.GLSL_MASK_FN
            + "void main() {\n"
            + "  vec4 base = texture2D(uTexSampler, vFxUv);\n"
            + "  vec2 p = vFxUv - uPipCentre;\n"
            + "  p.x *= uPipAspect;\n"
            + "  vec2 r = vec2(p.x * uPipCos + p.y * uPipSin,\n"
            + "               -p.x * uPipSin + p.y * uPipCos);\n"
            + "  r.x /= uPipAspect;\n"
            + "  vec2 q = r / uPipHalf;\n"              // -1..1 inside the PiP box
            + "  gl_FragColor = base;\n"
            + "  if (abs(q.x) <= 1.0 && abs(q.y) <= 1.0) {\n"
            + "    vec2 uv = q * 0.5 + 0.5;\n"
            + "    vec2 s = (uPipTexMatrix * vec4(uv, 0.0, 1.0)).xy;\n"
            + "    vec4 src = texture2D(uPipTexture, s);\n"
            // BLEND MODE and MASK, as the export composites them. Without these, adding an
            // adjustment layer silently REMOVED a PiP blend mode and mask from the preview:
            // the sibling View that used to draw them had handed its pixels to this chain,
            // and this chain did not know about either. One lie fixed with another.
            + "    float cover = 1.0;\n"
            + "    if (uPipMaskOn > 0.5) {\n"
            + "      vec2 frame = vec2(1.0) / uPipTexel;\n"
            // The fold is MaskSdf.coverage's, shape for shape: seed with the first, then
            // union/difference/intersect as MaskFold ordered them. Constant loop bound (no
            // break, no dynamic index) so GLSL ES 1.00 accepts it on every driver.
            + "      float inside = 0.0;\n"
            + "      for (int i = 0; i < __MASKN__; i++) {\n"
            + "        float sd = fxShapeSd(vFxUv, frame, uPipMaskGeo[i],\n"
            + "                             uPipMaskRot[i], uPipMaskCorner[i]);\n"
            + "        float c = fxCoverageOf(sd, uPipMaskFeather[i]);\n"
            + "        if (i == 0) inside = c;\n"
            + "        else if (uPipMaskOp[i] > 1.5) inside = min(inside, c);\n"
            + "        else if (uPipMaskOp[i] > 0.5) inside = min(inside, 1.0 - c);\n"
            + "        else inside = max(inside, c);\n"
            + "      }\n"
            // HOLE BY DEFAULT — see fxMaskCover in MaskSdf.GLSL_MASK_FN, the single
            // statement of this policy shared by all three GL consumers.
            + "      cover = max(fxMaskCover(inside, uPipMaskInvert), uPipMaskFaint);\n"
            + "    }\n"
            + "    if (uMatteOn > 0.5) {\n"
            + "      vec2 mp = vFxUv - uMatteCentre;\n"
            + "      mp.x *= uMatteAspect;\n"
            + "      vec2 mr = vec2(mp.x * uMatteCos + mp.y * uMatteSin,\n"
            + "               -mp.x * uMatteSin + mp.y * uMatteCos);\n"
            + "      mr.x /= uMatteAspect;\n"
            + "      vec2 mq = mr / uMatteHalf;\n"
            + "      vec4 mt = vec4(0.0);\n"
            + "      if (abs(mq.x) <= 1.0 && abs(mq.y) <= 1.0) {\n"
            + "        vec2 muv = mq * 0.5 + 0.5;\n"
            + "        mt = texture2D(uMatteSampler, vec2(muv.x, 1.0 - muv.y));\n"
            + "      }\n"
            + "      vec3 mc = mt.rgb / max(mt.a, 0.001);\n"
            + "      float luma = dot(mc, vec3(0.299, 0.587, 0.114)) * mt.a;\n"
            + "      cover *= clamp(luma, 0.0, 1.0);\n"
            + "    }\n"
            // STU-1g: premultiplied colour mixed in by its alpha again came out darker than the ink (faint
            // letters of an entrance and every soft glow nearly black in the export, light on screen).
            + "    vec3 srcRgb = uPipPremul > 0.5 ? src.rgb / max(src.a, 0.001) : src.rgb;\n"
            + "    vec3 blended = blendPix(base.rgb, srcRgb, uPipBlend);\n"
            + "    float amt = clamp(uPipAlpha * src.a * cover, 0.0, 1.0);\n"
            + "    gl_FragColor = vec4(mix(base.rgb, blended, amt), base.a);\n"
            + "  }\n"
            + "}\n";

    /**
     * {@link #PIP_FRAGMENT} with the PiP source swapped from the decoder's OES texture to an
     * uploaded 2D still frame — how every visible PiP BELOW the live one is composited.
     * Derived textually so the blend/mask maths can never drift between the two variants; only
     * the sampling differs: a {@code GLUtils} upload is top-row-first, so the still variant
     * flips v itself rather than running a decoder transform matrix.
     */
    private static final String PIP_STILL_FRAGMENT = PIP_FRAGMENT
            .replace("#extension GL_OES_EGL_image_external : require\n", "")
            .replace("uniform samplerExternalOES uPipTexture;", "uniform sampler2D uPipTexture;")
            .replace("vec2 s = (uPipTexMatrix * vec4(uv, 0.0, 1.0)).xy;",
                     "vec2 s = vec2(uv.x, 1.0 - uv.y);");

    /**
     * SPEC E mesh-stamp composite: {@link #PIP_STILL_FRAGMENT} sampling a frame-sized stamp FBO
     * instead of a {@code GLUtils} bitmap. Derived textually so blend/mask/key/FX maths can never
     * drift; only the sampling differs: an FBO texture is bottom-up (like the OES picture and the
     * ping-pong targets, all sampled without a flip), while a bitmap upload is top-row-first
     * (sampled with {@code 1-y}). An unmeshed object never compiles this string.
     */
    private static final String PIP_MESH_FRAGMENT = PIP_STILL_FRAGMENT
            .replace("vec2 s = vec2(uv.x, 1.0 - uv.y);",
                     "vec2 s = uv;");

    /**
     * The CLIP CROP pass: keep only {@code uCropSrc}'s sub-rectangle of the staged frame and
     * fit-centre it into this target, transparent outside.
     *
     * <p><b>Fit-centred, not stretched, and that is not a style choice.</b> media3's
     * {@code Crop} is a MatrixTransformation whose {@code configure} returns a Size scaled by
     * the crop fractions — the exported frame IS the crop region at its own aspect, which the
     * trailing {@code Presentation(LAYOUT_SCALE_TO_FIT)} then letterboxes onto the canvas
     * (bytecode-verified against media3-effect 1.8.0, 2026-08-25). Reproducing the stretch
     * instead would distort exactly the crops whose aspect differs from the source — most of
     * them, given the preset table.</p>
     *
     * <p>{@code uCropSrc}/{@code uCropDst} are rects as x0,y0,w,h in bottom-up uv space,
     * precomputed per frame on the caller side so the shader stays one comparison and one mix.
     * Runs BEFORE the grade — the export chain orders rotate → crop → grade, and grading the
     * letterbox bars black-on-grade would tint them.</p>
     */
    private static final String CROP_FRAGMENT =
            "#version 100\n"
            + "precision mediump float;\n"
            + "varying vec2 vFxUv;\n"
            + "uniform sampler2D uTexSampler;\n"
            + "uniform vec4 uCropSrc;\n"
            + "uniform vec4 uCropDst;\n"
            + "void main() {\n"
            + "  if (vFxUv.x < uCropDst.x || vFxUv.x > uCropDst.x + uCropDst.z\n"
            + "      || vFxUv.y < uCropDst.y || vFxUv.y > uCropDst.y + uCropDst.w) {\n"
            + "    gl_FragColor = vec4(0.0);\n"
            + "    return;\n"
            + "  }\n"
            + "  float sx = clamp((vFxUv.x - uCropDst.x) / max(uCropDst.z, 0.0001), 0.0, 1.0);\n"
            + "  float sy = clamp((vFxUv.y - uCropDst.y) / max(uCropDst.w, 0.0001), 0.0, 1.0);\n"
            + "  gl_FragColor = texture2D(uTexSampler,\n"
            + "      vec2(uCropSrc.x + sx * uCropSrc.z, uCropSrc.y + sy * uCropSrc.w));\n"
            + "}\n";

    /**
     * THE CLIP FADE: scale the base picture's RGB by the clip's opacity envelope times its
     * master fade-knob factor. One full-frame pass, run ONLY when that product is below 1.
     *
     * <p>RGB ONLY, alpha untouched - the picture fades to BLACK, not to transparent. That is
     * what the exported file shows: {@code OpacityExportShaderProgram} scales RGB and alpha
     * together, the H.264 encoder then discards alpha, and the RGB that lands in the frame is
     * exactly {@code c.rgb * o} - these same numbers. Scaling alpha here instead would make the
     * darkening depend on what sits UNDER the picture in the composite and on how every later
     * pass treats the alpha channel, and the owner wants the clip to darken toward the black
     * backdrop rather than reveal the layers beneath it. It also leaves the letterbox bars
     * {@link #stageViewport} and {@link #drawCrop} clear to transparent exactly as transparent
     * as they were (rgb 0 x o is still 0, alpha 0 is untouched).</p>
     */
    private static final String PICTURE_ALPHA_FRAGMENT =
            "#version 100\n"
            + "precision mediump float;\n"
            + "varying vec2 vFxUv;\n"
            + "uniform sampler2D uTexSampler;\n"
            + "uniform float uPictureAlpha;\n"
            + "void main() {\n"
            + "  vec4 c = texture2D(uTexSampler, vFxUv);\n"
            + "  gl_FragColor = vec4(c.rgb * uPictureAlpha, c.a);\n"
            + "}\n";

    /**
     * GL pilot: composite a full-frame rasterised Canvas layer (layer_image_overlay) over
     * the frame so far. Top-row-first upload flips v, so sample with 1.0 - y like the
     * still variant. Simple alpha-over; no blend/mask in this pilot — the Canvas already
     * baked per-item opacity/position into the bitmap. This is the convergence path that
     * would make promote rules deletable if cheap enough.
     */
    private static final String LAYER_FRAGMENT =
            "#version 100\n"
            + "precision mediump float;\n"
            + "varying vec2 vFxUv;\n"
            + "uniform sampler2D uBaseSampler;\n"
            + "uniform sampler2D uLayerSampler;\n"
            + "void main() {\n"
            + "  vec4 base = texture2D(uBaseSampler, vFxUv);\n"
            + "  vec4 layer = texture2D(uLayerSampler, vec2(vFxUv.x, 1.0 - vFxUv.y));\n"
            + "  gl_FragColor = vec4(mix(base.rgb, layer.rgb, layer.a), max(base.a, layer.a));\n"
            + "}\n";

    /**
     * STU-5i: a cross-dissolve paused or playing while this chain owns the picture. The incoming
     * clip's frame (top-row-first upload, so v flips) is fit-centred into the frame by
     * {@code uFit} (the share of the frame it covers on each axis; transparent outside) and mixed
     * over the outgoing picture by {@code uMix}, before anything composites on top: the export
     * blends the two clips first and runs the layers above over the blend.
     */
    private static final String DISSOLVE_FRAGMENT =
            "#version 100\n"
            + "precision mediump float;\n"
            + "varying vec2 vFxUv;\n"
            + "uniform sampler2D uBaseSampler;\n"
            + "uniform sampler2D uInSampler;\n"
            + "uniform vec2 uFit;\n"
            + "uniform float uMix;\n"
            + "void main() {\n"
            + "  vec4 base = texture2D(uBaseSampler, vFxUv);\n"
            + "  vec2 uv = (vFxUv - 0.5) / uFit + 0.5;\n"
            + "  vec4 inc = vec4(0.0);\n"
            + "  if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThanEqual(uv, vec2(1.0))))\n"
            + "    inc = texture2D(uInSampler, vec2(uv.x, 1.0 - uv.y));\n"
            + "  gl_FragColor = mix(base, inc, uMix);\n"
            + "}\n";

    /** Full-frame quad in clip space — the same bounds media3 feeds {@code aFramePosition}. */
    private static final float[] QUAD = {
            -1f, -1f, 0f, 1f,
             1f, -1f, 0f, 1f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 0f, 1f,
    };

    public interface SurfaceListener {
        /** Fires on the MAIN thread once a decoder-facing surface exists. */
        void onFxInputSurfaceReady(@NonNull Surface surface);
        /** Fires on the MAIN thread when the surface goes away and the player must let go. */
        void onFxInputSurfaceLost();
        /** Fires on the MAIN thread with this view's first frame on screen since it was last shown. */
        default void onFxFirstFrame() { }
        /**
         * A PiP decoder's surface. Slot 0 is published alongside the master's; the rest only
         * once someone asks for them ({@link #requestPipInputs}), so a project that never
         * stacks two overlay videos never allocates the second input at all.
         */
        default void onFxPipSurfaceReady(@NonNull Surface surface, int slot) { }

        /**
         * The effect stack could not be compiled or linked on THIS device, so the frame is
         * passing through ungraded. Fires on the MAIN thread, ONCE per failing stack.
         *
         * <p>This exists because the alternative was a log line. A gradient card declares around
         * 35 uniform vectors; GL ES 2.0's guaranteed floor is 16, and while the Note 9 links it
         * happily, a weaker driver can refuse. The user's experience of that was an effect that
         * simply did nothing — no error, no clue, and nothing to distinguish it from an effect
         * they had misconfigured. A message naming the device's actual limit is the difference
         * between "this app is broken" and "this effect is too big for this phone".</p>
         */
        default void onFxShaderUnavailable(@NonNull String reason) { }
    }

    record AuthoredMeshSource(com.fadcam.ui.faditor.sprite.SpriteOverlayItem item,
                              @Nullable AuthoredSpriteMeshExposure shutter,
                              List<com.fadcam.ui.faditor.sprite.SpriteOverlayView.MotionCell> cells,
                              long pieceStartUs, long pieceEndUs) {
        @Nullable com.fadcam.ui.faditor.sprite.SpriteOverlayView.MotionCell cellAt(long editorUs) {
            for (var cell : cells) {
                var window = cell.window();
                if (window != null && editorUs >= window.startUs() && editorUs < window.endUs()
                        && !cell.bitmap().isRecycled()) return cell;
            }
            return null;
        }
    }

    /**
     * SPEC E mesh stamp inputs — one immutable snapshot per frame per bent image, built on the
     * MAIN thread (see {@code FxLivePreviewController}) and read on the GL thread. All placement
     * normalized top-left 0..1 (model space); matrices are built inside {@link MeshStampGl} via
     * {@code MeshPlacement} — the single authority both renderers share. The spec copy is deep
     * (never the live model) so a drag racing the draw cannot tear a pose.
     */
    public static final class MeshInputs {
        @NonNull final com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec spec;
        final long localMs;
        final float cx, cy, wNorm, hNorm;
        final float pivOffX, pivOffY;
        final boolean applyPivot;
        final float rotDeg;
        final float presetScaleX, presetScaleY, presetDx, presetDy;
        final float alpha, reveal;
        @Nullable final float[] cornerPin8;
        /**
         * SPEC H mirror signs from {@code TextOverlayItem.mirrorSignX/Y} (+1/-1) — the model's
         * ONE shared definition, read once on the main thread. The stamp shader applies them;
         * (1,1) draws exactly what shipped.
         */
        final float mirrorX, mirrorY;
        @Nullable final AuthoredMeshSource authored;
        MeshInputs(@NonNull com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec spec, long localMs,
                   float cx, float cy, float wNorm, float hNorm,
                   float pivOffX, float pivOffY, boolean applyPivot, float rotDeg,
                   float presetScaleX, float presetScaleY, float presetDx, float presetDy,
                   float alpha, float reveal, @Nullable float[] cornerPin8,
                   float mirrorX, float mirrorY, @Nullable AuthoredMeshSource authored) {
            this.spec = spec;
            this.localMs = localMs;
            this.cx = cx; this.cy = cy; this.wNorm = wNorm; this.hNorm = hNorm;
            this.pivOffX = pivOffX; this.pivOffY = pivOffY; this.applyPivot = applyPivot;
            this.rotDeg = rotDeg;
            this.presetScaleX = presetScaleX; this.presetScaleY = presetScaleY;
            this.presetDx = presetDx; this.presetDy = presetDy;
            this.alpha = alpha; this.reveal = reveal;
            this.cornerPin8 = cornerPin8 == null ? null : cornerPin8.clone();
            this.mirrorX = mirrorX < 0f ? -1f : 1f;
            this.mirrorY = mirrorY < 0f ? -1f : 1f;
            this.authored = authored;
        }
    }

    /**
     * One picture-in-picture clip, resolved to where it sits on the master frame.
     *
     * <p>Built on the main thread from the same {@code KeyframeSet} evaluation
     * {@code OverlayVideoPreviewView} uses to position its View, so the GL composite and the
     * gesture layer cannot disagree about where the PiP is.</p>
     */
    public static final class Pip {
        final float cx, cy, halfW, halfH, rotationDeg, alpha;
        /** The picture's colour is premultiplied by its alpha (see {@code uPipPremul}); set by {@link #premultipliedPicture}. */
        boolean premultiplied;
        /** The colour table of a small video's look, drawn before anything else is done with its picture; null for none. */
        @Nullable com.fadcam.ui.faditor.effects.LookTablePass.Look look;
        /** Playhead seconds, for time-driven object effects. */
        final float timeSec;
        /** Blend mode index and mask packing, so the composite matches the export's. */
        final float blendMode;
        final boolean maskOn, maskInvert;
        @NonNull final float[] maskGeo;
        /**
         * The packed mask, split into the per-shape uniform arrays {@link #drawPip} uploads.
         *
         * <p><b>Every shape, not just the first.</b> {@code MaskSdf.packShapes} has always
         * packed up to {@link MaskSdf#MAX_SHAPES}, and the export's Canvas fold applies all of
         * them; the composite uploaded {@code maskGeo[0..7]} — shape ZERO — so a two-rectangle
         * mask previewed as one rectangle and rendered as two. Split here, on the main thread,
         * because doing it per frame on the GL thread would allocate five arrays per PiP per
         * frame for a value that cannot change between syncs.</p>
         */
        final int maskShapes;
        @NonNull final float[] maskGeo4;      // cx, cy, w, h
        @NonNull final float[] maskRot2;      // cos, sin
        @NonNull final float[] maskCorner;
        @NonNull final float[] maskFeather;
        /** {@code MaskFold} ordinals as floats — the shader has no integer uniforms here. */
        @NonNull final float[] maskOpCodes;
        /** The clip this PiP draws — keys the GL-side still-texture cache. */
        @NonNull final String clipId;
        /**
         * The frame to composite when this PiP is NOT the live decoder's clip: a cached still,
         * uploaded to a plain 2D texture on the GL thread. Null marks the live PiP, whose
         * pixels arrive on the OES surface.
         *
         * <p>The reference crosses threads safely ONLY because the stills cache never recycles
         * a bitmap while this chain might be uploading it — retired bitmaps are freed on the GL
         * thread itself ({@link #stillTrash}). Never publish a bitmap another owner recycles.</p>
         */
        @Nullable final android.graphics.Bitmap still;
        /**
         * Which live decoder input this PiP's pixels arrive on, when {@link #still} is null.
         * Slot 0 is the one input that has always existed; higher slots exist only while a
         * project genuinely stacks overlay videos. Meaningless for a still-backed PiP.
         */
        final int liveSlot;
        /**
         * The object's OWN effect stack, fused into one pass — or null when it has none.
         *
         * <p>Per-object FX were read by nothing in this package until now: only
         * {@code BlendModeGlEffect} (export) and {@code TextFxGlEffect} consumed them, so an
         * effect put on a PiP rendered on export and was invisible in the editor. "I don't see
         * anything that's working in a video layer" was exactly right.</p>
         *
         * <p>ONE FUSED PASS, matching export. {@code BlendModeGlEffect} splices the first
         * non-sampler pass into its compositing shader and skips the rest; previewing more than
         * export can render would be a new lie in the other direction.</p>
         */
        @Nullable final FxCompiler.Pass fused;
        @NonNull final List<FxUniforms.Value> fxUniforms;
        @NonNull final String fxKey;
        /**
         * Whether this object's composite shader carries the two EXTRAS an image overlay needs
         * and a PiP does not: the chroma key, and the entrance preset's wipe reveal.
         *
         * <p>A flag rather than "always compile them in", because the shader text is the program
         * cache key: leaving it off reproduces the PiP composite BYTE FOR BYTE, so nothing about
         * an existing PiP — including its uniform-vector budget, which the gradient card already
         * pushes near GL ES 2.0's guaranteed floor — changes because images arrived.</p>
         */
        final boolean extras;
        /** Packed by {@code ChromaKey}, the same authority the export effect reads. */
        @NonNull final float[] keyColor;
        @NonNull final float[] keyParams;
        /**
         * MASK_WIPE's reveal, 0..1 across the object's own box — 1 means "all of it". The Canvas
         * renderers express this as a {@code clipRect} in the item's local space, which is what
         * {@code q} already is here, so the shader needs one comparison rather than a geometry
         * change (narrowing the box would STRETCH the picture instead of uncovering it).
         */
        final float revealFrac;
        /**
         * CORNER PIN, as the INVERSE homography the fragment stage needs — null when this object
         * is not pinned, which is every PiP and every unpinned image.
         *
         * <p><b>Why an inverse map and not a warped quad.</b> This shader finds the picture by
         * inverse-mapping the fragment: subtract the centre, unrotate, divide by the half-extents.
         * The honest-looking alternative is real geometry — a two-triangle quad at the four pinned
         * corners with straight UVs — and it was rejected for three specific costs, not for taste.
         * (1) It needs PERSPECTIVE-CORRECT interpolation: a homography is not affine, so linearly
         * interpolated UVs across two triangles produce the classic diagonal seam, and fixing it
         * means solving the diagonal-intersection weights and smuggling them through
         * {@code gl_Position.w}. (2) The composite ping-pongs into a target that nothing else
         * writes, so a quad covering only the picture would leave every other pixel of the frame
         * holding the PREVIOUS frame's garbage — it would need a full-frame copy pass first, i.e.
         * a second draw per pinned image anyway. (3) It needs a per-object vertex buffer and a
         * second vertex shader, in the one place five other lanes are editing.</p>
         *
         * <p><b>And the inverse is not expensive.</b> The inverse of a 3x3 homography is another
         * 3x3 homography — {@code Matrix.invert} solves it ONCE on the main thread — so the
         * per-fragment cost is one mat3 multiply and one divide, against the existing two
         * multiplies. Nothing is iterated and nothing is solved per pixel.</p>
         *
         * <p>Nine floats, COLUMN-major, because {@code glUniformMatrix3fv} must be called with
         * {@code transpose = false} on GL ES 2.0 (ES 2.0 rejects a true transpose flag outright),
         * while {@code Matrix.getValues} hands back row-major. The transposition is done in
         * {@link #pinUniforms} rather than in the shader.</p>
         */
        @Nullable final float[] pinInv;
        /**
         * The remap from this object's PADDED box into its own unit rect: {@code d = uv * zw +
         * xy}, i.e. {@code {-exX, -exY, 1 + 2exX, 1 + 2exY}}.
         *
         * <p>A pulled corner lands OUTSIDE the picture's rectangle, so the quad the shader tests
         * against is grown by the largest excursion on every side — the same inflation
         * {@code TextOverlayLayer} performs on the {@code CornerPinImageView}'s bounds, and for
         * the identical reason: without it the pinned corner is simply clipped off. Growing it
         * symmetrically about the centre is what keeps the rotation pivot where it was.</p>
         */
        @Nullable final float[] pinPad;
        /** Track matte: luma of matte peer becomes this clip's alpha (B3). Reuses same math as export. */
        final boolean matteOn;
        @Nullable final String matteClipId;
        @Nullable final android.graphics.Bitmap matteStill;
        final float matteCx, matteCy, matteHalfW, matteHalfH, matteRotationDeg;
        /**
         * SPEC E mesh: stamp inputs snapshot (null = ordinary flat path). Built on the main thread
         * by {@code FxLivePreviewController}; read on the GL thread. The spec inside is a deep copy.
         */
        @Nullable final MeshInputs mesh;
        /**
         * SPEC E mesh composite flag: true for the synthetic identity Pip that composites a stamp
         * (frame-sized FBO, no flip). Picks {@link #PIP_MESH_FRAGMENT}; an unmeshed object never
         * sets it so its program string is character-for-character what shipped.
         */
        final boolean meshComposite;

        public Pip(float cx, float cy, float halfW, float halfH, float rotationDeg, float alpha,
                   @Nullable FxCompiler.Pass fused,
                   @NonNull List<FxUniforms.Value> fxUniforms, @NonNull String fxKey,
                   float timeSec, float blendMode, boolean maskOn, boolean maskInvert,
                   @NonNull float[] maskGeo,
                   @NonNull String clipId, @Nullable android.graphics.Bitmap still,
                   int liveSlot,
                   boolean extras, @NonNull float[] keyColor, @NonNull float[] keyParams,
                   float revealFrac) {
            this(cx, cy, halfW, halfH, rotationDeg, alpha, fused, fxUniforms, fxKey, timeSec, blendMode, maskOn, maskInvert, maskGeo, clipId, still, liveSlot, extras, keyColor, keyParams, revealFrac, false, null, null, 0f, 0f, 0f, 0f, 0f);
        }

        public Pip(float cx, float cy, float halfW, float halfH, float rotationDeg, float alpha,
                   @Nullable FxCompiler.Pass fused,
                   @NonNull List<FxUniforms.Value> fxUniforms, @NonNull String fxKey,
                   float timeSec, float blendMode, boolean maskOn, boolean maskInvert,
                   @NonNull float[] maskGeo,
                   @NonNull String clipId, @Nullable android.graphics.Bitmap still,
                   int liveSlot,
                   boolean extras, @NonNull float[] keyColor, @NonNull float[] keyParams,
                   float revealFrac,
                   boolean matteOn, @Nullable String matteClipId, @Nullable android.graphics.Bitmap matteStill,
                   float matteCx, float matteCy, float matteHalfW, float matteHalfH, float matteRotationDeg) {
            this(cx, cy, halfW, halfH, rotationDeg, alpha, fused, fxUniforms, fxKey, timeSec,
                    blendMode, maskOn, maskInvert, maskGeo, clipId, still, liveSlot, extras,
                    keyColor, keyParams, revealFrac, matteOn, matteClipId, matteStill,
                    matteCx, matteCy, matteHalfW, matteHalfH, matteRotationDeg,
                    new float[Math.max(1, maskGeo.length / MaskSdf.FLOATS_PER_SHAPE)],
                    null, null, null, false);
        }

        /**
         * The full constructor, with the per-shape boolean OPS the fold needs. The overload
         * above defaults them to UNION so the pre-existing signature keeps working; every path
         * that actually has a {@code CompositingSpec} comes through {@link #build}, which asks
         * {@code MaskSdf.packOps} for the real ones.
         */
        private Pip(float cx, float cy, float halfW, float halfH, float rotationDeg, float alpha,
                   @Nullable FxCompiler.Pass fused,
                   @NonNull List<FxUniforms.Value> fxUniforms, @NonNull String fxKey,
                   float timeSec, float blendMode, boolean maskOn, boolean maskInvert,
                   @NonNull float[] maskGeo,
                   @NonNull String clipId, @Nullable android.graphics.Bitmap still,
                   int liveSlot,
                   boolean extras, @NonNull float[] keyColor, @NonNull float[] keyParams,
                   float revealFrac,
                   boolean matteOn, @Nullable String matteClipId, @Nullable android.graphics.Bitmap matteStill,
                   float matteCx, float matteCy, float matteHalfW, float matteHalfH, float matteRotationDeg,
                   @NonNull float[] maskOpCodes,
                   @Nullable float[] pinInv, @Nullable float[] pinPad,
                   @Nullable MeshInputs mesh, boolean meshComposite) {
            this.pinInv = pinInv;
            this.pinPad = pinPad;
            int n = Math.max(1, Math.min(MaskSdf.MAX_SHAPES,
                    maskGeo.length / MaskSdf.FLOATS_PER_SHAPE));
            this.maskShapes = n;
            this.maskGeo4 = new float[n * 4];
            this.maskRot2 = new float[n * 2];
            this.maskCorner = new float[n];
            this.maskFeather = new float[n];
            this.maskOpCodes = new float[n];
            for (int i = 0; i < n; i++) {
                int o = i * MaskSdf.FLOATS_PER_SHAPE;
                maskGeo4[i * 4] = maskGeo[o];
                maskGeo4[i * 4 + 1] = maskGeo[o + 1];
                maskGeo4[i * 4 + 2] = maskGeo[o + 2];
                maskGeo4[i * 4 + 3] = maskGeo[o + 3];
                maskRot2[i * 2] = maskGeo[o + 4];
                maskRot2[i * 2 + 1] = maskGeo[o + 5];
                maskCorner[i] = maskGeo[o + 6];
                maskFeather[i] = maskGeo[o + 7];
                this.maskOpCodes[i] = i < maskOpCodes.length ? maskOpCodes[i] : 0f;
            }
            this.extras = extras;
            this.keyColor = keyColor;
            this.keyParams = keyParams;
            this.revealFrac = revealFrac;
            this.cx = cx;
            this.cy = cy;
            this.halfW = halfW;
            this.halfH = halfH;
            this.rotationDeg = rotationDeg;
            this.alpha = alpha;
            this.fused = fused;
            this.fxUniforms = fxUniforms;
            this.fxKey = fxKey;
            this.timeSec = timeSec;
            this.blendMode = blendMode;
            this.maskOn = maskOn;
            this.maskInvert = maskInvert;
            this.maskGeo = maskGeo;
            this.clipId = clipId;
            this.still = still;
            this.liveSlot = Math.max(0, Math.min(MAX_LIVE_PIPS - 1, liveSlot));
            this.matteOn = matteOn;
            this.matteClipId = matteClipId;
            this.matteStill = matteStill;
            this.matteCx = matteCx;
            this.matteCy = matteCy;
            this.matteHalfW = matteHalfW;
            this.matteHalfH = matteHalfH;
            this.matteRotationDeg = matteRotationDeg;
            this.mesh = mesh;
            this.meshComposite = meshComposite;
        }

        /**
         * SPEC E: copy carrying a mesh stamp snapshot. The spec inside {@code mi} is already a
         * deep copy owned by this Pip; the GL thread never touches the live model.
         */
        @NonNull
        public Pip withMesh(@NonNull MeshInputs mi) {
            return new Pip(cx, cy, halfW, halfH, rotationDeg, alpha, fused, fxUniforms, fxKey, timeSec,
                    blendMode, maskOn, maskInvert, maskGeo, clipId, still, liveSlot, extras,
                    keyColor, keyParams, revealFrac, matteOn, matteClipId, matteStill,
                    matteCx, matteCy, matteHalfW, matteHalfH, matteRotationDeg,
                    maskOpCodes, pinInv, pinPad, mi, false).withLook(look);
        }

        /** This picture with a look (see {@link #look}). */
        @NonNull
        Pip withLook(@Nullable com.fadcam.ui.faditor.effects.LookTablePass.Look l) {
            look = l;
            return this;
        }

        /**
         * What is left to draw once {@link LookedPicture} has put the picture through its table: the same place, mask, effects, blend and
         * matte. The key is done, and the picture lies bottom row first like a stamp, so the stamp's program reads it.
         */
        @NonNull
        Pip afterLook() {
            return new Pip(cx, cy, halfW, halfH, rotationDeg, alpha, fused, fxUniforms, fxKey, timeSec,
                    blendMode, maskOn, maskInvert, maskGeo, clipId, still, liveSlot, false,
                    keyColor, keyParams, 1f, matteOn, matteClipId, matteStill,
                    matteCx, matteCy, matteHalfW, matteHalfH, matteRotationDeg,
                    maskOpCodes, null, null, null, true).premultipliedPicture();
        }

        /**
         * SPEC E: synthetic identity Pip compositing a frame-sized stamp. Same mask/blend/key/FX
         * as the source item, but centred full-frame with alpha/reveal baked already in the stamp
         * (1,1 here avoids doubling). Picks {@link #PIP_MESH_FRAGMENT} (FBO sampling, no flip).
         */
        @NonNull
        public Pip meshCompositePip() {
            return new Pip(0.5f, 0.5f, 0.5f, 0.5f, 0f, 1f, fused, fxUniforms, fxKey, timeSec,
                    blendMode, maskOn, maskInvert, maskGeo, clipId, still, liveSlot, extras,
                    keyColor, keyParams, 1f, false, null, null,
                    0f, 0f, 0f, 0f, 0f,
                    maskOpCodes, null, null, null, true);
        }

        /**
         * The map from a place in the frame (0..1, bottom up) to the place in this object that its effects read there,
         * as nine numbers row by row (divide by the third row): the {@code uv} the composite shader works out itself
         * from {@code uPipCentre}, {@code uPipHalf}, the turn and the pin. For the export's own object shaders.
         */
        @NonNull
        public float[] frameToObject(float frameAspect) {
            double turn = Math.toRadians(rotationDeg);
            float c = (float) Math.cos(turn), s = (float) Math.sin(turn);
            float xx = 0.5f * c / halfW, xy = 0.5f * s / (frameAspect * halfW);
            float yx = -0.5f * s * frameAspect / halfH, yy = 0.5f * c / halfH;
            float[] box = {xx, xy, 0.5f - xx * cx - xy * cy, yx, yy, 0.5f - yx * cx - yy * cy, 0f, 0f, 1f};
            if (pinInv == null || pinPad == null) return box;
            for (int i = 0; i < 3; i++) {   // the pinned box is grown by the corners' travel
                box[i] *= pinPad[2];
                box[3 + i] *= pinPad[3];
            }
            box[2] += pinPad[0];
            box[5] += pinPad[1];
            float[] out = new float[9];
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    out[row * 3 + col] = pinInv[row] * box[col] + pinInv[3 + row] * box[3 + col]
                            + pinInv[6 + row] * box[6 + col];
                }
            }
            return out;
        }

        /** Copy this Pip with a still-frame matte peer (budget-safe fallback). */
        @NonNull
        public Pip withMatte(@NonNull Pip mattePeer) {
            // Matte peer's own still may be null if it's live; fallback still is already in mattePeer.still if available, else null -> degrade to unmatted
            boolean on = mattePeer.still != null && !mattePeer.still.isRecycled() && mattePeer.matteClipId == null;
            // Actually mattePeer is a normal Pip for the matte clip; its still is the matte texture.
            // We treat matteOn true only when mattePeer has a bitmap.
            if (mattePeer.still == null || mattePeer.still.isRecycled()) {
                on = false;
            }
            return new Pip(cx, cy, halfW, halfH, rotationDeg, alpha, fused, fxUniforms, fxKey, timeSec, blendMode, maskOn, maskInvert, maskGeo, clipId, still, liveSlot, extras, keyColor, keyParams, revealFrac,
                    on, mattePeer.clipId, mattePeer.still, mattePeer.cx, mattePeer.cy, mattePeer.halfW, mattePeer.halfH, mattePeer.rotationDeg,
                    maskOpCodes, pinInv, pinPad, mesh, meshComposite).withLook(look);
        }

        /** Copy with matte disabled (dangling peer). */
        @NonNull
        public Pip withoutMatte() {
            if (!matteOn) return this;
            return new Pip(cx, cy, halfW, halfH, rotationDeg, alpha, fused, fxUniforms, fxKey, timeSec, blendMode, maskOn, maskInvert, maskGeo, clipId, still, liveSlot, extras, keyColor, keyParams, revealFrac,
                    false, null, null, 0f, 0f, 0f, 0f, 0f,
                    maskOpCodes, pinInv, pinPad, mesh, meshComposite).withLook(look);
        }

        /** True when this object must run the corner-pinned variant of the composite shader. */
        boolean pinned() { return pinInv != null && pinPad != null; }

        boolean rendersAnything() {
            // SPEC G: abs — a mirrored half-extent arrives negative and draws mirrored.
            return alpha > 0.004f && Math.abs(halfW) > 0f && Math.abs(halfH) > 0f;
        }

        /**
         * Resolve an object's stack at {@code editorMs} into the fused pass and its uniforms,
         * the PiP shape. The composite extras come in only for a clip with a live chroma key (12-25): its
         * key, mask, effects and blend are then drawn together, in the film's order.
         */
        @NonNull
        public static Pip of(float cx, float cy, float halfW, float halfH, float rot, float alpha,
                             @Nullable FxStack stack, long editorMs,
                             @Nullable CompositingSpec spec, float blendMode,
                             int frameW, int frameH,
                             @NonNull String clipId, @Nullable android.graphics.Bitmap still,
                             int liveSlot) {
            return build(cx, cy, halfW, halfH, rot, alpha, stack, editorMs, spec, blendMode,
                    frameW, frameH, clipId, still, liveSlot,
                    /* extras= */ com.fadcam.ui.faditor.model.ChromaKey.isActive(spec), /* revealFrac= */ 1f);
        }

        /**
         * Mark this Pip's picture as premultiplied colour, as a Canvas leaves it: the export's text frames
         * (STU-1g). The composite then unpremultiplies before mixing by alpha, instead of darkening every
         * translucent pixel (an entrance's faint letters, glows, soft edges) a second time.
         */
        @NonNull
        public Pip premultipliedPicture() {
            premultiplied = true;
            return this;
        }

        /**
         * The same resolution for an IMAGE OVERLAY, which needs the extras: its chroma key and
         * its entrance preset's wipe.
         *
         * <p>{@code frameW}/{@code frameH} are the MASTER FRAME's, because that is the space
         * {@code ImageOverlayDraw} masks in — it opens {@code MaskPathBuilder.beginMask} with the
         * output frame's size — and the shader evaluates the mask in frame space too.</p>
         */
        @NonNull
        public static Pip ofImage(float cx, float cy, float halfW, float halfH, float rot,
                                  float alpha, @Nullable FxStack stack, long editorMs,
                                  @Nullable CompositingSpec spec, float blendMode,
                                  int frameW, int frameH, @NonNull String itemId,
                                  @Nullable android.graphics.Bitmap still, float revealFrac) {
            return ofImage(cx, cy, halfW, halfH, rot, alpha, stack, editorMs, spec, blendMode,
                    frameW, frameH, itemId, still, revealFrac, null);
        }

        /**
         * The same, CORNER-PINNED.
         *
         * <p>An image that carries FX, a chroma key or a blend mode leaves its
         * {@code CornerPinImageView} and is drawn here instead — and this chain had no pin
         * channel, so exactly those images previewed FLAT while {@code ImageOverlayDraw} exported
         * them PINNED. {@code cornerPin8} closes that: the offsets are
         * {@code TextOverlayItem.animatedCornerPin}'s, untouched, and everything the shader needs
         * is derived from them here so there is no second reading of what a pin means.</p>
         *
         * @param cornerPin8 packed corner offsets, or null / flat for an unpinned image — which
         *                   takes the byte-identical program and uniform set it always did.
         */
        @NonNull
        public static Pip ofImage(float cx, float cy, float halfW, float halfH, float rot,
                                  float alpha, @Nullable FxStack stack, long editorMs,
                                  @Nullable CompositingSpec spec, float blendMode,
                                  int frameW, int frameH, @NonNull String itemId,
                                  @Nullable android.graphics.Bitmap still, float revealFrac,
                                  @Nullable float[] cornerPin8) {
            float[][] pin = pinUniforms(cornerPin8);
            if (pin == null) {
                return build(cx, cy, halfW, halfH, rot, alpha, stack, editorMs, spec, blendMode,
                        frameW, frameH, itemId, still, /* liveSlot= */ 0,
                        /* extras= */ true, revealFrac, null, null);
            }
            // The BOX grows by the excursion; the CENTRE does not move, so the rotation pivot and
            // the mask (which is in frame space) are untouched. pin[1] is {-ex, +1+2ex}, so the
            // padded half-extent is the unpadded one times the same 1 + 2ex.
            return build(cx, cy, halfW * pin[1][2], halfH * pin[1][3], rot, alpha, stack, editorMs,
                    spec, blendMode, frameW, frameH, itemId, still, /* liveSlot= */ 0,
                    /* extras= */ true, revealFrac, pin[0], pin[1]);
        }

        /**
         * Resolve packed corner offsets into the two uniforms the pinned shader reads, or null
         * when there is no usable distortion.
         *
         * <p><b>The whole y-flip, in one place.</b> {@code CornerPin}'s offsets are +y DOWN, in
         * the item's own top-left-origin space — the space the Canvas preview and
         * {@code ImageOverlayDraw} both draw in. This shader works in a bottom-up uv (which is
         * also why the caller hands it {@code -rotation}). So the map the fragment needs is the
         * inverse homography CONJUGATED by the flip, {@code F . H^-1 . F} where
         * {@code F(x, y) = (x, 1 - y)} — flip into the item's space, undo the pin, flip back.
         * Doing the flip inside the matrix rather than around it in GLSL is what keeps the shader
         * to one multiply, and keeps the sign convention stated once instead of in two shaders.</p>
         *
         * <p>Built on the UNIT SQUARE, which is why no frame size, scale or rotation appears here:
         * an offset is a fraction of the item's own drawn size, so in the item's own 0..1 box it
         * IS the corner displacement. The same authored pin therefore means the same shape at any
         * resolution — the property {@code CornerPin}'s class note exists to protect.</p>
         *
         * @return {@code {inverse (9, column-major), pad remap (4)}}, or null when the offsets are
         *         flat, the destination quad is degenerate ({@code setPolyToPoly} refuses), or the
         *         solved matrix will not invert. Every one of those falls back to drawing the
         *         image UNPINNED, which is what {@code CornerPin.buildMatrix} already chooses for
         *         the Canvas paths — an item drawn flat for a frame is recoverable, an item drawn
         *         through garbage is not.
         *
         * <p><b>The mirror is not in here.</b> The export draws mirror outside pin, {@code M . H}
         * ({@code ImageOverlayDraw}, {@code SpriteOverlayView}, {@code CornerPinImageView}). The fragment
         * coordinate already wears {@code M}: it was divided by the SIGNED half-extent. So the pin alone is
         * left to undo. Undoing the mirror here as well took it off again, and a mirrored, bent picture or
         * sprite showed unmirrored with its bend on the wrong side (12-25).</p>
         */
        @Nullable
        private static float[][] pinUniforms(@Nullable float[] cornerPin8) {
            if (com.fadcam.ui.faditor.model.CornerPin.isFlat(cornerPin8)) return null;
            android.graphics.Matrix h = new android.graphics.Matrix();
            if (!com.fadcam.ui.faditor.model.CornerPin.buildMatrix(
                    h, 0f, 0f, 1f, 1f, cornerPin8)) {
                return null;
            }
            android.graphics.Matrix inv = new android.graphics.Matrix();
            if (!h.invert(inv)) return null;
            android.graphics.Matrix flip = new android.graphics.Matrix();
            flip.setValues(new float[]{1f, 0f, 0f, 0f, -1f, 1f, 0f, 0f, 1f});
            android.graphics.Matrix m = new android.graphics.Matrix(flip);
            // preConcat applies the argument FIRST, so this builds flip . inv . flip.
            m.preConcat(inv);
            m.preConcat(flip);
            float[] v = new float[9];
            m.getValues(v);
            float[] column = {v[0], v[3], v[6], v[1], v[4], v[7], v[2], v[5], v[8]};
            float[] ex = com.fadcam.ui.faditor.model.CornerPin.excursionFraction(cornerPin8);
            float[] pad = {-ex[0], -ex[1], 1f + 2f * ex[0], 1f + 2f * ex[1]};
            return new float[][]{column, pad};
        }

        @NonNull
        private static Pip build(float cx, float cy, float halfW, float halfH, float rot,
                             float alpha,
                             @Nullable FxStack stack, long editorMs,
                             @Nullable CompositingSpec spec, float blendMode,
                             int frameW, int frameH,
                             @NonNull String clipId, @Nullable android.graphics.Bitmap still,
                             int liveSlot, boolean extras, float revealFrac) {
            return build(cx, cy, halfW, halfH, rot, alpha, stack, editorMs, spec, blendMode,
                    frameW, frameH, clipId, still, liveSlot, extras, revealFrac, null, null);
        }

        @NonNull
        private static Pip build(float cx, float cy, float halfW, float halfH, float rot,
                             float alpha,
                             @Nullable FxStack stack, long editorMs,
                             @Nullable CompositingSpec spec, float blendMode,
                             int frameW, int frameH,
                             @NonNull String clipId, @Nullable android.graphics.Bitmap still,
                             int liveSlot, boolean extras, float revealFrac,
                             @Nullable float[] pinInv, @Nullable float[] pinPad) {
            FxCompiler.Pass fused = null;
            List<FxUniforms.Value> vals = java.util.Collections.emptyList();
            String key = "";
            if (stack != null && !stack.active().isEmpty()) {
                FxStack resolved = stack.resolveAt(editorMs);
                for (FxCompiler.Pass p : FxCompiler.plan(resolved).passes) {
                    if (p.sampler) continue;
                    fused = p;
                    vals = FxUniforms.forPass(p);
                    key = FxUniforms.sourceKey(p, FxGlSource.KERNEL_HALF);
                    break;
                }
            }
            boolean maskOn = spec != null && !spec.masks.isEmpty();
            int[] ops = MaskSdf.packOps(spec);
            float[] opCodes = new float[ops.length];
            for (int i = 0; i < ops.length; i++) opCodes[i] = ops[i];
            return new Pip(cx, cy, halfW, halfH, rot, alpha, fused, vals, key,
                    editorMs / 1000f, blendMode, maskOn,
                    spec != null && spec.invertMasks,
                    MaskSdf.packShapes(spec, frameW, frameH), clipId, still, liveSlot,
                    extras,
                    // Packed by the shared authority even when the extras are off, so the field
                    // is never null and drawPip needs no second branch. With extras off the
                    // shader has no key uniforms at all and these are simply never uploaded.
                    com.fadcam.ui.faditor.model.ChromaKey.packColor(extras ? spec : null),
                    com.fadcam.ui.faditor.model.ChromaKey.packParams(extras ? spec : null),
                    revealFrac,
                    /* matteOn= */ false, null, null, 0f, 0f, 0f, 0f, 0f,
                    opCodes, pinInv, pinPad, null, false);
        }
    }

    // ── Immutable per-frame state, built on the MAIN thread ──────────────────────────────────

    /**
     * One adjustment layer, resolved to everything the GL thread needs and nothing it would have
     * to reach into the model for.
     *
     * <p><b>Why a snapshot rather than the layer.</b> The GL thread draws while the main thread
     * is dragging a slider, and {@code FxStack.resolveAt} walks live keyframe lists. Handing the
     * renderer the model would be a data race whose symptom is an occasional garbage frame — the
     * kind that gets blamed on the shader for a week. Resolving on the main thread and publishing
     * one immutable object is the same discipline {@link ChromaKeyTextureView} uses when it packs
     * the key to a float array before crossing threads.</p>
     */
    public static final class Layer {
        @NonNull final FxCompiler.Plan plan;
        @NonNull final String sourceKey;
        /** Parallel to {@code plan.passes}: the card uniforms for each, resolved at this time. */
        @NonNull final List<List<FxUniforms.Value>> uniforms;
        @NonNull final float[] geo;
        /**
         * The packed mask, split into the per-shape uniform arrays {@link #drawOneLayer}
         * uploads.
         *
         * <p><b>Every shape, not just the first.</b> This used to upload {@code geo[0..7]} —
         * shape ZERO — into a single-shape uniform block, so a two-rectangle mask on an
         * adjustment layer graded through one rectangle. The EXPORT reads the same shader
         * string from {@code FxGlSource} and was wrong in exactly the same way, which is why
         * both were fixed as one change. Split here, on the main thread, for the reason
         * {@link Pip#maskShapes} is: five arrays per layer per frame on the GL thread would be
         * churn for a value that cannot change between syncs.</p>
         */
        final int maskShapes;
        @NonNull final float[] maskGeo4;      // cx, cy, w, h
        @NonNull final float[] maskRot2;      // cos, sin
        @NonNull final float[] maskCorner;
        @NonNull final float[] maskFeather;
        /** {@code MaskFold} ordinals as floats — the shader has no integer uniforms here. */
        @NonNull final float[] maskOpCodes;
        final float opacity;
        final boolean hasMask;
        final boolean invertMask;
        final float timeSec;
        /** Packed by {@code ChromaKey} — the same authority the export effect reads. */
        @NonNull final float[] keyColor;
        @NonNull final float[] keyParams;
        /** A {@code BlendModes.modeCode} value — how the grade combines with the original. */
        final float blendMode;

        private Layer(@NonNull FxCompiler.Plan plan, @NonNull String sourceKey,
                      @NonNull List<List<FxUniforms.Value>> uniforms, @NonNull float[] geo,
                      float opacity, boolean hasMask, boolean invertMask, float timeSec,
                      @NonNull float[] keyColor, @NonNull float[] keyParams, float blendMode,
                      @NonNull float[] maskOpCodes) {
            this.plan = plan;
            this.sourceKey = sourceKey;
            this.uniforms = uniforms;
            this.geo = geo;
            int n = Math.max(1, Math.min(MaskSdf.MAX_SHAPES,
                    geo.length / MaskSdf.FLOATS_PER_SHAPE));
            this.maskShapes = n;
            this.maskGeo4 = new float[n * 4];
            this.maskRot2 = new float[n * 2];
            this.maskCorner = new float[n];
            this.maskFeather = new float[n];
            this.maskOpCodes = new float[n];
            for (int i = 0; i < n; i++) {
                int o = i * MaskSdf.FLOATS_PER_SHAPE;
                maskGeo4[i * 4] = geo[o];
                maskGeo4[i * 4 + 1] = geo[o + 1];
                maskGeo4[i * 4 + 2] = geo[o + 2];
                maskGeo4[i * 4 + 3] = geo[o + 3];
                maskRot2[i * 2] = geo[o + 4];
                maskRot2[i * 2 + 1] = geo[o + 5];
                maskCorner[i] = geo[o + 6];
                maskFeather[i] = geo[o + 7];
                this.maskOpCodes[i] = i < maskOpCodes.length ? maskOpCodes[i] : 0f;
            }
            this.opacity = opacity;
            this.hasMask = hasMask;
            this.invertMask = invertMask;
            this.timeSec = timeSec;
            this.keyColor = keyColor;
            this.keyParams = keyParams;
            this.blendMode = blendMode;
        }

        /**
         * Resolve {@code layer} at {@code editorMs}, or null when it contributes nothing.
         *
         * <p>The gates are the export's gates in the export's order — {@code activeAt} then
         * {@code rendersAnything} then a non-empty plan — so a layer that draws nothing on export
         * draws nothing here, rather than the two disagreeing about what "off" means.</p>
         */
        @Nullable
        public static Layer of(@NonNull AdjustmentLayer layer, long editorMs,
                               int videoW, int videoH) {
            return of(layer, editorMs, videoW, videoH, null);
        }

        /** The same, with what the layer's music-linked knobs hear now (R14), or null. */
        @Nullable
        public static Layer of(@NonNull AdjustmentLayer layer, long editorMs,
                               int videoW, int videoH,
                               @Nullable com.fadcam.ui.faditor.fx.FxMusic.Ears ears) {
            if (!layer.activeAt(editorMs) || !layer.rendersAnything()) return null;
            FxStack resolved = layer.getFx().resolveAt(editorMs, ears);
            FxCompiler.Plan plan = FxCompiler.plan(resolved);
            if (plan.passes.isEmpty()) return null;

            StringBuilder key = new StringBuilder();
            List<List<FxUniforms.Value>> uniforms = new ArrayList<>(plan.passes.size());
            for (FxCompiler.Pass pa : plan.passes) {
                key.append(FxUniforms.sourceKey(pa, FxGlSource.KERNEL_HALF)).append('/');
                uniforms.add(FxUniforms.forPass(pa));
            }
            CompositingSpec cs = layer.getCompositing();
            int[] ops = MaskSdf.packOps(cs);
            float[] opCodes = new float[ops.length];
            for (int i = 0; i < ops.length; i++) opCodes[i] = ops[i];
            return new Layer(plan, key.toString(), uniforms,
                    MaskSdf.packShapes(cs, videoW, videoH),
                    layer.opacityAt(editorMs),
                    cs != null && !cs.masks.isEmpty(),
                    cs != null && cs.invertMasks,
                    editorMs / 1000f,
                    com.fadcam.ui.faditor.model.ChromaKey.packColor(cs),
                    com.fadcam.ui.faditor.model.ChromaKey.packParams(cs),
                    com.fadcam.ui.faditor.model.BlendModes.modeCode(layer.getBlendMode()),
                    opCodes);
        }
    }

    /**
     * The clip colour grade, resolved to what the shader needs.
     *
     * <p>Built on the main thread from {@link com.fadcam.ui.faditor.effects.EffectStack}, with the
     * matrix stages taken from media3's OWN {@code Brightness} / {@code Contrast} /
     * {@code RgbAdjustment} rather than recomputed — see
     * {@link com.fadcam.ui.faditor.effects.ColorGradeGlSource}. The {@code On} flags reproduce
     * {@code toEffects}' activation thresholds so the preview skips exactly what export skips.</p>
     */
    public static final class Grade {
        @NonNull final float[] matA;
        @NonNull final float[] matB;
        final boolean matAOn, matBOn, satOn, shaderOn;
        final float satAdj, highlights, shadows, fade, vignette, grain;

        public Grade(@NonNull float[] matA, boolean matAOn, boolean satOn, float satAdj,
                     @NonNull float[] matB, boolean matBOn, boolean shaderOn, float highlights,
                     float shadows, float fade, float vignette, float grain) {
            this.matA = matA;
            this.matAOn = matAOn;
            this.satOn = satOn;
            this.satAdj = satAdj;
            this.matB = matB;
            this.matBOn = matBOn;
            this.shaderOn = shaderOn;
            this.highlights = highlights;
            this.shadows = shadows;
            this.fade = fade;
            this.vignette = vignette;
            this.grain = grain;
        }

        boolean rendersAnything() {
            return matAOn || matBOn || satOn || shaderOn;
        }
    }

    @FunctionalInterface
    interface ShutterExposure {
        @Nullable RigidTextureShutterPass.Exposure at(long timeUs, long periodUs, int width, int height);
    }

    record StillShutter(RigidTextureShutterPass.Source source, ShutterExposure exposure) {}

    record LivePipShutter(int sourceWidth, int sourceHeight, StillShutter shutter) {}

    record TimedStill(Pip pip, StillShutter shutter, long startUs, long endUs) {
        boolean covers(long timeUs) { return timeUs >= startUs && timeUs < endUs; }
    }

    record AvatarShutter(RecordedAvatarMotion.Source source,
                         com.fadcam.ui.faditor.sprite.SpriteOverlayItem placement,
                         com.fadcam.ui.faditor.motion.MotionBreaks placementBreaks,
                         long pieceStartUs, long pieceEndUs, boolean nativeBase) {}

    /**
     * One rung of the z-ordered composite walk: a PiP to draw over the frame so far, or an
     * adjustment layer to grade it. The walk IS the export's chain order — both renderers read
     * {@code LayerPreviewController.orderedCompositedItems} — so an adjustment layer grades
     * exactly the PiPs beneath it here, and a layer sitting between two PiPs grades only the
     * lower one, precisely as the exported file composites it.
     */
    public static final class Rung {
        @Nullable final Pip pip;
        /** Index into {@link CompositePlan#layers} when this rung is an adjustment layer. */
        final int layerIndex;

        @Nullable final StillShutter shutter;
        @Nullable final List<TimedStill> neighboringCells;
        @Nullable final LivePipShutter pipShutter;
        @Nullable final AvatarShutter avatar;

        private Rung(@Nullable Pip pip, int layerIndex, @Nullable StillShutter shutter,
                     @Nullable List<TimedStill> neighboringCells, @Nullable LivePipShutter pipShutter) {
            this(pip, layerIndex, shutter, neighboringCells, pipShutter, null);
        }

        private Rung(@Nullable Pip pip, int layerIndex, @Nullable StillShutter shutter,
                     @Nullable List<TimedStill> neighboringCells, @Nullable LivePipShutter pipShutter,
                     @Nullable AvatarShutter avatar) {
            this.pip = pip;
            this.layerIndex = layerIndex;
            this.shutter = shutter;
            this.neighboringCells = neighboringCells;
            this.pipShutter = pipShutter;
            this.avatar = avatar;
        }

        @NonNull public static Rung pip(@NonNull Pip p) { return new Rung(p, -1, null, null, null); }
        @NonNull static Rung movingStill(@NonNull Pip p, @NonNull StillShutter shutter) {
            return new Rung(p, -1, shutter, null, null);
        }
        @NonNull static Rung sprite(@NonNull TimedStill current, @NonNull List<TimedStill> cells) {
            return new Rung(current.pip(), -1, current.shutter(), List.copyOf(cells), null);
        }
        @NonNull static Rung movingPiP(@NonNull Pip p, @NonNull LivePipShutter motion) {
            return new Rung(p, -1, null, null, motion);
        }
        @NonNull static Rung avatar(@NonNull Pip sharp, @NonNull AvatarShutter motion) {
            return new Rung(sharp, -1, null, null, null, motion);
        }
        @NonNull public static Rung layer(int layerIndex) { return new Rung(null, layerIndex, null, null, null); }
    }

    /**
     * The immutable per-tick composite description: the live adjustment layers (bottom→top —
     * the list program compilation is keyed on) plus the z-ordered rung walk that interleaves
     * them with the PiPs. ONE holder published by a single volatile write, so the GL thread
     * never assembles a frame from a half-updated pair of lists.
     */
    public static final class CompositePlan {
        @NonNull final List<Layer> layers;
        @NonNull final List<Rung> rungs;
        /**
         * Index into {@link #layers} of the MASTER (spine) clip's own FxStack, or -1 when the
         * clip under the playhead has no active stack.
         *
         * <p><b>Not a {@link Rung}, deliberately.</b> The rung walk runs after the below-blend
         * raster and the caption quads, so a spine grade emitted as rung 0 would grade the
         * captions and the below-blend text as well. The export puts the spine stack
         * immediately after the clip's own crop/grade and BEFORE all of that
         * ({@code ExportManager}:3150 — "before the below-blend pass, the PiP loop, the
         * adjustment-layer inserts and the caption/text OverlayEffect"), so it gets its own slot
         * at the same point in {@link #drawFrame}. It still shares {@code layers}, so it is
         * compiled by the same {@code ensurePrograms} call as every other layer.</p>
         */
        final int spineLayerIndex;
        /** Which plan this is, counted as they are published: see {@link #whenDrawn}. */
        private long number;

        public CompositePlan(@NonNull List<Layer> layers, @NonNull List<Rung> rungs) {
            this(layers, rungs, -1);
        }

        public CompositePlan(@NonNull List<Layer> layers, @NonNull List<Rung> rungs,
                             int spineLayerIndex) {
            this.layers = layers;
            this.rungs = rungs;
            this.spineLayerIndex = spineLayerIndex;
        }

        /** This plan with another clip's own effect cards, or with none. */
        @NonNull
        CompositePlan wearing(@Nullable Layer cards) {
            List<Layer> all = layers;
            int at = -1;
            if (cards != null) {
                all = new ArrayList<>(layers);
                at = spineLayerIndex >= 0 ? spineLayerIndex : all.size();
                if (at < all.size()) all.set(at, cards); else all.add(cards);
            }
            CompositePlan worn = new CompositePlan(all, rungs, at);
            worn.number = number;
            return worn;
        }
    }

    // ── Main-thread state ────────────────────────────────────────────────────────────────────

    @Nullable private SurfaceListener surfaceListener;
    @Nullable private HandlerThread glThread;
    @Nullable private Handler glHandler;
    /** A GL thread that was still busy when its surface went; the next one starts after it. Main thread. */
    @Nullable private Thread stopping;
    private final Handler main = new Handler(android.os.Looper.getMainLooper());

    /**
     * The look of the clip under the playhead: its colour table (STU-lookprev: Warm, Cool, a pack's grade) and its sliders, null
     * where it has none. Its effect cards are in the plan; a look chosen in the Filter sheet has its sliders there too.
     */
    public record ClipLook(@NonNull String clipId, @Nullable com.fadcam.ui.faditor.effects.LookTablePass.Look table,
                           @Nullable Grade grade) {}

    /**
     * The z-ordered composite plan — every visible PiP and adjustment layer, interleaved; null when the chain composites
     * nothing (the staged video, plus any grade, still renders — the passthrough a plain project sees) — and the clip's look.
     */
    private record Scene(@Nullable CompositePlan plan, @Nullable ClipLook look, @Nullable Worn own, @NonNull List<Worn> before, long number) {
        /** For a picture that is still of a clip before (STU-looklag): all that goes with the clip is that clip's. */
        Scene wearing(@NonNull Worn old) {
            if (plan == null && old.cards == null) return new Scene(null, old.look, own, before, number);
            CompositePlan p = (plan != null ? plan : new CompositePlan(new ArrayList<>(), new ArrayList<>())).wearing(old.cards);
            p.number = number;
            return new Scene(p, old.look, own, before, number);
        }
    }

    /** How a clip's picture lies: its crop, place, bend, mask and fade, its turn and its measures. */
    private record Shape(@Nullable float[] crop, float alpha, @Nullable float[] pose, @Nullable SpineMask mask, @Nullable SpineBend bend,
                         int rotation, boolean mirrorX, boolean mirrorY, int sourceW, int sourceH) {}

    /** All that goes with a clip, as it was handed over last. */
    private record Worn(@NonNull ClipLook look, @Nullable Layer cards, @NonNull Shape shape) {}

    /** So many clips before this one are kept: their last pictures can still be on the screen. */
    private static final int WORN_KEPT = 4;
    /** Says which clip the texture's picture is of; null while no player is led here. */
    @Nullable private volatile com.fadcam.ui.faditor.motion.ShownClip shownClip;
    /** GL thread: the shape this frame is drawn with, and whether it is that of a clip before. */
    @NonNull private Shape drawn = new Shape(null, 1f, null, null, null, 0, false, false, 0, 0);
    private boolean drawnOld;
    @NonNull private Shape shapeKept = drawn;
    @Nullable private Scene wornOf, wornAs;
    @Nullable private Worn wornBy;
    private final Runnable lookAgain = this::requestFrame;

    public void setShownClip(@Nullable com.fadcam.ui.faditor.motion.ShownClip shown) { shownClip = shown; }

    @NonNull
    private Shape shapeNow() {
        return new Shape(clipCrop, pictureAlpha, spinePose, spineMask, spineBend, rotation, mirrorX, mirrorY, sourceW, sourceH);
    }

    /** GL thread: {@link #shapeNow}, and the same one again while nothing changed: a frame makes nothing anew. */
    @NonNull
    private Shape shapeOfFrame() {
        Shape s = shapeKept;
        if (s.crop != clipCrop || s.alpha != pictureAlpha || s.pose != spinePose || s.mask != spineMask || s.bend != spineBend || s.rotation != rotation
                || s.mirrorX != mirrorX || s.mirrorY != mirrorY || s.sourceW != sourceW || s.sourceH != sourceH) shapeKept = s = shapeNow();
        return s;
    }

    /** GL thread: the scene as an earlier clip wears it, made once for as long as both stay. */
    @NonNull
    private Scene wornScene(@NonNull Scene told, @NonNull Worn old) {
        if (wornOf != told || wornBy != old) {
            wornAs = told.wearing(old);
            wornOf = told;
            wornBy = old;
        }
        return wornAs;
    }

    /** What the clip on the screen wore, when it is one before the playhead's; null when the playhead's own goes on. */
    @Nullable
    private Worn wornBefore(@NonNull Scene s, long textureNs) {
        com.fadcam.ui.faditor.motion.ShownClip shown = shownClip;
        if (shown == null || s.look == null || s.before.isEmpty() || baseStill != null) return null;
        String clip = shown.look(s.look.clipId(), textureNs, android.os.SystemClock.elapsedRealtime());
        for (int i = 0; i < s.before.size(); i++) if (s.before.get(i).look.clipId().equals(clip)) return s.before.get(i);
        return null;
    }

    /**
     * What the next frame is composed of. ONE value (STU-lookhalf): table and cards handed over one after the other, a frame drawn
     * in between had the new clip's table under the old clip's sliders, a colour of neither look. So it is written in one place and
     * {@link #drawFrame} reads it once. Immutable, so a plain volatile handoff to the GL thread is enough.
     */
    @NonNull private volatile Scene scene = new Scene(null, null, null, List.of(), 0);
    /** GL thread: its table and shader, made at the first look. */
    @Nullable private com.fadcam.ui.faditor.effects.LookTablePass lookTable;
    /**
     * The CLIP CROP under the playhead, as fractions {@code {left, top, right, bottom}} with a
     * TOP-LEFT origin — the exact array {@code Clip.effectiveCropFractions()} returns — or null
     * when the playhead's clip is uncropped (or crop display is suppressed, e.g. inside the
     * crop editor). Applied between staging and grading, which is the export chain's order.
     */
    @Nullable private volatile float[] clipCrop;

    /** @see #setPictureAlpha - 1f is "no fade", what every project without one carries. */
    private volatile float pictureAlpha = 1f;
    /**
     * The playhead clip's SPINE CANVAS TRANSFORM, resolved on the main thread, or null for the
     * plain fit-centre every project has today.
     *
     * <p>A resolved pose rather than the Clip, for the same reason every other snapshot in this
     * file is a snapshot: the GL thread must never walk the live model. Null is the no-op, and
     * {@code drawFrame} skips the whole pass on it - no shader, no framebuffer, no ping-pong
     * flip - so an unplaced project runs the identical pass list it ran before this existed.</p>
     */
    @Nullable private volatile float[] spinePose;
    @Nullable private volatile ShutterExposure spineShutter;
    /**
     * The BASE frame as a bitmap — an image master clip — or null to stage the decoder instead.
     *
     * <p>Not owned here. The publisher must never recycle a bitmap it has handed over; retire it
     * through {@link #stillTrash} exactly as the PiP stills do, or {@code texImage2D} reads freed
     * pixel memory and takes the process down at a native frame no catch block reaches.</p>
     */
    @Nullable private volatile android.graphics.Bitmap baseStill;
    private volatile int videoW = 0, videoH = 0;
    /**
     * The DECODED picture's size, when it differs from the composite frame.
     *
     * <p>{@link #videoW}/{@link #videoH} are the frame the whole chain runs in — the CANVAS,
     * as of the frame-space fix — and the decoder's picture is fit-centred into it by
     * {@link #drawStage}, exactly as the export's trailing {@code Presentation
     * (LAYOUT_SCALE_TO_FIT)} fits it onto the canvas. Zero means "same as the frame", which is
     * what every clip whose aspect equals the canvas reports.</p>
     */
    private volatile int sourceW = 0, sourceH = 0;
    /** @see #setVideoRotation */
    private volatile int rotation = 0;
    /** The clip's own mirroring, along the decoded frame's own axes; see {@link #setVideoMirror}. */
    private volatile boolean mirrorX, mirrorY;

    // ── GL-thread state. Touched ONLY on glHandler. ──────────────────────────────────────────

    private EGLDisplay eglDisplay = EGL14.EGL_NO_DISPLAY;
    private EGLContext eglContext = EGL14.EGL_NO_CONTEXT;
    private EGLSurface eglSurface = EGL14.EGL_NO_SURFACE;
    private int oesTexId;
    @Nullable private SurfaceTexture inputTexture;
    @Nullable private Surface inputSurface;
    private final float[] texMatrix = new float[16];
    /**
     * The PiP decoder inputs. Slot 0 is allocated with the master's, exactly as it always was;
     * slots above it are built lazily on the GL thread when {@link #requestPipInputs} asks, so a
     * project with one overlay video allocates precisely what it allocated before.
     */
    private final int[] pipTexIds = new int[MAX_LIVE_PIPS];
    private final SurfaceTexture[] pipTextures = new SurfaceTexture[MAX_LIVE_PIPS];
    private final Surface[] pipSurfaces = new Surface[MAX_LIVE_PIPS];
    private final float[][] pipTexMatrix = new float[MAX_LIVE_PIPS][16];
    /** Set on the GL thread when a PiP frame has actually arrived; until then, do not draw it. */
    private final boolean[] pipHasFrame = new boolean[MAX_LIVE_PIPS];
    /** How many inputs the main thread has asked for; the GL thread builds up to this. */
    private volatile int wantPipInputs = 1;
    /** How many inputs exist and have been published — read from any thread. */
    private volatile int livePipInputs;
    private FloatBuffer quadBuf;
    private volatile int surfaceW, surfaceH;

    /** Staging (OES→2D) and presentation (2D→screen) programs. Built once, never rebuilt. */
    private int stageProgram, presentProgram, gradeProgram, cropProgram, layerProgram;
    @Nullable private GlProgram avatarBaseStage;
    private boolean avatarBaseStageUnavailable;
    /** @see #PICTURE_ALPHA_FRAGMENT - compiled with the rest, used only while fading. */
    private int pictureAlphaProgram;
    /** STU-5i: the cross-dissolve's incoming-clip mix; see {@link #DISSOLVE_FRAGMENT}. */
    private int dissolveProgram;
    private int dissolveTexId;
    @Nullable private android.graphics.Bitmap dissolveUploaded;
    /** The incoming clip's frame, owned here once handed over (retired through stillTrash). */
    @Nullable private volatile android.graphics.Bitmap dissolveIn;
    private volatile float dissolveMix;
    /** @see #setDissolveLook */
    @Nullable private volatile com.fadcam.ui.faditor.export.ClipPicture dissolveLook;
    private volatile long dissolveLookMs;
    /** GL thread: {@link #dissolveLookDrawn}'s own objects. */
    @Nullable private com.fadcam.ui.faditor.export.ClipPictureStage dissolveStage;
    @Nullable private com.fadcam.ui.faditor.export.ClipPicture dissolveLookDrawn;
    /**
     * STU-5k: the export's shader for this transition (GlTransitionShaderLoader
     * #loadWrappedChainShader) and its parameters, or null for the plain mix. Published together.
     */
    @Nullable private volatile TransitionShader transitionShader;
    /** Built transition programs by source (0 = failed: the plain mix stands in). */
    private final java.util.Map<String, Integer> transitionPrograms = new java.util.HashMap<>();

    /** STU-5k: a transition shader and its parameter values, as the export sets them. */
    public static final class TransitionShader {
        final String source;
        final String[] names;
        final float[] values;

        public TransitionShader(@NonNull String source, @NonNull java.util.Map<String, Float> params) {
            this.source = source;
            this.names = params.keySet().toArray(new String[0]);
            this.values = new float[names.length];
            for (int i = 0; i < names.length; i++) values[i] = params.get(names[i]);
        }
    }
    /**
     * The spine canvas-transform pass. Its source is
     * {@code SpineTransform.fragmentShader("vFxUv")} - the SAME string the exporter compiles,
     * with only the varying name substituted - so this pass and
     * {@code SpineTransformExportEffect} cannot disagree about the geometry.
     */
    private int spineTransformProgram;
    /** @see #STAGE_STILL_FRAGMENT — the bitmap-base variant of {@link #stageProgram}. */
    private int stageStillProgram;
    /** GL-thread scratch for {@link #drawSpineTransform}'s eight uniform floats. */
    private final float[] spineUniforms =
            new float[com.fadcam.ui.faditor.model.SpineTransform.UNIFORMS];
    /** The 2D texture holding {@link #baseStill}, and which bitmap it currently holds. */
    private int baseStillTexId;
    @Nullable private android.graphics.Bitmap baseStillUploaded;
    /** GL pilot: full-frame raster of layer_image_overlay, uploaded as a 2D texture */
    @Nullable private volatile android.graphics.Bitmap layerOverlayBitmap;
    private int layerOverlayTexId;
    @Nullable private android.graphics.Bitmap layerOverlayUploaded;
    /** Text/sprite below-blend raster — composited BEFORE the blending image (static/fallback path) */
    @Nullable private volatile android.graphics.Bitmap belowBlendBitmap;
    private int belowBlendTexId;
    @Nullable private android.graphics.Bitmap belowBlendUploaded;
    /** Pose-animated below-blend overlays — per-item textured quads (spec §3), fed via Pip path */
    @Nullable private volatile java.util.List<Pip> belowBlendOverlays;
    /** Captions — third client of the texture cache (SPEC_20260829_CAPTIONS_GL §3.1), composited before the PiP walk so a blend above samples them */
    @Nullable private volatile java.util.List<Pip> captionOverlays;
    @NonNull private final java.util.Map<String, Integer> overlayTexIds = new java.util.HashMap<>();
    @NonNull private final java.util.Map<String, android.graphics.Bitmap> overlayUploaded = new java.util.HashMap<>();
    @NonNull private final java.util.Set<String> overlayKeysInFrame = new java.util.HashSet<>();
    /** Pilot measurement: frame time */
    private long pilotFrameCount = 0;
    private long pilotTotalFrameNs = 0;
    private long pilotMaxFrameNs = 0;
    private long pilotLastFrameNs = 0;
    /**
     * PiP composite programs, keyed by effect-stack source AND texture variant (live OES vs
     * uploaded still) — two PiPs carrying different object stacks must not recompile each
     * other's program every frame. A 0 value latches a stack whose even plain composite
     * failed, so it is not retried per frame.
     */
    @NonNull private final java.util.Map<String, Integer> pipPrograms = new java.util.HashMap<>();
    /** Uploaded still frames by clip id — one GL texture per visible non-live PiP. A texture
     *  outlives a re-decode so the PiP keeps showing its last frame instead of blinking out. */
    @NonNull private final java.util.Map<String, Integer> stillTexIds = new java.util.HashMap<>();
    /** The bitmap each {@link #stillTexIds} entry currently holds, for upload-change detection. */
    @NonNull private final java.util.Map<String, android.graphics.Bitmap> stillUploaded =
            new java.util.HashMap<>();
    /** Clip ids the frame being drawn referenced; still textures for the rest are freed. */
    @NonNull private final java.util.Set<String> stillKeysInFrame = new java.util.HashSet<>();
    /** Matte peers: same still machinery but keyed by recipient clip id + matte clip id. */
    @NonNull private final java.util.Map<String, Integer> matteTexIds = new java.util.HashMap<>();
    @NonNull private final java.util.Map<String, android.graphics.Bitmap> matteUploaded = new java.util.HashMap<>();
    @NonNull private final java.util.Set<String> matteKeysInFrame = new java.util.HashSet<>();
    /**
     * Stills the cache retired while this chain might be mid-upload on them. Recycled HERE, on
     * the GL thread — the only thread that touches their pixels — because freeing a bitmap
     * during {@code texImage2D} is a native crash no catch block reaches.
     */
    @NonNull private final java.util.concurrent.ConcurrentLinkedQueue<android.graphics.Bitmap>
            stillTrash = new java.util.concurrent.ConcurrentLinkedQueue<>();
    /** Compiled effect steps, keyed by the concatenated source keys of every live layer. */
    @Nullable private String compiledKey;
    /** The one stack whose compile failed, so it is not retried per frame. See ensurePrograms. */
    @Nullable private String failedKey;
    @NonNull private final List<LayerSteps> compiled = new ArrayList<>();
    /** Video-sized RGBA targets: one holds the base, two ping-pong. Reused every frame. */
    private final int[][] targets = new int[3][];
    private int targetW, targetH;
    /** Latched after a compile failure so a broken stack is attempted once, not every frame. */
    private boolean degraded;
    /**
     * SPEC E shared mesh stamp (ONE frame-sized FBO reused across bent items — the §7 guard that
     * keeps VRAM at 8.29 MB total, not per object). One instance lives on THIS GL thread; the
     * export effect thread owns its own instances. Released with the context.
     */
    @NonNull private final MeshStampGl meshStamp = new MeshStampGl();
    /** P010: copies a bent live PiP's decoder frame into a 2D texture for {@link #meshStamp}. */
    @NonNull private final OesFrameCopy liveMeshCopy = new OesFrameCopy();
    /** STU-pipfilter: small videos through their looks' tables. */
    @NonNull private LookedPicture lookedPicture = new LookedPicture();
    @Nullable private MeshExposureGl authoredMeshExposure;
    private boolean loggedMeshExposureFailure;

    /** Echo Trails' previous frames, per adjustment layer and feedback pass. GL thread only. */
    @NonNull private final FxHistory history = new FxHistory();
    /** The playhead has rested this long after a jump before its trails are built up: scrubbing stays one step a frame. */
    private static final long SETTLE_AFTER_MS = 150;
    /** GL thread: this draw builds the trails up ({@link FxHistory#settle}). */
    private boolean settlingTrails;
    private final Runnable settleTrails = () -> {
        if (this.previewPlaying) return;
        settlingTrails = true;
        try {
            drawFrame();
        } finally {
            settlingTrails = false;
        }
    };

    /** GL thread: a paused frame drew a trail that a jump cut short; build it up once nothing new comes for a moment. */
    private void settleTrailsSoon() {
        Handler h = glHandler;
        if (h == null) return;
        h.removeCallbacks(settleTrails);
        h.postDelayed(settleTrails, SETTLE_AFTER_MS);
    }

    /** One RENDER: a program, which pass it came from, and its separable-kernel axis. */
    private static final class Step {
        final int program;
        final int passIndex;
        final float dirX, dirY;
        final boolean composite;

        Step(int program, int passIndex, float dirX, float dirY, boolean composite) {
            this.program = program;
            this.passIndex = passIndex;
            this.dirX = dirX;
            this.dirY = dirY;
            this.composite = composite;
        }
    }

    /** The compiled steps for one adjustment layer, in order. */
    private static final class LayerSteps {
        @NonNull final List<Step> steps = new ArrayList<>();
        /**
         * How many mask shapes these programs' uniform arrays actually hold — the layer's own
         * count, or 1 when the many-shape source blew the device's uniform budget and the
         * single-shape retry is what compiled. {@link #drawOneLayer} uploads this many.
         */
        int shapes = 1;
    }

    public FxPreviewTextureView(Context context) {
        super(context);
        init();
    }

    public FxPreviewTextureView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        // Not opaque: the video is letterboxed inside this view and the area around it must show
        // the canvas backdrop underneath rather than a black bar this view invented.
        setOpaque(false);
        setSurfaceTextureListener(this);
        quadBuf = toBuffer(QUAD);
    }

    public void setSurfaceListener(@Nullable SurfaceListener l) {
        this.surfaceListener = l;
    }

    /**
     * The decoded video's dimensions. The effect chain runs at this size so a radius in pixels
     * means the same thing here as on export — see the class note.
     */
    public void setVideoSize(int w, int h) {
        if (w <= 0 || h <= 0 || (w == videoW && h == videoH)) return;
        videoW = w;
        videoH = h;
        requestFrame();
    }

    /**
     * The composite FRAME and the decoded PICTURE inside it.
     *
     * <p><b>THE FRAME IS THE CANVAS, and that is the whole fix.</b> The chain used to run at the
     * decoded video's size and {@link #drawPresent} letterboxed the result onto the canvas-sized
     * surface. But every overlay this composite draws — image overlays, captions, PiPs, mask
     * geometry — arrives normalised against the CANVAS ({@code computeCanvasRect}). On a clip
     * whose aspect differs from the canvas those canvas fractions were being read as fractions
     * of the smaller letterboxed sub-rect, which rescaled the object on ONE axis and pulled it
     * toward the frame centre: add a mask to an image (which moves it from its {@code ImageView}
     * into this composite) and it changed size, with nothing about the image having changed.
     * JoyRaptor, 2026-09-01: "when I added the mask, it changed the apparent zoom".</p>
     *
     * <p>Making the frame the canvas removes the second definition of "the frame" rather than
     * compensating for it at each of the four call sites. The picture itself does not move: a
     * fit-centre into a canvas-aspect frame followed by a 1:1 present is exactly the fit-centre
     * into the surface that {@code drawPresent} was doing alone. When the clip's aspect already
     * equals the canvas the controller passes {@code frame == source} and every viewport, FBO
     * and uniform here is what it was.</p>
     */
    public void setCompositeFrame(int frameW, int frameH, int srcW, int srcH) {
        if (srcW > 0 && srcH > 0 && (srcW != sourceW || srcH != sourceH)) {
            sourceW = srcW;
            sourceH = srcH;
            requestFrame();
        }
        setVideoSize(frameW, frameH);
    }

    /**
     * The decoder's unapplied rotation, in degrees.
     *
     * <p><b>This is not optional and it is easy to miss.</b> When ExoPlayer renders into a
     * {@code TextureView} it applies rotation as a VIEW transform; handed a bare {@code Surface}
     * it does not, and {@code SurfaceTexture}'s transform matrix carries the crop but not the
     * display rotation. So a portrait clip arrives as a landscape texture and, without this,
     * gets squeezed into a sliver — which is exactly what the first device run showed.</p>
     */
    public void setVideoRotation(int degrees) {
        int norm = ((degrees % 360) + 360) % 360;
        if (norm == rotation) return;
        rotation = norm;
        requestFrame();
    }

    /**
     * The clip's own mirroring (12-25: the chain drew every clip unturned and unmirrored; its turn comes in with
     * {@link #setVideoRotation}). It happens to the upright picture, before the clip's turn, so on a frame stored lying
     * on its side the two axes change places: the caller has swapped them.
     */
    public void setVideoMirror(boolean x, boolean y) {
        if (x == mirrorX && y == mirrorY) return;
        mirrorX = x;
        mirrorY = y;
        requestFrame();
    }

    /**
     * Publish the composite plan for the next frames — PiPs and adjustment layers interleaved
     * in z, the export's chain order. Null clears the walk: the staged video (and any grade)
     * still renders, which is the passthrough a plain project sees.
     *
     * <p>Safe from the main thread at any time; push every tick rather than on change. Resolving
     * is cheap, and gating it on "did anything change" is how a keyframed parameter quietly stops
     * animating.</p>
     *
     * @param look the look of the clip under the playhead, null without a clip. It runs BEFORE the adjustment layers, which is
     *             where the export chain puts it (ExportManager:2560 against :2789): a layer grades what the clip's look already
     *             produced. The table is drawn before the sliders and the clip's effect cards, the one order the film has.
     */
    public void setCompositePlan(@Nullable CompositePlan next, @Nullable ClipLook look) {
        plansSet++;
        if (next != null) next.number = plansSet;
        Worn own = look == null ? null : new Worn(look, next != null && next.spineLayerIndex >= 0 ? next.layers.get(next.spineLayerIndex) : null, shapeNow());
        Scene was = scene;
        List<Worn> before = look == null ? List.of() : was.before;
        if (own != null && was.own != null && !was.own.look.clipId().equals(look.clipId())) {
            before = new ArrayList<>();
            before.add(was.own);
            for (Worn w : was.before) {
                if (before.size() < WORN_KEPT && !w.look.clipId().equals(look.clipId()) && !w.look.clipId().equals(was.own.look.clipId())) before.add(w);
            }
        }
        scene = new Scene(next, look, own, before, plansSet);
        requestFrame();
    }

    /**
     * The GL-thread trash for retired still bitmaps. The stills cache defers recycling here
     * while the composite may be uploading those bitmaps — see the field note.
     */
    @NonNull
    public java.util.concurrent.ConcurrentLinkedQueue<android.graphics.Bitmap> stillTrash() {
        return stillTrash;
    }

    /** True once the PiP decoder surface exists, so a caller knows routing can proceed. */
    public boolean hasPipSurface() {
        return livePipInputs > 0;
    }

    /**
     * Ask for {@code count} live PiP inputs (clamped to {@link #MAX_LIVE_PIPS}).
     *
     * <p>Only ever grows within a surface's lifetime: an input is an OES texture plus a
     * {@code SurfaceTexture}, and tearing one down while a decoder might still be writing to it
     * is the class of bug that shows up as an occasional native crash on someone else's phone.
     * Growth is one-way and cheap; the decoders on the other end are what actually cost, and
     * those {@link OverlayVideoPreviewView} releases the moment a stack stops being stacked.</p>
     */
    public void requestPipInputs(int count) {
        int want = Math.max(1, Math.min(MAX_LIVE_PIPS, count));
        if (want <= wantPipInputs) return;
        wantPipInputs = want;
        requestFrame();   // the inputs are built on the GL thread, inside the next draw
    }


    /**
     * The crop the chain must apply to the base frame, or null for none.
     *
     * <p>Pushed EVERY tick by {@code FxLivePreviewController} from
     * {@code Clip.effectiveCropFractions()} — the same per-clip decision
     * {@code ExportManager} builds its {@code Crop} effect from, so scrubbing across clips
     * with different crops re-crops this chain exactly as the export cuts between them.
     * Fractions are copied on arrival: the caller's array is resolved once per sync and must
     * not alias GL-thread state.</p>
     */
    public void setClipCrop(@Nullable float[] ltrb) {
        boolean same = (ltrb == null && clipCrop == null)
                || (ltrb != null && clipCrop != null
                    && java.util.Arrays.equals(ltrb, clipCrop));
        if (same) return;
        clipCrop = ltrb == null ? null : java.util.Arrays.copyOf(ltrb, ltrb.length);
        requestFrame();
    }

    /**
     * The BASE-PICTURE ALPHA for the clip under the playhead: its opacity keyframe envelope
     * multiplied by its master fade-knob factor - the same product
     * {@code OpacityExportShaderProgram} writes, and the same one the Canvas path puts on
     * {@code playerView}/{@code imagePreview}.
     *
     * <p>APPLIED TO THE BASE PICTURE ONLY, by {@link #drawPictureAlpha}, which runs after the
     * clip's own crop, colour grade and spine FxStack and BEFORE everything that composites on
     * top of it - the below-blend raster, the PiPs, the adjustment layers, the image overlays
     * and the captions. Those are drawn over the already-darkened picture at their own full
     * brightness. That is the owner's ruling ("the opacity should fade the CLIP, not everything
     * above it") and it is the export's own slot for the same multiply: step 6 of
     * {@code ExportManager.assembleClipVideoEffects}' canonical order, after the grade and
     * before the PiP / adjustment / OverlayEffect block.</p>
     *
     * <p>FADE TO BLACK, NOT TO TRANSPARENT - see {@link #PICTURE_ALPHA_FRAGMENT}.</p>
     *
     * <p>NO-OP AT 1: {@code drawFrame} skips the pass entirely unless this is below 1, so an
     * unfaded clip runs the identical pass list, ping-pong slots and all, that it ran before
     * this existed - byte-identical output for one float compare per frame.</p>
     */
    public void setPictureAlpha(float alpha) {
        float a = alpha < 0f ? 0f : (alpha > 1f ? 1f : alpha);
        if (a == pictureAlpha) return;
        pictureAlpha = a;
        requestFrame();
    }

    /**
     * The playhead clip's spine canvas transform, already resolved to a pose by
     * {@code Clip.spinePoseAt} - or null / an identity pose for the plain fit-centre.
     *
     * <p>Pass the array by value; it is published to the GL thread and must not be mutated
     * afterwards. An identity pose is stored as null so the draw loop's skip is one null test.</p>
     */
    public void setSpinePose(@Nullable float[] pose) {
        float[] next = pose != null
                && !com.fadcam.ui.faditor.model.SpineTransform.isIdentity(pose)
                ? pose.clone() : null;
        float[] cur = spinePose;
        if (next == null && cur == null) return;
        if (next != null && cur != null && java.util.Arrays.equals(next, cur)) return;
        spinePose = next;
        requestFrame();
    }

    /**
     * Stage {@code b} as the base frame instead of the decoder, or null to go back to the decoder.
     *
     * <p>This is what lets an IMAGE master clip be graded: there is no decoder callback behind a
     * still, so nothing would ever trigger a draw and the screen would simply not update. The
     * redraws come from the editor's playhead tick instead — {@code setCompositePlan} already
     * fires {@link #requestFrame} every tick and the flag there coalesces the burst — so this
     * setter only has to keep the reference fresh, not run a loop of its own.</p>
     *
     * <p>Ownership: see {@link #baseStill}. Hand over bitmaps you will retire through
     * {@link #stillTrash}, never ones you recycle yourself.</p>
     */
    public void setBaseStill(@Nullable android.graphics.Bitmap b) {
        if (b == baseStill) return;
        baseStill = b;
        requestFrame();
    }

    /**
     * GL pilot: full-frame raster of layer_image_overlay. Null means nothing to composite
     * (no visible images at this playhead), so the pass is skipped. Bitmap handed here
     * must be retired via stillTrash(), never recycled directly — see baseStill.
     */
    public void setLayerOverlayBitmap(@Nullable android.graphics.Bitmap b) {
        if (b == layerOverlayBitmap) return;
        android.graphics.Bitmap old = layerOverlayBitmap;
        if (old != null && old != b && !old.isRecycled()) {
            stillTrash.offer(old);
        }
        layerOverlayBitmap = b;
        requestFrame();
    }

    /**
     * Text/sprite layers below a blending image, rasterised as a full-frame bitmap at
     * video resolution. Composited BEFORE the blending image so the blend
     * has something to composite against — without it the blend sampled video. Null =
     * nothing below to promote. Pose-animated content below a blend rides the
     * texture-quad path (see setBelowBlendOverlays) — one predicate, one place.
     */
    public void setBelowBlendBitmap(@Nullable android.graphics.Bitmap b) {
        if (b == belowBlendBitmap) return;
        android.graphics.Bitmap old = belowBlendBitmap;
        if (old != null && old != b && !old.isRecycled()) {
            stillTrash.offer(old);
        }
        belowBlendBitmap = b;
        requestFrame();
    }

    /**
     * STU-5i: inside a cross-dissolve, the incoming clip's frame and how far the dissolve has
     * gone (0..1), or null to draw no dissolve. Once this chain owns the picture the player's
     * own alpha lands on nothing and a sibling bitmap would paint the incoming clip RAW over the
     * layers, so the chain mixes it in itself, before the layers above, as the export does.
     *
     * <p>Ownership passes here: hand over a bitmap nobody else recycles. A replaced one is
     * retired through {@link #stillTrash}.</p>
     */
    public void setDissolveIncoming(@Nullable android.graphics.Bitmap b, float mix) {
        float m = b == null ? 0f : Math.max(0f, Math.min(1f, mix));
        android.graphics.Bitmap old = dissolveIn;
        if (old == b && m == dissolveMix) return;
        if (old != null && old != b && !old.isRecycled()) stillTrash.offer(old);
        dissolveIn = b;
        dissolveMix = m;
        requestFrame();
    }

    /**
     * The incoming clip's own look (null: none), run on the frame of {@link #setDissolveIncoming}, which is then the
     * clip's raw one, before it is mixed in: the export's ClipPicture, at the editor's time {@code editorMs}.
     */
    public void setDissolveLook(@Nullable com.fadcam.ui.faditor.export.ClipPicture look, long editorMs) {
        if (look == dissolveLook && (look == null || editorMs == dissolveLookMs)) return;
        dissolveLookMs = editorMs;
        dissolveLook = look;
        requestFrame();
    }

    /** STU-5k: the transition's own shader for pass 2d, or null for the plain mix. */
    public void setTransitionShader(@Nullable TransitionShader s) {
        if (s == transitionShader) return;
        transitionShader = s;
        requestFrame();
    }

    /** STU-5i: true while a dissolve frame is handed over (its source changes are the caller's). */
    public boolean hasDissolveIncoming() {
        return dissolveIn != null;
    }

    /**
     * Pose-animated text/sprite below a blending image — per-item textured quads (spec §3).
     * Each Pip carries its own bitmap at authored size (OverlayTextureCache, 1.5×) and is drawn
     * via the existing Pip path (cx,cy,halfW,halfH,rotationDeg,alpha) — no second transform pipeline.
     * Null or empty clears the quads.
     */
    public void setBelowBlendOverlays(@Nullable java.util.List<Pip> pips) {
        belowBlendOverlays = pips == null || pips.isEmpty() ? null : new java.util.ArrayList<>(pips);
        requestFrame();
    }

    /** Captions — raster per cue at authored size, quad per frame (SPEC_20260829_CAPTIONS_GL §3.1). */
    public void setCaptionOverlays(@Nullable java.util.List<Pip> pips) {
        captionOverlays = pips == null || pips.isEmpty() ? null : new java.util.ArrayList<>(pips);
        requestFrame();
    }

    /** Pilot measurement: reset frame-time stats */
    public void resetPilotStats() {
        pilotFrameCount = 0;
        pilotTotalFrameNs = 0;
        pilotMaxFrameNs = 0;
        pilotLastFrameNs = 0;
    }
    public long getPilotFrameCount() { return pilotFrameCount; }
    public long getPilotAvgFrameNs() { return pilotFrameCount == 0 ? 0 : pilotTotalFrameNs / pilotFrameCount; }
    public long getPilotMaxFrameNs() { return pilotMaxFrameNs; }
    public long getPilotLastFrameNs() { return pilotLastFrameNs; }
    public int getPilotLayerBitmapBytes() {
        android.graphics.Bitmap b = layerOverlayBitmap;
        return b == null || b.isRecycled() ? 0 : b.getByteCount();
    }

    /**
     * Redraw with current state even if no new decoder frame arrived (a paused scrub).
     *
     * <p>COALESCED. {@code sync()} pushes size, rotation, grade, layers and the PiP every tick,
     * and each setter used to post its own draw — four or five complete video-resolution chain
     * renders per frame, on top of the one {@code onFrameAvailable} posts. The flag collapses a
     * burst into the single draw the caller actually wanted.</p>
     */
    public void requestFrame() {
        Handler h = glHandler;
        if (h == null) return;
        // STU-6a: while the decoder is delivering frames, a state change rides the next one
        // instead of drawing the same picture again (see PreviewDrawPacer for the Note 9 numbers).
        paced(h, drawPacer.onStateChange(System.nanoTime()));
    }

    /** Act on a {@link PreviewDrawPacer} answer: draw now, nothing, or check again later. */
    private void paced(@NonNull Handler h, long answer) {
        if (answer == PreviewDrawPacer.RIDES_NEXT_FRAME) return;
        if (answer == PreviewDrawPacer.DRAW_NOW) { drawSoon(); return; }
        h.postDelayed(() -> paced(h, drawPacer.onCheck(System.nanoTime())),
                answer / 1_000_000L + 1L);
    }

    /** A new decoder (or PiP decoder) frame: always drawn, and it carries any pending state. */
    private void frameArrived() {
        drawPacer.onDecoderFrame(System.nanoTime());
        drawSoon();
    }

    /** One coalesced draw on the GL thread. */
    private void drawSoon() {
        Handler h = glHandler;
        if (h == null) return;
        if (!drawPending.compareAndSet(false, true)) return;
        h.post(() -> {
            drawPending.set(false);
            drawFrame();
        });
    }

    private final PreviewDrawPacer drawPacer = new PreviewDrawPacer();

    private final java.util.concurrent.atomic.AtomicBoolean drawPending =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    // ── TextureView lifecycle ────────────────────────────────────────────────────────────────

    @Override
    public void onSurfaceTextureAvailable(@NonNull SurfaceTexture st, int w, int h) {
        surfaceW = w;
        surfaceH = h;
        HandlerThread t = new HandlerThread("fx-preview-gl");
        t.start();
        glThread = t;
        glHandler = new Handler(t.getLooper());
        final Thread last = stopping;
        stopping = null;
        glHandler.post(() -> {
            // The one before may still be starting up or letting go, and both work on the same fields.
            if (last != null) try { last.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            setupGl(st);
        });
    }

    @Override
    public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture st, int w, int h) {
        surfaceW = w;
        surfaceH = h;
        requestFrame();
    }

    /**
     * Returning true hands the {@link SurfaceTexture} back to the framework to release, so the
     * EGL window surface built on it MUST already be gone — see the same note on
     * {@link ChromaKeyTextureView}, where releasing out of order is a driver use-after-free that
     * crashes at a stack naming neither this class nor GL.
     */
    @Override
    public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture st) {
        presented = false;
        shownPlan = 0;
        answerDrawn(drawnWait);
        HandlerThread t = glThread;
        releaseGl();
        if (t != null) {
            try {
                t.join(500);
                if (t.isAlive()) {
                    FLog.w(TAG, "GL thread did not stop; keeping the SurfaceTexture");
                    stopping = t;
                    return false;
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(@NonNull SurfaceTexture st) {
        if (!presented) {
            presented = true;
            post(() -> {
                SurfaceListener l = surfaceListener;
                if (presented && l != null) l.onFxFirstFrame();
            });
        }
        Runnable r = whenPresented;
        whenPresented = null;
        if (r != null) post(r);     // not from inside the draw this is called in
    }

    /** Main thread: a frame has been on screen since this view was last shown. */
    private boolean presented;
    @Nullable private Runnable whenPresented;

    /**
     * Runs {@code r} once a frame of this view is on screen (at once if one is); null forgets the last one asked for.
     * What this view replaces stays up until then: starting the chain takes about 130 ms on the Note 9, and hiding the
     * photo at once left the picture black for that long (2026-12-22).
     */
    void whenPresented(@Nullable Runnable r) {
        whenPresented = null;
        if (r == null) return;
        if (presented) r.run(); else whenPresented = r;
    }

    public boolean isPresented() {
        return presented;
    }

    /** The view is being hidden: what it shows next time counts from its next frame. */
    void forgetPresented() {
        presented = false;
        shownPlan = 0;
        whenPresented = null;
        answerDrawn(drawnWait);
    }

    /** Whoever waits for a clip's live picture to be drawn here; see {@link #whenPipDrawn}. */
    private record PipWait(String clipId, Runnable then) {}
    @Nullable private volatile PipWait pipWait;

    /**
     * Runs {@code then} once, on the main thread, when a frame begun after this call has drawn {@code clipId} from its live
     * decoder and gone to the screen. Never, if that frame never comes. A null forgets the last one asked for. What shows
     * that film meanwhile stays up until then: the first frame waits for the decoder and for its program to be built, which
     * took seconds on a slow device while the film was nowhere to be seen (STU-overlayblink).
     */
    void whenPipDrawn(@Nullable String clipId, @Nullable Runnable then) {
        pipWait = clipId == null || then == null ? null : new PipWait(clipId, then);
        if (pipWait != null) requestFrame();
    }

    /** Whoever waits for the plan of this {@link CompositePlan#number}, or a later one, to be drawn. */
    private record DrawnWait(long plan, Runnable then) {}
    @Nullable private volatile DrawnWait drawnWait;
    /** Main thread: how many plans were published. */
    private long plansSet;

    /**
     * Main thread, before the next {@link #setCompositePlan}: runs {@code then} once, on the main thread, when the first frame of
     * that plan has gone to the screen, or when none will come (the draw failed, the view is hidden or gone). A later call takes
     * the place of an earlier one. What this view gives back to its own view stays hidden there until then: until that frame this
     * one still shows it (STU-casedouble). Asked for after the plan was set, that first frame answered nobody, and the title was
     * nowhere until the second (STU-caseblink).
     */
    public void whenDrawn(@NonNull Runnable then) {
        drawnWait = new DrawnWait(plansSet + 1, then);
    }

    /** The overlay layer, which shows its small pictures itself until this view has drawn them. */
    @Nullable private volatile DrawnWait stillsWait;

    /**
     * Main thread, before the next {@link #setCompositePlan}: runs {@code then} once, on the main thread, when a frame of that plan
     * or a later one has drawn a still picture and gone to the screen. Never, if none does: this device cannot draw them, and what
     * shows them meanwhile stays. A null forgets the last one asked for (STU-openlook).
     */
    void whenStillsDrawn(@Nullable Runnable then) {
        stillsWait = then == null ? null : new DrawnWait(plansSet + 1, then);
    }

    /** The editor, which shows a title itself until this view has drawn it. */
    @Nullable private volatile DrawnWait takenWait;

    /** The {@link CompositePlan#number} last drawn whole and gone to this view's screen; 0 for none since it was last shown. */
    private volatile long shownPlan;

    /**
     * Main thread: runs {@code then} once a frame of the plan that is being made now ({@code planning}), or else of the newest one, has
     * gone to the screen; at once if it has. Never, if none does. A null forgets the last one asked for. The first frame seen here can
     * still be one of an older plan, without the title that the newest has (STU-openlook).
     */
    public void whenTaken(@Nullable Runnable then, boolean planning) {
        if (then == null) { takenWait = null; return; }
        long plan = planning ? plansSet + 1 : plansSet;
        takenWait = new DrawnWait(plan, then);      // before shownPlan is read: the drawing thread writes that and then reads this
        if (shownPlan < plan) return;
        takenWait = null;
        then.run();
    }

    /** Main thread: told once each time this view's first input for a small video is made. */
    @Nullable private Runnable pipInputReady;

    void whenPipInputReady(@Nullable Runnable r) { pipInputReady = r; }

    /**
     * Any thread: {@code waiting} is answered, unless another has taken its place. At the front of the queue: this view's new
     * picture has by then asked for the next screen frame, and Android keeps back whatever is posted behind that until it is
     * shown, one frame with the title nowhere (run 53000790426).
     */
    private void answerDrawn(@Nullable DrawnWait waiting) {
        if (waiting == null) return;
        main.postAtFrontOfQueue(() -> {
            if (drawnWait != waiting) return;
            drawnWait = null;
            waiting.then().run();
        });
    }

    @Override
    public void onFrameAvailable(SurfaceTexture st) {
        frameArrived();
    }

    // ── GL thread ────────────────────────────────────────────────────────────────────────────

    private void setupGl(@NonNull SurfaceTexture output) {
        try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            EGL14.eglInitialize(eglDisplay, version, 0, version, 1);
            int[] cfgAttr = {
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_NONE
            };
            EGLConfig[] cfgs = new EGLConfig[1];
            int[] numCfg = new int[1];
            if (!EGL14.eglChooseConfig(eglDisplay, cfgAttr, 0, cfgs, 0, 1, numCfg, 0)
                    || numCfg[0] == 0) {
                throw new RuntimeException("no RGBA8888 ES2 EGL config");
            }
            eglContext = EGL14.eglCreateContext(eglDisplay, cfgs[0], EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, cfgs[0], output,
                    new int[]{EGL14.EGL_NONE}, 0);
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext);

            // EVERY LATCH RESETS HERE. degraded/failedKey/compiledKey used to survive
            // surface recreation, so one transient exception -- a driver hiccup, a
            // target FBO that failed once because the video size was still 0 -- left the
            // preview showing raw ungraded video for the rest of the session, and
            // rotating the device did not clear it. Worse, while degraded the PiP
            // composite is skipped too while its own View is held at alpha 0, so the PiP
            // vanished outright rather than merely losing its grade.
            degraded = false;
            failedKey = null;
            compiledKey = null;
            avatarBaseStageUnavailable = false;
            stageProgram = buildProgram(FxGlSource.VERTEX_SHADER, STAGE_FRAGMENT);
            stageStillProgram = buildProgram(FxGlSource.VERTEX_SHADER, STAGE_STILL_FRAGMENT);
            presentProgram = buildProgram(FxGlSource.VERTEX_SHADER, FxGlSource.PASSTHROUGH_FRAGMENT);
            gradeProgram = buildProgram(FxGlSource.VERTEX_SHADER,
                    com.fadcam.ui.faditor.effects.ColorGradeGlSource.PREVIEW_FRAGMENT);
            cropProgram = buildProgram(FxGlSource.VERTEX_SHADER, CROP_FRAGMENT);
            pictureAlphaProgram =
                    buildProgram(FxGlSource.VERTEX_SHADER, PICTURE_ALPHA_FRAGMENT);
            spineTransformProgram = buildProgram(FxGlSource.VERTEX_SHADER,
                    com.fadcam.ui.faditor.model.SpineTransform.fragmentShader("vFxUv"));
            layerProgram = buildProgram(FxGlSource.VERTEX_SHADER, LAYER_FRAGMENT);
            dissolveProgram = buildProgram(FxGlSource.VERTEX_SHADER, DISSOLVE_FRAGMENT);
            // The PiP programs are compiled lazily by pipProgramFor, because their source
            // depends on each object's effect stack. Any ids cached from a previous surface
            // belong to a destroyed context — clearing the maps is not optional.
            pipPrograms.clear();
            shapesCompiled.clear();
            stillTexIds.clear();
            stillUploaded.clear();
            // SPEC E mesh stamp belongs to the dead context too — drop its ids (deleting unknown
            // names is a defined no-op) so the next meshed frame rebuilds them lazily. No bend
            // still costs nothing: renderToStamp returns before creating anything when idle.
            try { meshStamp.release(); } catch (Exception ignored) { }
            liveMeshCopy.release();
            releaseAuthoredMeshExposure();
            releaseAvatarShutter();
            // Same for the PiP inputs: whatever sits in these slots names objects in a context
            // that no longer exists, and ensurePipInputs decides "already built" from the count.
            java.util.Arrays.fill(pipTextures, null);
            java.util.Arrays.fill(pipSurfaces, null);
            java.util.Arrays.fill(pipHasFrame, false);
            // Same reasoning for the bitmap BASE: its texture id belonged to the dead context.
            baseStillTexId = 0;
            baseStillUploaded = null;
            layerOverlayTexId = 0;
            layerOverlayUploaded = null;
            belowBlendTexId = 0;
            belowBlendUploaded = null;
            dissolveTexId = 0;
            dissolveUploaded = null;
            if (dissolveLookDrawn != null) dissolveStage.forget();
            lookTable = null;
            lookedPicture = new LookedPicture();
            transitionPrograms.clear();
            overlayTexIds.clear();
            overlayUploaded.clear();
            overlayKeysInFrame.clear();
            resetPilotStats();

            oesTexId = newOesTexture();

            inputTexture = new SurfaceTexture(oesTexId);
            inputTexture.setOnFrameAvailableListener(this);
            inputSurface = new Surface(inputTexture);

            // The PiP's first input, made alongside the master's. Costs one texture and one
            // SurfaceTexture on a project that never uses a PiP; building it lazily instead
            // would mean creating GL objects from whichever thread noticed, which is the kind
            // of cross-thread GL that fails intermittently rather than loudly. The inputs ABOVE
            // it are built lazily — but still on this thread, from ensurePipInputs.
            livePipInputs = 0;
            ensurePipInputs();

            final Surface ready = inputSurface;
            final Thread mine = Thread.currentThread();
            main.post(() -> {
                // Taken away while this was starting (a slow phone): "lost" was said already, and the film handed to
                // this surface now would play into nothing, black until the editor is opened again.
                if (glThread != mine) return;
                SurfaceListener l = surfaceListener;
                if (l != null) l.onFxInputSurfaceReady(ready);
            });
        } catch (Exception e) {
            FLog.e(TAG, "GL setup failed; the live FX preview is unavailable", e);
            // From the main thread, as every other release: the film goes back to its own view there, and the player closed
            // the whole app when that was asked of it here. Not when a newer surface has started a thread of its own.
            final Thread mine = Thread.currentThread();
            main.post(() -> { if (glThread == mine) releaseGl(); });
        }
    }

    /**
     * Build any PiP inputs that have been asked for and do not exist yet, and publish each new
     * surface to the main thread. GL thread only — it is called from {@code setupGl} and from
     * the top of {@code drawFrame}, which are the two places the context is guaranteed current.
     *
     * <p>Each slot is published separately and the decoder side treats an unpublished slot as
     * "not live yet", so the window between asking for a second input and getting one shows the
     * cached still rather than a hole.</p>
     */
    private void ensurePipInputs() {
        int want = Math.min(MAX_LIVE_PIPS, Math.max(1, wantPipInputs));
        for (int slot = livePipInputs; slot < want; slot++) {
            final int s = slot;
            pipTexIds[s] = newOesTexture();
            SurfaceTexture st = new SurfaceTexture(pipTexIds[s]);
            st.setOnFrameAvailableListener(t -> {
                pipHasFrame[s] = true;
                frameArrived();
            });
            pipTextures[s] = st;
            final Surface surface = new Surface(st);
            pipSurfaces[s] = surface;
            livePipInputs = s + 1;
            final Thread mine = Thread.currentThread();
            main.post(() -> {
                if (glThread != mine) return;           // as for the film's own surface
                SurfaceListener l = surfaceListener;
                if (l != null) l.onFxPipSurfaceReady(surface, s);
                if (s == 0 && pipInputReady != null) pipInputReady.run();
            });
        }
    }

    /** An external-OES texture with the clamped, linear sampling every decoder input wants. */
    private int newOesTexture() {
        int[] ids = new int[1];
        GLES20.glGenTextures(1, ids, 0);
        int id = ids[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, id);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return id;
    }

    private final PreviewMotionClock motionClock = new PreviewMotionClock();
    @Nullable private PreviewMotionClock.Frame motionFrame;
    private volatile boolean motionClockActive;
    @Nullable private volatile MotionPreviewReadback motionReadback;
    private volatile boolean motionPreviewTiming;
    private long lastTimedMotionFrameUs = Long.MIN_VALUE;

    private static final long FAST_FOOTAGE_MAX_GAP_US = IndexedFootageMedia.MAX_GAP_US;

    record FastFootageInput(String sourceKey, long startUs, long endUs, float speed,
                            MotionShutter.Controls shutter,
                            com.fadcam.ui.faditor.motion.ShutterKeys keys, android.net.Uri uri,
                            long sourceStartUs, long sourceEndUs) {
        /** The shutter at an editor (timeline) time, with the card's keys applied. */
        MotionShutter.Controls shutterAt(long editorUs) { return keys.at(editorUs / 1000L, shutter); }
    }

    private record FastFootageExposure(FastFootageInput input, MotionBreaks fences) {}
    private record FootagePause(boolean paused, long epoch) {}

    @Nullable private volatile FastFootageExposure fastFootage;
    @Nullable private volatile PreviewIndexedFlow indexedFootage;
    private volatile FootagePause footagePause = new FootagePause(false, 0);
    @Nullable private FastFootagePreviewOwner footageFlow;
    @Nullable private FastFootageGatherGl footageGather;
    private boolean fastFootageFailed;
    @Nullable private HighFootageGatherGl highFootageGather;
    /** STU-7 video trails: the playing preview's earlier frames (the export keeps its own). */
    @Nullable private FootageTrailRings footageTrail;
    /** Debug only: which footage route drew the last frame, logged with a motion readback. */
    private String footageRouteForReadback = "none";
    /** Debug only: draw the one-frame blur under a footage trail (the emulator's planted fault). */
    private volatile boolean footageTrailOff;
    /**
     * What the trail's earlier frames follow on from: the source, the clock run and the newest
     * frame kept. Its own, not the one-frame route's history, which is also dropped whenever the
     * flow is only late or frames are far apart; the trail ends only where the export's does.
     */
    @Nullable private LiveFlowGl.SourceGeometry footageTrailSource;
    private long footageTrailEpoch;
    private long footageTrailNewestPts = Long.MIN_VALUE;
    /** The frame step the trail was last drawn with: a paused frame's own may be unknown. */
    private long footageTrailPeriodUs;
    @Nullable private FlowPairTexturesGl highFootageFlow;
    @Nullable private FlowPairTexturesGl pausedFootageAfter;
    @Nullable private PausedFootageColorWorker pausedColorWorker;
    @Nullable private PausedFootageColorWorker.Colors pausedColors;
    private boolean loggedPausedGather;
    private boolean highFootageFailed;
    private final int[][] highFootageTargets = new int[2][2];
    private int highFootageWidth, highFootageHeight;
    private int newestFootageSlot;
    @Nullable private LiveFlowGl.SourceGeometry highFootageGeometry;
    private long highFootageEpoch;
    private long previousFootagePts = Long.MIN_VALUE, newestFootagePts = Long.MIN_VALUE;
    // x, y, width, height of the viewport that actually staged the decoder, then source size.
    private final int[] footageStage = new int[6];

    /** Published synchronously by the current player's application-thread listener. */
    void setPausedFootage(boolean paused) {
        var previous = footagePause;
        if (previous.paused() != paused) footagePause = new FootagePause(paused, previous.epoch() + 1);
        if (paused || previous.paused()) requestFrame();
    }

    /** Published on the editor thread. Null selects the regular sharp footage path. */
    void setFastFootageInput(@Nullable FastFootageInput input) {
        var previous = fastFootage;
        if (java.util.Objects.equals(input, previous == null ? null : previous.input())) return;
        if (input == null) {
            var indexed = indexedFootage;
            indexedFootage = null;
            if (indexed != null) indexed.close();
        } else if (previous == null || !previous.input().sourceKey().equals(input.sourceKey())
                || previous.input().sourceStartUs() != input.sourceStartUs()
                || previous.input().sourceEndUs() != input.sourceEndUs()) {
            var context = getContext().getApplicationContext();
            var indexed = indexedFootage;
            if (indexed == null) {
                indexed = new PreviewIndexedFlow(() -> IndexedFootageMedia.cache(context),
                        this::requestFrame);
            }
            indexed.setSource(new PreviewIndexedFlow.Source(input.sourceKey(), input.sourceStartUs(),
                    input.sourceEndUs(), cancelled -> IndexedFootageMedia.open(
                            context, input.uri(), cancelled)));
            indexedFootage = indexed;
        }
        fastFootage = input == null ? null : new FastFootageExposure(input,
                new MotionBreaks.Builder().add(input.startUs()).add(input.endUs()).build());
        requestFrame();
    }

    public void enableMotionPreviewTiming() {
        if (com.fadcam.BuildConfig.DEBUG) motionPreviewTiming = true;
    }

    PreviewMotionClock motionClock() { return motionClock; }

    void setMotionClockActive(boolean active) { motionClockActive = active; }

    /** STU-7j: the decoder is playing (not paused or scrubbing); see {@link #PLAYING_BLUR_LONG_SIDE}. */
    void setMotionPlaying(boolean playing) { motionPlaying = playing; }

    private volatile boolean motionPlaying;

    /**
     * STU-6a round 3: the editor's player is playing. A playing frame's chain works at the size
     * it is shown at ({@link PreviewWorkSize}); the pause edge redraws the held frame at the
     * source's size, so the frame the user stops on is the exact one. Unlike
     * {@link #motionPlaying} this does not depend on a motion clock being bound.
     */
    void setPreviewPlaying(boolean playing) {
        boolean was = previewPlaying;
        previewPlaying = playing;
        if (was && !playing) requestFrame();
    }

    private volatile boolean previewPlaying;

    /**
     * Echo Trails keeps earlier frames at the working size; resizing them on every play/pause
     * would wipe the trail the paused frame shows, so a stack with one keeps the source's size.
     */
    private static boolean remembersFrames(@Nullable CompositePlan composite) {
        if (composite == null) return false;
        for (Layer layer : composite.layers) {
            for (FxCompiler.Pass p : layer.plan.passes) {
                if (p.feedback) return true;
            }
        }
        return false;
    }

    /**
     * STU-7j: while a PLAYING frame draws a motion blur shutter, the chain works at the plan's
     * gate size (MOTION_BLUR_PLAN §8: 720p, long side 1280) rather than the source's (1080p for
     * phone video, where even the 16-tap preview program added 4.8-8.1 ms on the Note 9). The
     * finished frame is blitted to the view either way, which is smaller than both on a phone.
     * Sampler effects keep their meaning: {@code uTexel} stays one SOURCE pixel
     * ({@link #texelScale}), so a radius covers the same part of the picture, sampled coarser.
     * Paused frames, scrubbing and test readbacks stay at the source's size: the picture the user
     * stops on is the exact one.
     */
    static final int PLAYING_BLUR_LONG_SIDE = PreviewWorkSize.PLAYING_BLUR_LONG_SIDE;

    /** Working size over source size for this frame (1 unless {@link PreviewWorkSize} shrinks it). */
    private float texelScale = 1f;

    /** True when this frame's plan draws a rigid shutter (the spine's, a rung's or a PiP's). */
    private boolean drawsShutter(@Nullable CompositePlan composite) {
        if (spineShutter != null) return true;
        if (composite == null) return false;
        for (Rung rung : composite.rungs) {
            if (rung.pipShutter != null || rung.shutter != null) return true;
        }
        return false;
    }

    public void requestMotionReadback(@NonNull MotionPreviewReadback capture) {
        if (com.fadcam.BuildConfig.DEBUG) motionReadback = capture;
    }

    /**
     * Debug builds only (STU-6a r3): read the held frame's finished chain twice, at the source's
     * size ({@code fx_pair_source_0.png}) and at the size a PLAYING frame works at
     * ({@code fx_pair_shown_0.png}), into the app's cache. The emulator check scales the first
     * down to the second and reports how far apart they are per effect.
     */
    public void requestSizePair(@NonNull android.content.Context context) {
        if (!com.fadcam.BuildConfig.DEBUG) return;
        sizePairSource = new MotionPreviewReadback(context, 0L, "fx_pair_source_");
        sizePairShown = new MotionPreviewReadback(context, 0L, "fx_pair_shown_");
        sizePairPass = 1;
        drawSoon();
    }

    /** 0 = no size-pair check; 1 = drawing the source-size frame; 2 = the playing-size one. */
    private volatile int sizePairPass;
    @Nullable private MotionPreviewReadback sizePairSource, sizePairShown;

    /** Debug builds only: the playing preview ignores footage trails (MotionFootageTrailTest's fault). */
    public void disableFootageTrailForTest() {
        if (com.fadcam.BuildConfig.DEBUG) footageTrailOff = true;
    }

    private void drawFrame() {
        if (eglSurface == EGL14.EGL_NO_SURFACE || inputTexture == null) return;
        long frameStartNs = System.nanoTime();
        drawPacer.onDrawStart();   // this draw reads the newest state (STU-6a)
        final PipWait waiting = pipWait;
        boolean waitedDrawn = false, stillDrawn = false;
        try {
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext);
            // Retired stills are freed HERE, before any upload can touch them — see stillTrash.
            for (android.graphics.Bitmap b; (b = stillTrash.poll()) != null; ) b.recycle();
            // A newly requested PiP input is built here, on the one thread that may make GL
            // objects for this context.
            if (livePipInputs < wantPipInputs) ensurePipInputs();
            inputTexture.updateTexImage();
            inputTexture.getTransformMatrix(texMatrix);
            motionFrame = motionClockActive ? motionClock.latch(inputTexture.getTimestamp()) : null;

            int vw = videoW > 0 ? videoW : surfaceW;
            int vh = videoH > 0 ? videoH : surfaceH;
            if (vw <= 0 || vh <= 0) return;
            final Scene told = scene;   // once for the whole frame: its plan and its look are of one moment
            final Worn old = wornBefore(told, inputTexture.getTimestamp());
            final Scene now = old == null ? told : wornScene(told, old);
            drawn = old == null ? shapeOfFrame() : old.shape;
            drawnOld = old != null;
            if (drawnOld && !previewPlaying) {   // nothing else draws again once the next clip's picture is given up
                main.removeCallbacks(lookAgain);
                main.postDelayed(lookAgain, 1000);
            }
            final CompositePlan cp = now.plan();
            // A playing frame works at the size it is shown at, a playing blurred frame at the
            // STU-7j gate, a paused one at the source's; see PreviewWorkSize.
            boolean shutterPlaying = motionPlaying && motionClockActive && motionFrame != null
                    && drawsShutter(cp);
            // Footage motion blur keeps its trail rings at the source's size, so its playing
            // trail and the resting trail it leaves on pause stay one picture.
            int[] work = PreviewWorkSize.choose(vw, vh, surfaceW, surfaceH, previewPlaying,
                    shutterPlaying, degraded || motionReadback != null || remembersFrames(cp)
                            || fastFootage != null);
            int pairPass = sizePairPass;
            if (com.fadcam.BuildConfig.DEBUG && pairPass != 0) {
                // The size-pair check: the same held frame at the source's size, then at the
                // size a playing frame works at.
                work = pairPass == 1 ? new int[]{vw, vh}
                        : PreviewWorkSize.choose(vw, vh, surfaceW, surfaceH, true, false, false);
            }
            texelScale = work[0] / (float) vw;
            vw = work[0];
            vh = work[1];

            ensureTargets(vw, vh);
            if (targets[0] == null) {   // FBO allocation failed; it already logged
                answerDrawn(drawnWait);
                return;
            }

            // 1 — OES into an ordinary 2D texture, decoder transform applied once.
            FastFootageExposure footage = fastFootage;
            AvatarShutter avatar = cp != null && cp.rungs.size() == 1 ? cp.rungs.get(0).avatar : null;
            boolean avatarBase = !degraded && motionFrame != null && footage == null
                    && avatar != null && avatar.nativeBase()
                    && drawn.crop == null && drawn.rotation == 0 && drawn.sourceW == vw && drawn.sourceH == vh;
            boolean stagedVideo = drawStage(vw, vh, footage != null ? footageStage : null, avatarBase);
            var indexed = indexedFootage;
            if (!degraded && motionClockActive) prepareShutterPrograms(cp, vw, vh);
            int cur = drawFootage(footage, indexed, stagedVideo, vw, vh);

            // 1b — the CLIP CROP, BEFORE the grade — the export chain's order
            //     (rotate → crop → grade). Fit-centred with transparent bars, matching what
            //     media3's Crop plus the trailing SCALE_TO_FIT Presentation actually write:
            //     see CROP_FRAGMENT. A failed pass leaves the frame uncropped rather than
            //     half-cropped; the setter's null restores full frame on the next sync tick.
            float[] cropRect = drawn.crop;
            if (!degraded && cropRect != null && cropRect.length == 4) {
                cur = drawCrop(cropRect, cur, vw, vh);
            }

            // 2 — the CLIP grade, before any composited item, exactly as the export chain
            //     orders them (ExportManager:2560 against the PiP block at :2714).
            Grade g = now.look() == null ? null : now.look().grade();
            var table = now.look() == null ? null : now.look().table();
            boolean graded = !degraded && g != null && g.rendersAnything();
            boolean looked = !degraded && table != null && lookReady(table);
            if (looked) {
                // First, as in the film: an export is made from a saved copy, whose sliders are effect cards, and those run
                // after the table. The table is on the clip before it lies on the canvas: the bars beside it stay black.
                int dst = cur == 1 ? 0 : 1;   // a cropped picture is in 1 already
                lookTarget(dst, clipRect(cropRect, vw, vh), vw, vh);
                lookTable.draw(table, targets[cur][0]);
                GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
                cur = dst;
            }
            if (graded) {
                int dst = cur == 1 ? 0 : 1;
                drawGrade(g, cur, dst, vw, vh);
                cur = dst;
            }

            // 2a — the MASTER (spine) clip's OWN FxStack, over the whole frame, after the crop
            //      and the legacy grade and before anything is composited on top. That is the
            //      export's position for it (ExportManager:3150, after the canvas Presentation,
            //      before the below-blend pass / PiP loop / adjustment inserts / caption
            //      overlay), and the reason it is not simply rung 0 of the walk below.
            //
            //      COSTS NOTHING WHEN THERE IS NOTHING: spineLayerIndex is -1 unless
            //      FxLivePreviewController found an active stack on the playhead clip, and
            //      -1 skips the whole block — no pass, no ping-pong flip, no FBO.
            boolean layersReady = false;
            if (!degraded && cp != null) {
                layersReady = cp.layers.isEmpty() || ensurePrograms(cp.layers);
                if (layersReady && cp.spineLayerIndex >= 0
                        && cp.spineLayerIndex < cp.layers.size()
                        && cp.spineLayerIndex < compiled.size()) {
                    cur = drawOneLayer(cp.layers.get(cp.spineLayerIndex),
                            compiled.get(cp.spineLayerIndex), cp.spineLayerIndex, vw, vh, cur);
                }
            }

            // 2b0 — THE SPINE CANVAS TRANSFORM: where this clip's picture SITS on the canvas.
            //       After the crop, the grade and the spine FxStack (so an effect belongs to the
            //       clip and travels with it); before the opacity multiply and before ANYTHING
            //       that composites on top — the below-blend raster, the PiPs, the adjustment
            //       layers, the image overlays, the captions. Those keep their own canvas
            //       coordinates and deliberately do NOT move with the clip.
            //
            //       That is the export's own slot for SpineTransformExportEffect (after the
            //       canvas Presentation and the FxStack, before OpacityExportEffect), and the
            //       pass itself compiles the same shader and uploads the same uniforms from the
            //       same SpineTransform methods the exporter calls.
            //
            //       COSTS NOTHING WHEN THERE IS NOTHING: setSpinePose stores null for an
            //       identity pose, and null skips the whole block — no pass, no ping-pong flip,
            //       no clear.
            if (!degraded) cur = drawSpineWithShutter(cur, vw, vh);
            // 2b' — the main clip's MASK, after its place and before its fade: the film's slot (ClipPicture).
            if (!degraded) cur = drawSpineMask(cur, vw, vh);

            // 2c — THE CLIP FADE / OPACITY, on the base picture and nothing else. After the
            //      crop, the grade and the spine FxStack; before the below-blend raster, the
            //      PiPs, the adjustment layers, the image overlays and the captions — the
            //      export's own slot for OpacityExportEffect. Skipped whole at alpha 1.
            float pa = drawn.alpha;
            if (!degraded && pa < 1f) cur = drawPictureAlpha(cur, vw, vh);

            // 2d — STU-5i: a cross-dissolve's incoming clip, mixed into the base picture before
            //      anything composites on top (the export blends the two clips, then runs the
            //      layers above over the blend). Skipped whole when no dissolve is handed over.
            android.graphics.Bitmap dIn = dissolveIn;
            if (!degraded && dIn != null && !dIn.isRecycled() && dissolveMix > 0f) {
                cur = drawDissolve(dIn, cur, vw, vh);
            }

            // 2b — text/sprite below a blending image — two paths (one predicate, one place):
            // 2b1: full-frame raster for static/fallback content, composited BEFORE the blend
            // 2b2: per-item textured quads for pose-animated content (spec §3) — raster once at
            //      authored size (1.5×), quad per frame via Pip path (no second pipeline)
            android.graphics.Bitmap belowBmp = belowBlendBitmap;
            if (!degraded && belowBmp != null && !belowBmp.isRecycled() && layerProgram != 0) {
                int dst = cur == 0 ? 1 : 0;
                if (drawBelowBlend(belowBmp, cur, dst, vw, vh)) cur = dst;
            }
            overlayKeysInFrame.clear();
            java.util.List<Pip> overlays = belowBlendOverlays;
            if (!degraded && overlays != null && !overlays.isEmpty() && layerProgram != 0) {
                for (Pip p : overlays) {
                    cur = drawOverlayPip(p, cur, vw, vh);
                }
            }

            // 3 — the composited items, bottom→top, in the EXPORT's chain order: each PiP
            //     drawn over the frame so far, each adjustment layer grading what is beneath
            //     it. One ordering (LayerPreviewController.orderedCompositedItems) feeds both
            //     renderers, so a layer between two PiPs grades only the lower one here,
            //     exactly as in the file — and EVERY visible PiP is composited, the live one
            //     from its decoder surface and the rest from their cached stills, rather than
            //     the sibling-View stills that used to paint UNGRADED over this chain.
            stillKeysInFrame.clear();
            matteKeysInFrame.clear();
            if ((avatarSource != null || failedAvatarSource != null)
                    && (cp == null || cp.rungs.stream().noneMatch(r -> r.avatar != null))) {
                releaseAvatarShutter();
            }
            // `cp` and `layersReady` were resolved at 2a above — ONE ensurePrograms call per
            // frame, over the one layer list that now also carries the spine stack.
            if (!degraded && cp != null) {
                for (int ri = 0; ri < cp.rungs.size(); ri++) {
                    Rung r = cp.rungs.get(ri);
                    if (r.pip != null) {
                        int before = cur;
                        cur = drawRung(r, cur, vw, vh);
                        if (waiting != null && cur != before && r.pip.still == null
                                && waiting.clipId().equals(r.pip.clipId)) waitedDrawn = true;
                        if (cur != before && r.pip.still != null) stillDrawn = true;
                    } else if (layersReady && r.layerIndex >= 0
                            && r.layerIndex < cp.layers.size() && r.layerIndex < compiled.size()) {
                        cur = drawOneLayer(cp.layers.get(r.layerIndex),
                                compiled.get(r.layerIndex), r.layerIndex, vw, vh, cur);
                    }
                }
            }
            // Captions LAST, over every image, PiP and adjustment layer — where the export draws
            // them (its final pass, after the text boxes). Drawn before the rungs they sat
            // BEHIND every image overlay in the preview while the file showed them in front
            // (JoyRaptor, 2026-09-24: "Preview, icon, and export need to ALWAYS AGREE").
            java.util.List<Pip> caps = captionOverlays;
            if (!degraded && caps != null && !caps.isEmpty() && layerProgram != 0) {
                for (Pip p : caps) {
                    cur = drawOverlayPip(p, cur, vw, vh);
                }
            }
            evictUnusedOverlays();
            evictUnusedStills();
            evictUnusedMattes();

            // 3b — GL pilot: layer_image_overlay as a full-frame texture at its real z.
            // This composite sits AFTER the PiP/adjustment walk (which is bottom→top in
            // orderedVisualItems order) — layer_image_overlay is above PiPs and waveform per
            // the XML stack, so compositing here puts it where the Canvas would have painted
            // over the GL surface unconditionally. With this, the promote rules for this
            // layer can eventually be deleted; for the pilot they stay.
            android.graphics.Bitmap layerBmp = layerOverlayBitmap;
            if (!degraded && layerBmp != null && !layerBmp.isRecycled() && layerProgram != 0) {
                int dst = cur == 0 ? 1 : 0;
                if (drawLayerOverlay(layerBmp, cur, dst, vw, vh)) cur = dst;
            }

            MotionPreviewReadback capture = motionReadback;
            if (com.fadcam.BuildConfig.DEBUG && capture != null && motionFrame != null
                    && !degraded && capture.accepts(motionFrame.editorTimeUs())) {
                motionReadback = null;
                FLog.i(TAG, "MOTION_READBACK editorUs=" + motionFrame.editorTimeUs()
                        + " footage=" + footageRouteForReadback);
                capture.capture(targets[cur][1], vw, vh, motionFrame.editorTimeUs());
            }
            if (com.fadcam.BuildConfig.DEBUG && pairPass != 0 && !degraded) {
                MotionPreviewReadback pair = pairPass == 1 ? sizePairSource : sizePairShown;
                if (pair != null) pair.capture(targets[cur][1], vw, vh, 0L);
                FLog.i(TAG, "FX_SIZE_PAIR pass=" + pairPass + " size=" + vw + "x" + vh
                        + " texelScale=" + texelScale);
                sizePairPass = pairPass == 1 ? 2 : 0;
                if (pairPass == 1) drawSoon();
            }

            // 4 — present the finished frame, fit-centred, at view resolution.
            drawPresent(targets[cur][0]);
            boolean swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface);
            if (waitedDrawn && swapped) {
                main.post(() -> {
                    if (pipWait != waiting) return;   // forgotten, or another film is waited for
                    pipWait = null;
                    waiting.then().run();
                });
            }
            DrawnWait forStills = stillsWait;
            if (forStills != null && stillDrawn && swapped && cp.number >= forStills.plan()) {
                main.postAtFrontOfQueue(() -> {     // as answerDrawn
                    if (stillsWait != forStills) return;
                    stillsWait = null;
                    forStills.then().run();
                });
            }
            if (swapped && !degraded && cp != null) shownPlan = cp.number;
            DrawnWait forTaken = takenWait;
            if (forTaken != null && swapped && !degraded && cp != null && cp.number >= forTaken.plan()) {
                main.postAtFrontOfQueue(() -> {     // as answerDrawn
                    if (takenWait != forTaken) return;
                    takenWait = null;
                    forTaken.then().run();
                });
            }
            // Read after the plan: whoever waits for a plan asked before it was published.
            DrawnWait forPlan = drawnWait;
            if (forPlan != null && (cp == null || cp.number >= forPlan.plan())) answerDrawn(forPlan);
            // Pilot measurement: frame time
            long frameNs = System.nanoTime() - frameStartNs;
            if (motionPreviewTiming && swapped && !degraded && capture == null && motionFrame != null
                    && motionFrame.editorTimeUs() > lastTimedMotionFrameUs) {
                lastTimedMotionFrameUs = motionFrame.editorTimeUs();
                FLog.i("MotionPreviewBench", "editorUs=" + lastTimedMotionFrameUs
                        + " periodUs=" + motionFrame.periodUs() + " drawAndSwapNs=" + frameNs);
            }
            pilotFrameCount++;
            pilotTotalFrameNs += frameNs;
            if (frameNs > pilotMaxFrameNs) pilotMaxFrameNs = frameNs;
            pilotLastFrameNs = frameNs;
            if ((pilotFrameCount % 60) == 0) {
                FLog.d("GLPilot", "frame " + pilotFrameCount + " last=" + (frameNs/1_000_000) + "ms avg=" + ((pilotTotalFrameNs/pilotFrameCount)/1_000_000) + "ms max=" + (pilotMaxFrameNs/1_000_000) + "ms layerBytes=" + getPilotLayerBitmapBytes());
            }
        } catch (Exception e) {
            // A lost preview must never take the editor down, and it cannot affect the export.
            if (!degraded) {
                FLog.w(TAG, "preview draw failed; showing ungraded", e);
                degraded = true;
            }
            answerDrawn(drawnWait);
        }
    }

    private int drawFootage(@Nullable FastFootageExposure exposure,
                            @Nullable PreviewIndexedFlow indexed, boolean stagedVideo,
                            int width, int height) {
        var frame = motionFrame;
        var input = exposure == null ? null : exposure.input();
        if (degraded || !stagedVideo || input == null || frame == null
                || !frame.hasDecodedPtsFor(input.sourceKey())
                || frame.editorTimeUs() < input.startUs() || frame.editorTimeUs() >= input.endUs()) {
            if (footageFlow != null) footageFlow.reset();
            clearHighFootageHistory();
            clearPausedFootageColors();
            clearFootageTrail();   // outside the span: its fences end the trail
            if (input == null) releaseHighFootage();
            return 0;
        }
        var source = new LiveFlowGl.SourceGeometry(input.sourceKey(), footageStage[4],
                footageStage[5], drawn.rotation, footageStage[0] / (float) width,
                footageStage[1] / (float) height,
                (footageStage[0] + footageStage[2]) / (float) width,
                (footageStage[1] + footageStage[3]) / (float) height);
        if (indexed == null) { footageRouteForReadback = "no-index"; return 0; }
        indexed.observe(frame);
        long ptsUs = frame.decodedPtsUs();
        var neighbours = indexed.neighbours(frame);
        long previousUs = neighbours == null ? Long.MIN_VALUE : neighbours.previousUs();
        var previousPair = previousUs == Long.MIN_VALUE ? null : indexed.ready(frame, previousUs, ptsUs);
        boolean canPair = previousPair != null && !previousPair.crossesCut();
        if (!canPair) {
            // Cold analysis is ambiguous. Flush older frames, then seed this frame sharp.
            if (footageFlow != null) footageFlow.reset();
            clearHighFootageHistory();
            clearPausedFootageColors();
            // A trail keeps its earlier frames while the flow is only late (the export never
            // waits for it); a source cut ends it, as the export's renderTrail.
            if (previousPair != null && previousPair.crossesCut()) clearFootageTrail();
        }
        long nextUs = neighbours == null ? Long.MIN_VALUE : neighbours.nextUs();
        var nextPair = nextUs == Long.MIN_VALUE ? null : indexed.ready(frame, ptsUs, nextUs);
        boolean nextIsCut = nextPair != null && nextPair.crossesCut();
        MotionBreaks sourceCuts = nextIsCut
                ? new MotionBreaks.Builder().add(frame.editorTimeUs()
                        + Math.round((nextUs - ptsUs) / (double) input.speed())).build()
                : MotionBreaks.none();
        if (drawHighFootage(exposure, indexed, frame, source, width, height, canPair, sourceCuts)) {
            if (footageFlow != null) footageFlow.reset();
            return 2;
        }
        footageRouteForReadback = "fast canPair=" + canPair + " highFailed=" + highFootageFailed
                + " paused=" + footagePause.paused();
        if (fastFootageFailed) return 0;
        try {
            if (footageFlow == null) {
                var assets = getContext().getAssets();
                footageFlow = new FastFootagePreviewOwner(assets, FAST_FOOTAGE_MAX_GAP_US);
                footageGather = new FastFootageGatherGl(assets);
            }
            var estimate = footageFlow.observeVerifiedPair(input.speed(), targets[0][0], ptsUs,
                    frame.continuityEpoch(), source, canPair ? previousUs : Long.MIN_VALUE);
            if (estimate == null || frame.periodUs() <= 0) return 0;
            var taps = input.shutterAt(frame.editorTimeUs()).schedule(frame.editorTimeUs(), frame.periodUs(),
                    FastFootageGatherGl.MAX_TAPS, exposure.fences(), sourceCuts);
            // Slot 1 is the existing grade destination. The third target as a source lets
            // the optional grade run exactly as before without sampling its own attachment.
            return footageGather.draw(targets[0][0], targets[2][1], width, height,
                    estimate, frame.editorTimeUs(), taps) ? 2 : 0;
        } catch (java.io.IOException | androidx.media3.common.util.GlUtil.GlException
                 | RuntimeException failure) {
            fastFootageFailed = true;
            releaseFastFootage();
            FLog.w(TAG, "Fast footage motion blur unavailable for this GL context", failure);
            return 0;
        }
    }

    private boolean drawHighFootage(FastFootageExposure exposure, PreviewIndexedFlow indexed,
                                    PreviewMotionClock.Frame frame, LiveFlowGl.SourceGeometry source,
                                    int width, int height, boolean canPair, MotionBreaks sourceCuts) {
        if (highFootageFailed) return false;
        try {
            if (highFootageWidth != width || highFootageHeight != height) {
                releaseHighFootage();
                highFootageGather = new HighFootageGatherGl(getContext().getAssets());
                highFootageFlow = new FlowPairTexturesGl();
                pausedFootageAfter = new FlowPairTexturesGl();
                highFootageWidth = width;
                highFootageHeight = height;
            }
            var pause = footagePause;
            if (pause.paused()) {
                clearHighFootageHistory();
                releaseHighFootageTargets(true);
                if (drawRestingTrail(exposure, frame, source)) return true;
                footageRouteForReadback = "paused-one-frame canPair=" + canPair;
                return canPair && drawPausedHighFootage(exposure, indexed, frame, source, width, height,
                        pause, sourceCuts);
            }
            clearPausedFootageColors();
            if (highFootageTargets[0][0] == 0) {
                for (int[] target : highFootageTargets) {
                    target[0] = androidx.media3.common.util.GlUtil.createTexture(width, height, false);
                    target[1] = androidx.media3.common.util.GlUtil.createFboForTexture(target[0]);
                }
            }
            long pts = frame.decodedPtsUs();
            if (!source.equals(highFootageGeometry) || highFootageEpoch != frame.continuityEpoch()
                    || (newestFootagePts != Long.MIN_VALUE
                    && (pts < newestFootagePts || pts - newestFootagePts > FAST_FOOTAGE_MAX_GAP_US))) {
                clearHighFootageHistory();
            }
            highFootageGeometry = source;
            highFootageEpoch = frame.continuityEpoch();
            if (pts != newestFootagePts) {
                newestFootageSlot = 1 - newestFootageSlot;
                previousFootagePts = newestFootagePts;
                copyFootage(targets[0][0], highFootageTargets[newestFootageSlot][1], width, height);
                newestFootagePts = pts;
            }
            var pair = !canPair || previousFootagePts == Long.MIN_VALUE ? null
                    : indexed.ready(frame, previousFootagePts, pts);
            var uploaded = highFootageFlow.set(pair);
            var input = exposure.input();
            var at = input.shutterAt(frame.editorTimeUs());
            if (FootageTrailPlan.wants(at) && !footageTrailOff) {
                return drawFootageTrail(exposure, indexed, frame, source, at, pair, uploaded, width, height);
            }
            footageRouteForReadback = "high-one-frame angle=" + at.angle() + " trailOff=" + footageTrailOff;
            if (uploaded == null || frame.periodUs() <= 0) return false;
            var taps = at.schedule(frame.editorTimeUs(), frame.periodUs(),
                    HighFootageGatherGl.MAX_TAPS, exposure.fences(), sourceCuts);
            // A live decoder supplies the previous donor. The gather keeps the centre color
            // for any future taps until a route can supply the exact next staged frame.
            var staged = new HighFootageGatherGl.Frame(
                    highFootageTargets[1 - newestFootageSlot][0], targets[0][0], 0,
                    uploaded, null, input.speed(), source.left(), source.bottom(),
                    source.right(), source.top());
            if (indexed.ready(frame, previousFootagePts, pts) != pair) return false;
            return highFootageGather.draw(staged, targets[2][1], width, height,
                    pair.forward.width, pair.forward.height, frame.editorTimeUs(), taps);
        } catch (java.io.IOException | androidx.media3.common.util.GlUtil.GlException
                 | RuntimeException failure) {
            highFootageFailed = true;
            releaseHighFootage();
            FLog.w(TAG, "Indexed footage motion blur unavailable for this GL context", failure);
            return false;
        }
    }

    /**
     * STU-7 video trails while playing, as the export's {@code HighFootageExportEffect.renderTrail}:
     * this frame's own one-frame smear (or its sharp picture while its flow is not ready) and its
     * sharp picture join the rings, then the plan's frames are summed into {@code targets[2]}. The
     * rings are sized from the source picture, as the export's, so the trail is as long. Paused,
     * the exact frame at rest shows the export's own frame (clips never count as drawn live).
     */
    private boolean drawFootageTrail(FastFootageExposure exposure, PreviewIndexedFlow indexed,
                                     PreviewMotionClock.Frame frame, LiveFlowGl.SourceGeometry source,
                                     MotionShutter.Controls at, @Nullable com.fadcam.ui.faditor.motion.flow.FlowCache.Pair pair,
                                     @Nullable HighFootageGatherGl.Pair uploaded, int width, int height)
            throws java.io.IOException, androidx.media3.common.util.GlUtil.GlException {
        if (footageTrail == null) footageTrail = new FootageTrailRings(getContext().getAssets());
        var input = exposure.input();
        long editorUs = frame.editorTimeUs();
        long pts = frame.decodedPtsUs();
        // Another source, another clock run (a seek) or time running backwards: the earlier
        // frames are elsewhere. The same rule as the export (FootageTrailPlan.keeps).
        if (!source.equals(footageTrailSource) || footageTrailEpoch != frame.continuityEpoch()
                || (pts != footageTrailNewestPts && !FootageTrailPlan.keeps(footageTrailNewestPts, pts))) {
            clearFootageTrail();
        }
        footageTrailSource = source;
        footageTrailEpoch = frame.continuityEpoch();
        footageTrailNewestPts = pts;
        int smearFbo = footageTrail.begin(at, input.keys().maxAngle(input.shutter()), editorUs, width, height,
                footageStage[4], footageStage[5]);
        if (smearFbo != 0) {
            boolean drawn = false;
            // Gathered over the time since the frame drawn before it, as the export's: a frame
            // the preview skipped leaves no hole in the streak.
            long smearUs = FootageTrailPlan.smearPeriodUs(previousFootagePts, pts, input.speed());
            if (uploaded != null && smearUs > 0
                    && indexed.ready(frame, previousFootagePts, pts) == pair) {
                var taps = FootageTrailPlan.ringShutter(at).schedule(editorUs, smearUs,
                        HighFootageGatherGl.MAX_TAPS, exposure.fences(), MotionBreaks.none());
                var staged = new HighFootageGatherGl.Frame(
                        highFootageTargets[1 - newestFootageSlot][0], targets[0][0], 0,
                        uploaded, null, input.speed(), source.left(), source.bottom(),
                        source.right(), source.top());
                drawn = highFootageGather.draw(staged, smearFbo, width, height,
                        pair.forward.width, pair.forward.height, editorUs, taps);
            }
            if (!drawn) copyFootage(targets[0][0], smearFbo, width, height);
        }
        int sharpFbo = footageTrail.sharpTarget();
        if (sharpFbo != 0) copyFootage(targets[0][0], sharpFbo, width, height);
        if (frame.periodUs() > 0) footageTrailPeriodUs = frame.periodUs();
        footageTrail.draw(at, editorUs, frame.periodUs(), exposure.fences(), targets[0][0], targets[2][1]);
        footageRouteForReadback = "trail periodUs=" + frame.periodUs() + " oldest=" + footageTrail.lastOldestAge()
                + " kept=" + footageTrail.kept() + " smearDrawn=" + (smearFbo != 0 && uploaded != null);
        return true;
    }

    /**
     * Paused on the frame the trail last drew (playback stopped or was paused there): the rings
     * still hold the frames leading up to it, so draw the same trail again rather than the
     * one-frame paused blur, until the exact frame at rest (the export's own) arrives. Without
     * this, pausing showed a short smear that then jumped to the long trail.
     */
    private boolean drawRestingTrail(FastFootageExposure exposure, PreviewMotionClock.Frame frame,
                                     LiveFlowGl.SourceGeometry source)
            throws java.io.IOException, androidx.media3.common.util.GlUtil.GlException {
        long editorUs = frame.editorTimeUs();
        var at = exposure.input().shutterAt(editorUs);
        if (!FootageTrailPlan.wants(at) || footageTrailOff || footageTrail == null
                || footageTrailPeriodUs <= 0 || !source.equals(footageTrailSource)
                || !footageTrail.holds(editorUs)) return false;
        footageTrail.draw(at, editorUs, footageTrailPeriodUs, exposure.fences(), targets[0][0], targets[2][1]);
        footageRouteForReadback = "resting-trail oldest=" + footageTrail.lastOldestAge();
        return true;
    }

    /** A plain copy of a staged footage picture into {@code fbo}. */
    private void copyFootage(int texture, int fbo, int width, int height) {
        int oldFbo = targets[0][1];
        try {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
            GLES20.glViewport(0, 0, width, height);
            GLES20.glUseProgram(presentProgram);
            bindQuad(presentProgram);
            setSampler(presentProgram, "uTexSampler", texture, 0, true);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            androidx.media3.common.util.GlUtil.checkGlError();
        } catch (androidx.media3.common.util.GlUtil.GlException failure) {
            throw new IllegalStateException("Footage copy failed", failure);
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, oldFbo);
        }
    }

    private void clearFootageTrail() {
        if (footageTrail != null) footageTrail.clear();
        footageTrailSource = null;
        footageTrailNewestPts = Long.MIN_VALUE;
        footageTrailPeriodUs = 0;
    }

    private boolean drawPausedHighFootage(FastFootageExposure exposure, PreviewIndexedFlow indexed,
                                          PreviewMotionClock.Frame frame, LiveFlowGl.SourceGeometry source,
                                          int width, int height, FootagePause pause, MotionBreaks sourceCuts)
            throws java.io.IOException, androidx.media3.common.util.GlUtil.GlException {
        var neighbours = indexed.neighbours(frame);
        if (neighbours == null || source.rotationDegrees() != 0 || !motionClock.isCurrent(frame)) {
            clearPausedFootageColors();
            return false;
        }
        long center = frame.decodedPtsUs(), previous = neighbours.previousUs(), next = neighbours.nextUs();
        var before = indexed.ready(frame, previous, center);
        var after = next == Long.MIN_VALUE ? null : indexed.ready(frame, center, next);
        if (before == null || before.crossesCut() || (next != Long.MIN_VALUE && after == null)) {
            clearPausedFootageColors();
            return false;
        }
        if (after != null && after.crossesCut()) {
            after = null;
            next = Long.MIN_VALUE;
        }
        var input = exposure.input();
        var stage = new PausedFootageColorWorker.Stage(width, height, footageStage[0], footageStage[1],
                footageStage[2], footageStage[3], footageStage[4], footageStage[5]);
        var key = new PausedFootageColorWorker.Key(input.sourceKey(), input.uri(),
                frame.continuityEpoch(), pause.epoch(), center, previous, next, stage);
        if (pausedColors != null && !pausedColors.key().equals(key)) {
            pausedColors.release();
            pausedColors = null;
            loggedPausedGather = false;
        }
        if (after != null && (before.forward.width != after.forward.width
                || before.forward.height != after.forward.height)) return false;
        if (pausedColorWorker == null) {
            pausedColorWorker = new PausedFootageColorWorker(getContext(), eglDisplay, eglContext,
                    this::requestFrame);
        }
        if (pausedColors == null) pausedColors = pausedColorWorker.request(key);
        if (pausedColors == null) return false;
        long period = Math.round((center - previous) / (double) input.speed());
        var taps = input.shutterAt(frame.editorTimeUs()).schedule(frame.editorTimeUs(), period,
                HighFootageGatherGl.MAX_TAPS, exposure.fences(), sourceCuts);
        var uploadedBefore = highFootageFlow.set(before);
        var uploadedAfter = pausedFootageAfter.set(after);
        if (uploadedBefore == null || (after != null && uploadedAfter == null)) return false;
        var staged = new HighFootageGatherGl.Frame(pausedColors.previous(), targets[0][0],
                pausedColors.next(), uploadedBefore, uploadedAfter, input.speed(),
                source.left(), source.bottom(), source.right(), source.top());
        boolean drawn = highFootageGather.draw(staged, targets[2][1], width, height,
                before.forward.width, before.forward.height, frame.editorTimeUs(), taps);
        boolean accepted = drawn && exposure == fastFootage && pause == footagePause && motionClock.isCurrent(frame)
                && indexed.ready(frame, previous, center) == before
                && (after == null || indexed.ready(frame, center, next) == after);
        if (accepted && motionPreviewTiming && !loggedPausedGather) {
            FLog.i("MotionPreviewBench", "HIGH_FOOTAGE_PAUSED editorUs=" + frame.editorTimeUs()
                    + " previousPtsUs=" + previous + " centerPtsUs=" + center
                    + " nextPtsUs=" + next + " periodUs=" + period);
            loggedPausedGather = true;
        }
        return accepted;
    }

    private void clearPausedFootageColors() {
        if (pausedColorWorker != null) pausedColorWorker.request(null);
        if (pausedColors != null) pausedColors.release();
        pausedColors = null;
        loggedPausedGather = false;
    }

    private void clearHighFootageHistory() {
        highFootageGeometry = null;
        previousFootagePts = newestFootagePts = Long.MIN_VALUE;
    }

    private void releaseHighFootage() {
        clearHighFootageHistory();
        // Called on every frame without footage input: nothing held means nothing to do (no
        // EGL query per frame while motion blur is off).
        if (pausedColorWorker == null && pausedColors == null && pausedFootageAfter == null
                && highFootageFlow == null && highFootageGather == null && footageTrail == null
                && highFootageWidth == 0 && highFootageHeight == 0) return;
        boolean contextCurrent = eglContext != EGL14.EGL_NO_CONTEXT
                && eglContext.equals(EGL14.eglGetCurrentContext());
        if (pausedColorWorker != null) pausedColorWorker.close(contextCurrent);
        pausedColorWorker = null;
        if (pausedColors != null && contextCurrent) pausedColors.release();
        pausedColors = null;
        loggedPausedGather = false;
        if (pausedFootageAfter != null) {
            if (contextCurrent) pausedFootageAfter.release();
            else pausedFootageAfter.abandon();
        }
        pausedFootageAfter = null;
        if (highFootageFlow != null) {
            if (contextCurrent) highFootageFlow.release();
            else highFootageFlow.abandon();
        }
        if (highFootageGather != null && contextCurrent) {
            try { highFootageGather.release(); }
            catch (androidx.media3.common.util.GlUtil.GlException failure) {
                FLog.w(TAG, "Could not release indexed footage gather", failure);
            }
        }
        highFootageFlow = null;
        highFootageGather = null;
        if (footageTrail != null) {
            if (contextCurrent) {
                try { footageTrail.release(); }
                catch (androidx.media3.common.util.GlUtil.GlException failure) {
                    FLog.w(TAG, "Could not release footage trail frames", failure);
                }
            } else {
                footageTrail.abandon();
            }
            footageTrail = null;
        }
        releaseHighFootageTargets(contextCurrent);
        highFootageWidth = highFootageHeight = 0;
    }

    private void releaseHighFootageTargets(boolean contextCurrent) {
        for (int[] target : highFootageTargets) {
            if (contextCurrent && target[1] != 0) GLES20.glDeleteFramebuffers(1, target, 1);
            if (contextCurrent && target[0] != 0) GLES20.glDeleteTextures(1, target, 0);
            java.util.Arrays.fill(target, 0);
        }
    }

    private void releaseFastFootage() {
        try {
            if (footageFlow != null) footageFlow.release();
        } catch (androidx.media3.common.util.GlUtil.GlException failure) {
            FLog.w(TAG, "Could not release Fast footage flow", failure);
        } finally {
            footageFlow = null;
        }
        try {
            if (footageGather != null) footageGather.release();
        } catch (androidx.media3.common.util.GlUtil.GlException failure) {
            FLog.w(TAG, "Could not release Fast footage gather", failure);
        } finally {
            footageGather = null;
        }
    }

    /**
     * OES (or an uploaded bitmap) → {@code targets[0]}, the "base" the first layer grades.
     *
     * <p>The bitmap branch is what puts an IMAGE master clip into the chain at all. It falls back
     * to the decoder when the upload fails rather than skipping the stage: a stale {@code
     * targets[0]} would show the previous clip's frame under this clip's grade, which reads as a
     * far stranger bug than an ungraded photo.</p>
     */
    /**
     * Point the stage at the sub-rectangle of the frame the decoded picture actually occupies,
     * clearing the letterbox to TRANSPARENT first.
     *
     * <p>Transparent, not black: the view is non-opaque and the canvas backdrop must show
     * through the bars, exactly as {@link #drawCrop}'s bars do and exactly as the exported
     * file's letterbox sits on the player's surface. With {@code sourceW/H} unset — or equal to
     * the frame, which is every clip at the canvas's own aspect — this is
     * {@code glViewport(0, 0, vw, vh)} with no clear, i.e. what the stage always did.</p>
     */
    private void stageViewport(int vw, int vh, @Nullable int[] stage) {
        int sw = drawn.sourceW > 0 ? drawn.sourceW : vw;
        int sh = drawn.sourceH > 0 ? drawn.sourceH : vh;
        float s = Math.min((float) vw / sw, (float) vh / sh);
        int w = Math.max(1, Math.round(sw * s));
        int h = Math.max(1, Math.round(sh * s));
        if (w < vw || h < vh) {
            GLES20.glViewport(0, 0, vw, vh);
            GLES20.glClearColor(0f, 0f, 0f, 0f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        }
        int x = (vw - w) / 2;
        int y = (vh - h) / 2;
        GLES20.glViewport(x, y, w, h);
        if (stage != null) {
            stage[0] = x;
            stage[1] = y;
            stage[2] = w;
            stage[3] = h;
            stage[4] = sw;
            stage[5] = sh;
        }
    }

    /** The staged picture's rect inside the frame, normalised and bottom-up: {x0, y0, w, h}. */
    @NonNull
    private float[] pictureRect(int vw, int vh) {
        int sw = drawn.sourceW > 0 ? drawn.sourceW : vw;
        int sh = drawn.sourceH > 0 ? drawn.sourceH : vh;
        float s = Math.min((float) vw / sw, (float) vh / sh);
        float w = Math.min(1f, sw * s / vw);
        float h = Math.min(1f, sh * s / vh);
        return new float[]{(1f - w) / 2f, (1f - h) / 2f, w, h};
    }

    private boolean drawStage(int vw, int vh, @Nullable int[] stage, boolean avatarBase) {
        android.graphics.Bitmap b = baseStill;
        if (b != null && !b.isRecycled() && drawStageStill(b, vw, vh)) return false;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[0][1]);
        stageViewport(vw, vh, stage);
        if (avatarBase && drawAvatarBaseStage()) return true;
        GLES20.glUseProgram(stageProgram);
        bindQuad(stageProgram);
        GLES20.glUniformMatrix4fv(
                GLES20.glGetUniformLocation(stageProgram, "uTexMatrix"), 1, false, texMatrix, 0);
        setF(stageProgram, "uRotation", drawn.rotation);
        setF2(stageProgram, "uMirror", drawn.mirrorX ? 1f : 0f, drawn.mirrorY ? 1f : 0f);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(stageProgram, "uOesTexture"), 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return true;
    }

    /** Match the export decoder's SDR sampling for an unscaled recorded-avatar backdrop. */
    private boolean drawAvatarBaseStage() {
        if (avatarBaseStageUnavailable) return false;
        try {
            if (avatarBaseStage == null) {
                avatarBaseStage = new GlProgram(getContext(),
                        "shaders/vertex_shader_transformation_es2.glsl",
                        "shaders/fragment_shader_transformation_sdr_external_es2.glsl");
                // Match the triangle fan and corner order used by Media3's decoder sampler.
                avatarBaseStage.setBufferAttribute("aFramePosition", new float[]{
                        -1f, -1f, 0f, 1f, -1f, 1f, 0f, 1f,
                        1f, 1f, 0f, 1f, 1f, -1f, 0f, 1f
                }, 4);
                float[] identity = GlUtil.create4x4IdentityMatrix();
                avatarBaseStage.setFloatsUniform("uTransformationMatrix", identity);
                avatarBaseStage.setFloatsUniform("uRgbMatrix", identity);
                avatarBaseStage.setIntUniform("uOutputColorTransfer", C.COLOR_TRANSFER_SDR);
                avatarBaseStage.setIntUniform("uSdrWorkingColorSpace",
                        DefaultVideoFrameProcessor.WORKING_COLOR_SPACE_DEFAULT);
            }
            avatarBaseStage.use();
            avatarBaseStage.setFloatsUniform("uTexTransformationMatrix", texMatrix);
            avatarBaseStage.setSamplerTexIdUniform("uTexSampler", oesTexId, 0);
            avatarBaseStage.bindAttributesAndUniforms();
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4);
            GlUtil.checkGlError();
            return true;
        } catch (java.io.IOException | GlUtil.GlException | RuntimeException failure) {
            releaseAvatarBaseStage();
            avatarBaseStageUnavailable = true;
            return false;
        }
    }

    private void releaseAvatarBaseStage() {
        GlProgram program = avatarBaseStage;
        avatarBaseStage = null;
        if (program == null) return;
        try { program.delete(); } catch (GlUtil.GlException ignored) { }
    }

    /**
     * Bitmap → {@code targets[0]}. Returns false when the pixels could not be uploaded, so the
     * caller can stage the decoder instead.
     *
     * <p>Uploads only when the bitmap CHANGED, keyed on identity: this runs on every tick a still
     * is the base, and re-uploading a full-resolution photo sixty times a second for a picture
     * that cannot move is exactly the "drastic performance cost" this project refuses to add.</p>
     *
     * <p>Rotation is passed through as usual (the controller sends 0 for a still), and no decoder
     * transform matrix exists on this path — {@link #STAGE_STILL_FRAGMENT} strips its uniform, so
     * the location is -1 and the setter is a defined no-op.</p>
     */
    private boolean drawStageStill(@NonNull android.graphics.Bitmap b, int vw, int vh) {
        if (stageStillProgram == 0) return false;
        if (baseStillTexId == 0) baseStillTexId = newStillTexture();
        if (baseStillUploaded != b) {
            try {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, baseStillTexId);
                android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
                baseStillUploaded = b;
            } catch (RuntimeException e) {
                FLog.w(TAG, "image base upload failed", e);
                return false;
            }
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[0][1]);
        stageViewport(vw, vh, null);
        GLES20.glUseProgram(stageStillProgram);
        bindQuad(stageStillProgram);
        setF(stageStillProgram, "uRotation", drawn.rotation);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, baseStillTexId);
        GLES20.glUniform1i(
                GLES20.glGetUniformLocation(stageStillProgram, "uOesTexture"), 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return true;
    }

    /**
     * The clip-crop pass: {@code src} → the other slot, fit-centring the crop region and
     * clearing the rest to transparent. Returns the slot holding the result — or {@code src}
     * unchanged when the rect is degenerate, so a bad crop can never blank the preview.
     */
    private int drawCrop(@NonNull float[] c, int src, int vw, int vh) {
        float cw = c[2] - c[0];
        float ch = c[3] - c[1];
        if (cw <= 0.001f || ch <= 0.001f || cw > 1f || ch > 1f) return src;
        // Fit-centre the crop region into this target: media3's Crop emits frames AT THE
        // CROP'S OWN ASPECT (configure scales the Size by the crop fractions), and the
        // export's trailing SCALE_TO_FIT Presentation letterboxes that onto the canvas.
        // AGAINST THE PICTURE, not the frame. The crop fractions describe the DECODED picture,
        // which since the frame-space fix occupies only a sub-rectangle of the (canvas-shaped)
        // frame — see stageViewport. Reading them as frame fractions would crop the letterbox
        // bars along with the footage. With source == frame these two lines are the old ones.
        int sw = drawn.sourceW > 0 ? drawn.sourceW : vw;
        int sh = drawn.sourceH > 0 ? drawn.sourceH : vh;
        float[] pr = pictureRect(vw, vh);
        float[] fit = croppedFit(cw * sw, ch * sh, vw, vh);
        float dw = fit[0], dh = fit[1];
        int dst = src == 0 ? 1 : 0;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        // The bars must be TRANSPARENT, not stale pixels from whatever last used this FBO —
        // the view is non-opaque so the canvas backdrop shows through them, exactly as the
        // exported file's letterbox sits on the player's surface.
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glViewport(0, 0, vw, vh);
        GLES20.glUseProgram(cropProgram);
        bindQuad(cropProgram);
        setSampler(cropProgram, "uTexSampler", targets[src][0], 0, true);
        // uv is bottom-up; the fractions are top-down, so the source window flips y.
        setFn(cropProgram, "uCropSrc",
                new float[]{pr[0] + c[0] * pr[2], pr[1] + (1f - c[3]) * pr[3],
                        cw * pr[2], ch * pr[3]}, 4);
        setFn(cropProgram, "uCropDst",
                new float[]{(1f - dw) / 2f, (1f - dh) / 2f, dw, dh}, 4);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return dst;
    }

    /** A picture of these measures fit-centred in the frame: its width and height as shares of the frame's. */
    @NonNull
    private static float[] croppedFit(float w, float h, int vw, int vh) {
        float contentAspect = w / h, frameAspect = (float) vw / (float) vh;
        return contentAspect >= frameAspect ? new float[]{1f, frameAspect / contentAspect}
                : new float[]{contentAspect / frameAspect, 1f};
    }

    /** Whether this look's table can be drawn. Loads it the first time; a look already drawn costs one look-up. */
    private boolean lookReady(@NonNull com.fadcam.ui.faditor.effects.LookTablePass.Look l) {
        if (lookTable == null) lookTable = new com.fadcam.ui.faditor.effects.LookTablePass(getContext());
        return lookTable.ready(l);
    }

    /** The clip's own picture in the frame, in pixels from the foot: {x, y, width, height}; null when it fills the frame. */
    @Nullable
    private int[] clipRect(@Nullable float[] c, int vw, int vh) {
        float w, h;
        float cw = c != null && c.length == 4 ? c[2] - c[0] : 0f, ch = c != null && c.length == 4 ? c[3] - c[1] : 0f;
        if (cw > 0.001f && ch > 0.001f && cw <= 1f && ch <= 1f) {   // drawCrop's own terms
            float[] fit = croppedFit(cw * (drawn.sourceW > 0 ? drawn.sourceW : vw), ch * (drawn.sourceH > 0 ? drawn.sourceH : vh), vw, vh);
            w = fit[0];
            h = fit[1];
        } else {
            float[] pr = pictureRect(vw, vh);
            w = pr[2];
            h = pr[3];
        }
        int x = Math.round((1f - w) / 2f * vw), y = Math.round((1f - h) / 2f * vh);
        return x <= 0 && y <= 0 ? null : new int[]{x, y, vw - 2 * x, vh - 2 * y};
    }

    /** Draw into this target next, and only where the clip's picture is: clear beside it. */
    private void lookTarget(int dst, @Nullable int[] on, int vw, int vh) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        GLES20.glViewport(0, 0, vw, vh);
        if (on == null) return;
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
        GLES20.glScissor(on[0], on[1], on[2], on[3]);
    }

    /** The clip colour grade: {@code src} → {@code dst}, one pass, media3's own math. */
    private void drawGrade(@NonNull Grade g, int src, int dst, int vw, int vh) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        GLES20.glViewport(0, 0, vw, vh);
        GLES20.glUseProgram(gradeProgram);
        bindQuad(gradeProgram);
        setSampler(gradeProgram, "uTexSampler", targets[src][0], 0, true);
        GLES20.glUniformMatrix4fv(
                GLES20.glGetUniformLocation(gradeProgram, "uGradeMatA"), 1, false, g.matA, 0);
        GLES20.glUniformMatrix4fv(
                GLES20.glGetUniformLocation(gradeProgram, "uGradeMatB"), 1, false, g.matB, 0);
        setF(gradeProgram, "uGradeMatAOn", g.matAOn ? 1f : 0f);
        setF(gradeProgram, "uGradeMatBOn", g.matBOn ? 1f : 0f);
        setF(gradeProgram, "uSatOn", g.satOn ? 1f : 0f);
        setF(gradeProgram, "uSatAdj", g.satAdj);
        setF(gradeProgram, "uShaderOn", g.shaderOn ? 1f : 0f);
        setF(gradeProgram, "uHighlights", g.highlights);
        setF(gradeProgram, "uShadows", g.shadows);
        setF(gradeProgram, "uFade", g.fade);
        setF(gradeProgram, "uVignette", g.vignette);
        setF(gradeProgram, "uGrain", g.grain);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    /**
     * THE CLIP FADE pass: {@code src} -> the other slot, RGB scaled by {@link #pictureAlpha}.
     * Returns the slot holding the result, or {@code src} untouched when there is nothing to do.
     *
     * <p>POSITION IS THE POINT. It runs after the clip's own crop, colour grade and spine
     * FxStack and BEFORE anything that composites on top - the below-blend raster, the PiPs,
     * the adjustment layers, the image overlays, the captions. That is exactly where the export
     * puts {@code OpacityExportEffect} (ExportManager.assembleClipVideoEffects, canonical order
     * step 6: after the grade, before the PiP/adjustment/OverlayEffect block), so a faded clip
     * with a caption on it renders here what it renders in the file: the picture scaled, the
     * caption over it at full strength. Staging the multiply earlier would have put it before
     * the grade, where a brightness lift would have partly undone it.</p>
     *
     * <p>NO-OP AT 1: the caller skips this entirely when the alpha is 1, so an unfaded clip
     * runs the identical pass list it ran before this existed - no extra draw, no extra FBO,
     * no ping-pong flip, and therefore byte-identical output. Its cost is one float compare.</p>
     */
    /**
     * THE SPINE CANVAS TRANSFORM pass: {@code src} -> the other slot, with the finished clip
     * picture MOVED, SCALED and ROTATED on the canvas. Returns the slot holding the result, or
     * {@code src} untouched when there is nothing to do or the pose cannot be drawn.
     *
     * <p>POSITION IS THE POINT, exactly as it is for {@link #drawPictureAlpha}. It runs after
     * the clip's own crop, colour grade and spine FxStack -- so an effect belongs to the clip and
     * travels with it -- and BEFORE the below-blend raster, the PiPs, the adjustment layers, the
     * image overlays and the captions, which draw over the canvas at their own coordinates and
     * therefore do NOT move with the clip. That is the export's own slot for
     * {@code SpineTransformExportEffect}: after the canvas Presentation and the FxStack, before
     * {@code OpacityExportEffect} and the composite block.</p>
     *
     * <p>NO MATHS LIVES HERE. The uniforms come from {@code SpineTransform.uniforms} and the
     * program was compiled from {@code SpineTransform.fragmentShader}; the exporter calls the
     * same two. If this pass and the file ever disagree it is because that one class is wrong for
     * both, which is the only kind of preview/export divergence this design can produce.</p>
     *
     * <p>A pose that cannot be drawn -- collapsed, non-finite, singular -- returns {@code src}
     * rather than a blank slot, so a bad keyframe stops the picture moving instead of erasing it.
     * Same rule {@link #drawCrop} follows for a degenerate rect.</p>
     */
    private int drawSpineTransform(@NonNull float[] pose, int src, int vw, int vh) {
        if (spineTransformProgram == 0) return src;
        // Reused, not allocated: this is a per-frame path and eight floats a frame is eight
        // floats a frame more garbage than the rest of this loop makes.
        float[] u = spineUniforms;
        if (!com.fadcam.ui.faditor.model.SpineTransform.uniforms(pose, vw, vh, u)) return src;
        int dst = src == 0 ? 1 : 0;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        // Everything the transform vacates must be TRANSPARENT, not whatever last used this FBO:
        // the view is non-opaque and the editor's backdrop shows through, exactly as it does
        // through stageViewport's and drawCrop's letterbox bars -- and exactly as the exported
        // file's un-composited region reaches the encoder as black.
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glViewport(0, 0, vw, vh);
        GLES20.glUseProgram(spineTransformProgram);
        bindQuad(spineTransformProgram);
        setSampler(spineTransformProgram, "uTexSampler", targets[src][0], 0, true);
        setF4(spineTransformProgram, "uSpineInvA", u[0], u[1], u[2], u[3]);
        setF2(spineTransformProgram, "uSpineInvB", u[4], u[5]);
        setF2(spineTransformProgram, "uSpineEdge", u[6], u[7]);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return dst;
    }

    /** STU-5i: the incoming clip mixed over {@code src}; see {@link #DISSOLVE_FRAGMENT}. */
    private int drawDissolve(@NonNull android.graphics.Bitmap b, int src, int vw, int vh) {
        if (dissolveProgram == 0) return src;
        com.fadcam.ui.faditor.export.ClipPicture look = dissolveLook;
        if (look != dissolveLookDrawn) {
            if (dissolveStage != null) dissolveStage.release();
            dissolveStage = look == null ? null : new com.fadcam.ui.faditor.export.ClipPictureStage(look);
            dissolveLookDrawn = look;
        }
        int inTex = 0;
        float bw = b.getWidth(), bh = b.getHeight();
        if (dissolveStage != null) {
            try {
                inTex = dissolveStage.draw(b, dissolveLookMs * 1000L);
                bw = dissolveStage.width();
                bh = dissolveStage.height();
            } catch (Exception e) {
                FLog.w(TAG, "the incoming clip's look did not draw", e);
            }
        }
        if (inTex == 0 && dissolveTexId == 0) dissolveTexId = newStillTexture();
        if (inTex == 0 && dissolveUploaded != b) {
            try {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, dissolveTexId);
                android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
                dissolveUploaded = b;
            } catch (RuntimeException e) {
                FLog.w(TAG, "dissolve frame upload failed", e);
                return src;
            }
        }
        if (inTex == 0) inTex = dissolveTexId;
        // Fit-centre: the frame's aspect against the frame's own.
        float sx = 1f, sy = 1f;
        if (bw > 0f && bh > 0f) {
            float frameAspect = vw / (float) vh, picAspect = bw / bh;
            if (picAspect > frameAspect) sy = frameAspect / picAspect;
            else sx = picAspect / frameAspect;
        }
        int dst = src == 0 ? 1 : 0;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        GLES20.glViewport(0, 0, vw, vh);
        // STU-5k: the export's own shader for this transition, when one is handed over and builds.
        TransitionShader ts = transitionShader;
        int tp = ts == null ? 0 : transitionProgramFor(ts.source);
        if (tp != 0) {
            GLES20.glUseProgram(tp);
            bindQuad(tp);
            setSampler(tp, "uFromTex", targets[src][0], 0, true);
            setSampler(tp, "uToTex", inTex, 1, true);
            setF2(tp, "uFit", sx, sy);
            setF(tp, "progress", dissolveMix);
            setF(tp, "ratio", vw / (float) vh);
            for (int i = 0; i < ts.names.length; i++) setF(tp, ts.names[i], ts.values[i]);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            return dst;
        }
        GLES20.glUseProgram(dissolveProgram);
        bindQuad(dissolveProgram);
        setSampler(dissolveProgram, "uBaseSampler", targets[src][0], 0, true);
        setSampler(dissolveProgram, "uInSampler", inTex, 1, true);
        setF2(dissolveProgram, "uFit", sx, sy);
        setF(dissolveProgram, "uMix", dissolveMix);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return dst;
    }

    /** STU-5k: a transition program, built once per source on this thread (0 if it fails). */
    private int transitionProgramFor(@NonNull String source) {
        Integer have = transitionPrograms.get(source);
        if (have != null) return have;
        int p = 0;
        try {
            p = buildProgram(FxGlSource.VERTEX_SHADER, source);
        } catch (RuntimeException e) {
            FLog.w(TAG, "transition program failed; the plain mix stands in", e);
        }
        transitionPrograms.put(source, p);
        return p;
    }

    private int drawPictureAlpha(int src, int vw, int vh) {
        if (pictureAlphaProgram == 0) return src;
        int dst = src == 0 ? 1 : 0;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        GLES20.glViewport(0, 0, vw, vh);
        GLES20.glUseProgram(pictureAlphaProgram);
        bindQuad(pictureAlphaProgram);
        setSampler(pictureAlphaProgram, "uTexSampler", targets[src][0], 0, true);
        setF(pictureAlphaProgram, "uPictureAlpha", drawn.alpha);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return dst;
    }

    /**
     * GL pilot: composite a full-frame Canvas layer (layer_image_overlay) over the frame.
     * Uploads the bitmap on demand (top-row-first v-flip like stills) and alpha-overs it.
     * Returns false if upload failed and nothing was drawn.
     */
    private boolean drawLayerOverlay(@NonNull android.graphics.Bitmap b, int src, int dst, int vw, int vh) {
        if (layerOverlayTexId == 0) layerOverlayTexId = newStillTexture();
        if (layerOverlayUploaded != b) {
            try {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, layerOverlayTexId);
                android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
                layerOverlayUploaded = b;
            } catch (RuntimeException e) {
                FLog.w(TAG, "layer overlay upload failed", e);
                return false;
            }
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        GLES20.glViewport(0, 0, vw, vh);
        GLES20.glUseProgram(layerProgram);
        bindQuad(layerProgram);
        setSampler(layerProgram, "uBaseSampler", targets[src][0], 0, true);
        setSampler(layerProgram, "uLayerSampler", layerOverlayTexId, 1, true);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return true;
    }

    private boolean drawBelowBlend(@NonNull android.graphics.Bitmap b, int src, int dst, int vw, int vh) {
        if (belowBlendTexId == 0) belowBlendTexId = newStillTexture();
        if (belowBlendUploaded != b) {
            try {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, belowBlendTexId);
                android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
                belowBlendUploaded = b;
            } catch (RuntimeException e) {
                FLog.w(TAG, "below-blend overlay upload failed", e);
                return false;
            }
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        GLES20.glViewport(0, 0, vw, vh);
        GLES20.glUseProgram(layerProgram);
        bindQuad(layerProgram);
        setSampler(layerProgram, "uBaseSampler", targets[src][0], 0, true);
        setSampler(layerProgram, "uLayerSampler", belowBlendTexId, 1, true);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return true;
    }

    /** Pose-animated below-blend overlay: per-item textured quad via Pip path (spec §3). */
    private int drawOverlayPip(@NonNull Pip p, int src, int vw, int vh) {
        if (!p.rendersAnything()) return src;
        int dst = src == 0 ? 1 : 0;
        int tex = overlayTextureFor(p);
        if (tex == 0) return src;
        return drawPip(p, src, dst, vw, vh, tex) ? dst : src;
    }

    private int overlayTextureFor(@NonNull Pip p) {
        overlayKeysInFrame.add(p.clipId);
        android.graphics.Bitmap b = p.still;
        Integer have = overlayTexIds.get(p.clipId);
        if (b == null || b.isRecycled()) return have == null ? 0 : have;
        if (have != null && overlayUploaded.get(p.clipId) == b) return have;
        int id = have == null ? newStillTexture() : have;
        try {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id);
            android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
            FLog.d("OverlayTex", "overlay upload OK " + p.clipId + " tex=" + id + " " + b.getWidth() + "x" + b.getHeight());
        } catch (RuntimeException e) {
            FLog.w(TAG, "overlay upload failed for " + p.clipId, e);
            return have == null ? 0 : have;
        }
        overlayTexIds.put(p.clipId, id);
        overlayUploaded.put(p.clipId, b);
        return id;
    }

    private void evictUnusedOverlays() {
        java.util.Iterator<java.util.Map.Entry<String, Integer>> it = overlayTexIds.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<String, Integer> e = it.next();
            if (overlayKeysInFrame.contains(e.getKey())) continue;
            try { GLES20.glDeleteTextures(1, new int[]{e.getValue()}, 0); } catch (Exception ignored) {}
            it.remove();
            overlayUploaded.remove(e.getKey());
        }
    }

    /**
     * The PiP composite program for {@code p}'s effect stack and texture variant, compiled on
     * demand.
     *
     * <p>Keyed on the stack's source plus the variant (live OES vs uploaded still), so an
     * unchanged stack reuses its program, a slider drag that only moves uniform VALUES never
     * recompiles, and two PiPs carrying different stacks no longer evict each other's program
     * on every frame.</p>
     */
    private int pipProgramFor(@NonNull Pip p) {
        // The SHAPE COUNT is part of the key: it sizes the mask uniform arrays, so it is part
        // of the shader text. One mask compiles the same program it always did.
        // The PIN is part of the key too, for the same reason: it rewrites the shader text.
        // An unpinned object's key is unchanged from "-", so its program is the one it has
        // always compiled.
        // SPEC E mesh composite ("m" first char) picks the stamp-sampling variant (FBO, no flip);
        // an unmeshed object's key is unchanged so its program is byte-for-byte what shipped.
        String key = (p.meshComposite ? "m" : (p.still == null ? "o" : "s")) + (p.extras ? "x" : "-")
                + (p.pinned() ? "p" : "-")
                + "m" + p.maskShapes + p.fxKey;
        Integer have = pipPrograms.get(key);
        if (have != null) return have;
        int prog;
        try {
            prog = buildProgram(FxGlSource.VERTEX_SHADER,
                    pipFragment(p.fused, p.still != null, p.extras, p.maskShapes,
                            p.pinned(), p.meshComposite));
            FLog.d("FxMultiPip", "pip program compiled key=" + key + " -> " + prog);
        } catch (Exception e) {
            // Fall back to the PLAIN composite, which is what the log claims happens. A 0 latch
            // drops this PiP from the chain rather than retrying a broken stack every frame —
            // the same "absent until fixed" behaviour a still that never decodes has.
            FLog.w(TAG, "PiP FX compile failed; compositing ungraded", e);
            int fallback = 0;
            try {
                fallback = buildProgram(FxGlSource.VERTEX_SHADER,
                        pipFragment(null, p.still != null, p.extras, p.maskShapes,
                                p.pinned(), p.meshComposite));
            } catch (Exception fatal) {
                FLog.e(TAG, "plain PiP composite failed too", fatal);
                // A many-shape mask is the one thing here that can outgrow a GPU's fragment
                // uniform budget, and losing the object entirely would be WORSE than the
                // shape-0-only preview this replaced. Retry at one shape; drawPip uploads
                // whatever count actually compiled, so the arrays and the shader agree.
                if (p.maskShapes > 1) {
                    try {
                        fallback = buildProgram(FxGlSource.VERTEX_SHADER,
                                pipFragment(null, p.still != null, p.extras, 1,
                                        p.pinned(), p.meshComposite));
                        if (fallback != 0) shapesCompiled.put(fallback, 1);
                    } catch (Exception ignored) {
                        FLog.e(TAG, "single-shape PiP composite failed too", ignored);
                    }
                }
                // LAST RESORT: drop the corner pin. A 0 latch removes the object from the
                // preview entirely, and an image drawn FLAT for a session is recoverable where a
                // vanished image is not — the same ranking CornerPin.buildMatrix already applies
                // when the solve refuses. Only reached if a driver rejects the pinned variant
                // outright, since every earlier attempt kept it.
                // SPEC E: a mesh composite never pins (stamp already pinned via H); still, if a
                // mesh program somehow refused, fall back to the flat still variant rather than
                // vanishing — same recoverable ranking (flat for a session beats gone).
                if (fallback == 0 && p.pinned()) {
                    try {
                        fallback = buildProgram(FxGlSource.VERTEX_SHADER,
                                pipFragment(null, p.still != null, p.extras, 1, false, false));
                        if (fallback != 0) shapesCompiled.put(fallback, 1);
                        FLog.e(TAG, "corner-pinned PiP composite refused; drawing unpinned");
                    } catch (Exception ignored) {
                        FLog.e(TAG, "unpinned PiP composite failed too", ignored);
                    }
                }
                if (fallback == 0 && p.meshComposite) {
                    try {
                        fallback = buildProgram(FxGlSource.VERTEX_SHADER,
                                pipFragment(null, p.still != null, p.extras, 1, false, false));
                        if (fallback != 0) shapesCompiled.put(fallback, 1);
                        FLog.e(TAG, "mesh-stamp composite refused; drawing flat still");
                    } catch (Exception ignored) {
                        FLog.e(TAG, "flat still composite failed too", ignored);
                    }
                }
            }
            prog = fallback;
        }
        pipPrograms.put(key, prog);
        return prog;
    }

    /**
     * How many mask shapes a compiled program's uniform arrays actually hold, when that is not
     * simply the {@link Pip}'s own count — see the single-shape retry in {@link #pipProgramFor}.
     */
    @NonNull private final java.util.Map<Integer, Integer> shapesCompiled =
            new java.util.HashMap<>();

    /**
     * Splice the object's fused FX pass into the composite shader.
     *
     * <p>Deliberately the SAME transformation {@code BlendModeGlEffect.fragmentFor} performs:
     * take the compiler's output, discard its {@code main()} (this shader has one, and here the
     * subject is one object's colour rather than a whole frame), keep its declarations minus the
     * ones already present, and fold each card over the object's colour. Doing it differently
     * here is how the editor and the render start disagreeing about what a PiP looks like.</p>
     *
     * <p>{@code extras} additionally splices the chroma key and the wipe reveal — see
     * {@link Pip#extras}. With it false and no stack, this returns the base string untouched, so
     * every PiP program compiled before images arrived is still compiled from the same source.</p>
     */
    @NonNull
    static String pipFragment(@Nullable FxCompiler.Pass fused, boolean still,
                                      boolean extras, int maskShapes, boolean pinned,
                                      boolean meshComposite) {
        // SPEC E: a stamp composite samples its frame-sized FBO without a flip; every other still
        // samples its bitmap upload with one. Textual derivation (see PIP_MESH_FRAGMENT) so the
        // blend/mask/key/FX below cannot drift between the two; an unmeshed object never takes
        // this branch so its source is character-for-character what shipped.
        String base = meshComposite ? PIP_MESH_FRAGMENT
                : (still ? PIP_STILL_FRAGMENT : PIP_FRAGMENT);
        if (fused == null && !extras) {
            return withMaskShapes(pinned ? withCornerPin(base) : base, maskShapes);
        }
        // The extras (key + wipe) go in FIRST, so that once the FX fold is spliced onto the same
        // anchor line the key ends up ABOVE it — the key must measure distance from a colour in
        // the SOURCE image, exactly as ImageBlendGlEffect orders them. Grading first would stop a
        // green screen being green and the key would silently miss.
        String extrasDecls = "";
        String extrasBody = "";
        if (extras) {
            extrasDecls = "uniform vec3 uPipKeyColor;\n"
                    + "uniform vec4 uPipKeyParams;\n"
                    + "uniform float uPipReveal;\n"
                    + com.fadcam.ui.faditor.model.ChromaKey.GLSL_KEY_FN;
                extrasBody =
                        // MASK_WIPE's reveal, in the object's own local space — the same rect the
                        // Canvas renderers clip to, expressed as the one comparison that space makes
                        // free. Its uniform is 1.0 whenever no preset is wiping, so this costs a
                        // compare and nothing else.
                        //
                        // SPEC G: unmirrored first. A mirrored half-extent flips uv, so uv.x is the
                        // SOURCE edge, not the destination one the Canvas clip and the export keep.
                        // Reading it straight would wipe the mirror image of the wipe.
                        "    float rux = uPipHalf.x < 0.0 ? 1.0 - uv.x : uv.x;\n"
                        + "    if (rux > uPipReveal) src.a = 0.0;\n"
                    // Un-premultiplied, because that is what the key is defined on (ChromaKey's
                    // class note: a premultiplied semi-transparent green is darker than the green
                    // it is, so it survives a key that should have eaten it).
                    + "    src.a = fadKeyAlpha(src.rgb / max(src.a, 0.001), src.a,\n"
                    + "                        uPipKeyColor, uPipKeyParams);\n";
        }
        // The FX half is OPTIONAL from here on: an image may carry only a key. Both halves land
        // through the one pair of replaces at the bottom, so there is a single description of
        // where each block goes rather than a copy per combination.
        String decls = "";
        String apply = "";
        String emitted = fused == null ? "" : FxCompiler.emitGlsl(fused, FxGlSource.KERNEL_HALF);
        int mainAt = emitted.indexOf("void main()");
        if (fused != null && mainAt >= 0) {
            decls = emitted.substring(0, mainAt)
                    .replace("uniform sampler2D uTexSampler;\n", "")
                    .replace("varying vec2 vFxUv;\n", "")
                    .replace("precision mediump float;\n", "")
                    .replace("precision highp float;\n", "")
                    // blendPix IS ALREADY IN PIP_FRAGMENT, and GLSL ES 1.00 rejects a second body
                    // outright: "'blendPix' : function already has a body". The whole PiP stack
                    // then failed to compile and fell back to the plain composite, which is
                    // precisely the "inverse still doesn't work on a PiP" report. Both sides pull
                    // the equations from BlendModes, so removing the emitted copy by that exact
                    // string keeps ONE authority and cannot drift out of sync with what was
                    // spliced in.
                    .replace(com.fadcam.ui.faditor.model.BlendModes.glslBlendFnWithModeParam(),
                            "");
            StringBuilder fold = new StringBuilder();
            for (com.fadcam.ui.faditor.fx.FxInstance card : fused.cards) {
                fold.append("    fxc = fxBlendOver(fxc, fx").append(card.slot)
                        .append("(uv, fxc), ")
                        .append(FxCompiler.foldOpacityName(card)).append(", ")
                        .append(FxCompiler.foldBlendName(card)).append(");\n");
            }
            // On the STRAIGHT colour, as the export: a title's soft edge is premultiplied, and an effect that sets a
            // colour (Invert, a pattern) left a light rim there once it was divided by its alpha.
            apply = "    vec4 fxc = vec4(uPipPremul > 0.5 ? src.rgb / max(src.a, 0.001) : src.rgb, src.a);\n" + fold
                    + "    src = vec4(uPipPremul > 0.5 ? fxc.rgb * fxc.a : fxc.rgb, fxc.a);\n";
            // The patterns hash with large numbers, which half precision cannot hold; the export is highp too.
            base = base.replace("precision mediump float;\n", "precision highp float;\n");
        }
        // SPLICED IMMEDIATELY BEFORE main(), not up among the uniforms. The emitted decls
        // include fxBlendOver, which CALLS blendPix, and GLSL ES 1.00 requires a declaration
        // before its use — placing them higher put the caller above the callee and traded
        // "function already has a body" for "no matching overloaded function". Everything
        // spliced here is global scope, so uniforms are equally happy this far down.
        String out = base
                .replace("void main() {\n", extrasDecls + decls + "void main() {\n")
                .replace("    vec4 src = texture2D(uPipTexture, s);\n",
                        "    vec4 src = texture2D(uPipTexture, s);\n" + extrasBody + apply);
        return withMaskShapes(pinned ? withCornerPin(out) : out, maskShapes);
    }

    /**
     * Size the mask uniform arrays and the fold loop to the object's ACTUAL shape count.
     *
     * <p>Clamped to {@link MaskSdf#MAX_SHAPES} — the packer drops shapes past it, so declaring
     * more slots than it can fill would upload garbage — and floored at 1, because a GLSL array
     * of length 0 does not exist and every object compiles the mask block whether it has a mask
     * or not (the {@code uPipMaskOn} branch is what turns it off).</p>
     */
    /**
     * Derive the CORNER-PINNED variant of an assembled composite shader.
     *
     * <p>Textual, exactly as {@link #PIP_STILL_FRAGMENT} is derived, and applied LAST so the
     * anchors it rewrites are the finished ones — in particular the wipe line, which only exists
     * once the extras have been spliced in. An unpinned object never calls this, so its source
     * string is character-for-character what it has always been.</p>
     *
     * <p><b>What the four rewrites do.</b> {@code q} is the fragment's position in the object's
     * own box, {@code -1..1}; the box has already been grown by the excursion (see
     * {@link Pip#pinPad}), so {@code pd} maps it back onto the item's UNPINNED unit rect — the
     * space {@code ImageOverlayDraw} draws in, and the space its reveal clip is expressed in.
     * {@code pq} is then the SOURCE texel: {@code uPinInv} carries the pinned quad back to the
     * straight rect. A {@code pq} outside {@code 0..1} is a fragment inside the padded box but
     * outside the pinned quad — the four regions a pin leaves empty — and returns with the frame
     * already written, which is the same "leave the base alone" the box test performs.</p>
     *
     * <p>The reveal's extra clauses are {@code ImageOverlayDraw}'s {@code clipRect}, which is
     * applied BEFORE the pin and therefore bounds the DESTINATION rect, not the source. They are
     * gated on {@code uPipReveal < 1.0} because with no wipe running there is nothing to clip and
     * the pinned excursions must survive.</p>
     */
    @NonNull
    private static String withCornerPin(@NonNull String fragment) {
        return fragment
                .replace("void main() {\n",
                        "uniform mat3 uPinInv;\n"
                        + "uniform vec4 uPipPad;\n"
                        + "void main() {\n")
                .replace("  vec2 q = r / uPipHalf;\n",
                        "  vec2 q = r / uPipHalf;\n"
                        + "  vec2 pd = (q * 0.5 + 0.5) * uPipPad.zw + uPipPad.xy;\n"
                        // SPEC G: the wipe reads the DESTINATION edge, unmirrored — pd is mirrored
                        // exactly when the half-extent is, and the pad remap is symmetric about
                        // 0.5, so 1.0 - pd.x is the unmirrored coordinate, no new uniform.
                        + "  float rpx = uPipHalf.x < 0.0 ? 1.0 - pd.x : pd.x;\n"
                        + "  vec3 ph = uPinInv * vec3(pd, 1.0);\n"
                        // Guarded at 1e-4, not 1e-6: this shader is mediump, whose smallest
                        // normal value is about 6e-5, so a 1e-6 guard would itself flush to zero
                        // and divide by it. A degenerate w only happens on the horizon line of a
                        // hard tilt, where the huge pq that results fails the 0..1 test anyway.
                        + "  float pz = ph.z;\n"
                        + "  if (abs(pz) < 0.0001) pz = 0.0001;\n"
                        + "  vec2 pq = ph.xy / pz;\n")
                .replace("    vec2 uv = q * 0.5 + 0.5;\n",
                        "    if (pq.x < 0.0 || pq.x > 1.0 || pq.y < 0.0 || pq.y > 1.0) return;\n"
                        + "    vec2 uv = pq;\n")
                .replace("    if (rux > uPipReveal) src.a = 0.0;\n",
                        "    if (uPipReveal < 1.0 && (rpx < 0.0 || rpx > uPipReveal\n"
                        + "        || pd.y < 0.0 || pd.y > 1.0)) src.a = 0.0;\n");
    }

    @NonNull
    private static String withMaskShapes(@NonNull String fragment, int maskShapes) {
        int n = Math.max(1, Math.min(MaskSdf.MAX_SHAPES, maskShapes));
        return fragment.replace("__MASKN__", Integer.toString(n));
    }

    /**
     * Composite the PiP: {@code src} → {@code dst}, one pass. {@code stillTexId} is 0 when the
     * pixels arrive on the live decoder's OES surface, or the uploaded 2D texture for a cached
     * still. Returns false when nothing was drawn, so the caller keeps the frame where it was.
     */
    private boolean drawPip(@NonNull Pip p, int src, int dst, int vw, int vh, int stillTexId) {
        int program = pipProgramFor(p);
        if (program == 0) return false;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        GLES20.glViewport(0, 0, vw, vh);
        GLES20.glUseProgram(program);
        bindQuad(program);
        // Every non-texture uniform — geometry, mask (EVERY shape), pin, key, reveal, FX,
        // matte — through the ONE statement the export's GL image pass also uses (PipGl), so
        // the editor and the file cannot draw the same Pip differently.
        Integer compiled = shapesCompiled.get(program);
        PipGl.applyUniforms(program, p, Math.round(vw / texelScale), Math.round(vh / texelScale),
                compiled == null ? -1 : compiled);   // uTexel in SOURCE pixels (STU-7j)
        // MaskAids, the EDITOR only: set here and not in PipGl, which the film draws through too. The film's
        // programs never have this uniform written, so there it stays 0.
        setF(program, "uPipMaskFaint", com.fadcam.ui.faditor.tools.MaskAids.faintOf(p.clipId));
        setSampler(program, "uTexSampler", targets[src][0], 0, true);
        int loc = GLES20.glGetUniformLocation(program, "uPipTexture");
        if (loc >= 0) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
            if (stillTexId != 0) {
                // Uploaded still frame (plain 2D). The shader variant samples it with v flipped.
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, stillTexId);
            } else {
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, pipTexIds[p.liveSlot]);
            }
            GLES20.glUniform1i(loc, 1);
        }
        if (stillTexId == 0) {
            // The decoder's transform matrix exists only on the OES path; the still variant
            // strips it (location -1, which GLES ignores).
            GLES20.glUniformMatrix4fv(
                    GLES20.glGetUniformLocation(program, "uPipTexMatrix"), 1, false,
                    pipTexMatrix[p.liveSlot], 0);
        }
        if (p.matteOn) {
            int matteTex = matteTextureFor(p);
            // Bind on unit 2; driver will ignore if location -1
            int matteLoc = GLES20.glGetUniformLocation(program, "uMatteSampler");
            if (matteLoc >= 0 && matteTex != 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE2);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, matteTex);
                GLES20.glUniform1i(matteLoc, 2);
            }
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return true;
    }

    /**
     * Composite one PiP rung over the frame in {@code src}; returns the slot now holding the
     * frame. A PiP whose pixels are not there yet (live decoder yet to produce a frame, still
     * yet to decode) contributes nothing — the slot stays {@code src}, matching the "absent
     * until ready" behaviour the sibling stills have always had.
     */
    private final java.util.EnumMap<RigidTextureShutterPass.Source, RigidTextureShutterPass> stillShutters =
            new java.util.EnumMap<>(RigidTextureShutterPass.Source.class);
    private final java.util.EnumSet<RigidTextureShutterPass.Source> failedStillShutters =
            java.util.EnumSet.noneOf(RigidTextureShutterPass.Source.class);
    private final java.util.EnumSet<RigidTextureShutterPass.Source> loggedStillShutters =
            java.util.EnumSet.noneOf(RigidTextureShutterPass.Source.class);

    void setSpineShutter(@Nullable ShutterExposure exposure) {
        spineShutter = exposure;
    }

    private static final RigidShutterPlan SHUTTER_WARMUP = new RigidShutterPlan(
            new SweptBounds(0, 0, 1, 1),
            List.of(new RigidShutterPlan.Tap(new ItemMotionSampler.Affine(1, 0, 0, 1, 0, 0), 1)));

    private RigidTextureShutterPass shutterProgram(RigidTextureShutterPass.Source source)
            throws androidx.media3.common.util.GlUtil.GlException {
        var pass = stillShutters.get(source);
        if (pass == null) {
            pass = new RigidTextureShutterPass(source);
            stillShutters.put(source, pass);
        }
        return pass;
    }

    private void prepareShutterPrograms(@Nullable CompositePlan composite, int width, int height) {
        if (spineShutter != null) prepareShutter(RigidTextureShutterPass.Source.SPINE, width, height);
        if (composite == null) return;
        for (Rung rung : composite.rungs) {
            if (rung.pipShutter != null) {
                prepareShutter(rung.pipShutter.shutter().source(), width, height);
            } else if (rung.shutter != null) {
                prepareShutter(rung.shutter.source(), width, height);
            }
        }
    }

    /** Warm the driver's first draw on scratch before the first moving frame needs the shader. */
    private void prepareShutter(RigidTextureShutterPass.Source source, int width, int height) {
        if (stillShutters.containsKey(source) || failedStillShutters.contains(source)) return;
        long startNs = System.nanoTime();
        try {
            var pass = shutterProgram(source);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[1][1]);
            GLES20.glViewport(0, 0, 1, 1);
            pass.draw(targets[0][0], 1, 1, SHUTTER_WARMUP, targets[0][0], 1f);
            if (com.fadcam.BuildConfig.DEBUG) {
                FLog.i(TAG, "prepared shutter " + source + " in "
                        + (System.nanoTime() - startNs) / 1_000_000L + "ms");
            }
        } catch (androidx.media3.common.util.GlUtil.GlException error) {
            failedStillShutters.add(source);
            FLog.w(TAG, "Could not prepare " + source + " shutter; drawing sharp", error);
        } finally {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[0][1]);
            GLES20.glViewport(0, 0, width, height);
        }
    }

    // ── STU-maskwhere: the main clip's mask, drawn as the film draws it (ClipMaskExportEffect) ──

    /**
     * The frame times the mask's cover. Nothing lies under the main track, so where the clip is cut away the frame is
     * black (the owner, 12-30: "if I'm masking on a main track clip, I'm probably just trying to black something out").
     * {@code uFaint} is MaskAids' floor, written by the editor only.
     */
    private static final String SPINE_MASK_FRAGMENT =
            "#version 100\n"
            + "precision mediump float;\n"
            + "varying vec2 vFxUv;\n"
            + "uniform sampler2D uTexSampler;\n"
            + "uniform vec4 uGeo[__MASKN__];\n"
            + "uniform vec2 uRot[__MASKN__];\n"
            + "uniform float uCorner[__MASKN__];\n"
            + "uniform float uFeather[__MASKN__];\n"
            + "uniform float uOp[__MASKN__];\n"
            + "uniform float uInvert;\n"
            + "uniform float uFaint;\n"
            + "uniform vec2 uTexel;\n"
            + MaskSdf.GLSL_MASK_FN
            + "void main() {\n"
            + "  vec2 frame = vec2(1.0) / uTexel;\n"
            + "  float inside = 0.0;\n"
            + "  for (int i = 0; i < __MASKN__; i++) {\n"
            + "    float sd = fxShapeSd(vFxUv, frame, uGeo[i], uRot[i], uCorner[i]);\n"
            + "    float c = fxCoverageOf(sd, uFeather[i]);\n"
            + "    if (i == 0) inside = c;\n"
            + "    else if (uOp[i] > 1.5) inside = min(inside, c);\n"
            + "    else if (uOp[i] > 0.5) inside = min(inside, 1.0 - c);\n"
            + "    else inside = max(inside, c);\n"
            + "  }\n"
            + "  gl_FragColor = texture2D(uTexSampler, vFxUv) * max(fxMaskCover(inside, uInvert), uFaint);\n"
            + "}\n";

    /** The playhead clip's mask as it stands at the playhead (keys resolved), and whose it is. */
    private static final class SpineMask {
        final com.fadcam.ui.faditor.model.CompositingSpec spec;
        @Nullable final String clipId;
        SpineMask(com.fadcam.ui.faditor.model.CompositingSpec spec, @Nullable String clipId) {
            this.spec = spec;
            this.clipId = clipId;
        }
    }

    @Nullable private volatile SpineMask spineMask;
    /** One program per count of shapes, as a Pip's. */
    private final android.util.SparseIntArray spineMaskPrograms = new android.util.SparseIntArray();
    private boolean spineMaskFailed;

    /** The playhead clip's mask, resolved at the playhead, or null for none. */
    public void setSpineMask(@Nullable com.fadcam.ui.faditor.model.CompositingSpec resolved, @Nullable String clipId) {
        if (resolved == null || !resolved.hasMasks()) {
            if (spineMask == null) return;
            spineMask = null;
            requestFrame();
            return;
        }
        spineMask = new SpineMask(resolved.copy(), clipId);
        requestFrame();
    }

    /** The masked frame: {@code src} to the other slot, or {@code src} itself when there is no mask. */
    private int drawSpineMask(int src, int vw, int vh) {
        SpineMask m = drawn.mask;
        if (m == null || spineMaskFailed) return src;
        int fw = Math.max(1, Math.round(vw / texelScale)), fh = Math.max(1, Math.round(vh / texelScale));
        float[] geo = MaskSdf.packShapes(m.spec, fw, fh);
        int[] ops = MaskSdf.packOps(m.spec);
        int n = Math.max(1, Math.min(MaskSdf.MAX_SHAPES, geo.length / MaskSdf.FLOATS_PER_SHAPE));
        int program = spineMaskPrograms.get(n);
        if (program == 0) {
            program = buildProgram(FxGlSource.VERTEX_SHADER, SPINE_MASK_FRAGMENT.replace("__MASKN__", Integer.toString(n)));
            if (program == 0) {
                spineMaskFailed = true;
                FLog.w(TAG, "The main clip's mask did not compile; the clip is drawn whole");
                return src;
            }
            spineMaskPrograms.put(n, program);
        }
        float[] g4 = new float[n * 4], r2 = new float[n * 2], co = new float[n], fe = new float[n], op = new float[n];
        for (int i = 0; i < n; i++) {
            int o = i * MaskSdf.FLOATS_PER_SHAPE;
            System.arraycopy(geo, o, g4, i * 4, 4);
            r2[i * 2] = geo[o + 4];
            r2[i * 2 + 1] = geo[o + 5];
            co[i] = geo[o + 6];
            fe[i] = geo[o + 7];
            op[i] = i < ops.length ? ops[i] : 0f;
        }
        int dst = src == 0 ? 1 : 0;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
        GLES20.glViewport(0, 0, vw, vh);
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glUseProgram(program);
        bindQuad(program);
        setSampler(program, "uTexSampler", targets[src][0], 0, true);
        PipGl.setF4v(program, "uGeo", g4, n);
        PipGl.setF2v(program, "uRot", r2, n);
        PipGl.setF1v(program, "uCorner", co, n);
        PipGl.setF1v(program, "uFeather", fe, n);
        PipGl.setF1v(program, "uOp", op, n);
        setF(program, "uInvert", m.spec.invertMasks ? 1f : 0f);
        setF(program, "uFaint", com.fadcam.ui.faditor.tools.MaskAids.faintOf(m.clipId));
        setF2(program, "uTexel", 1f / fw, 1f / fh);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return dst;
    }

    // ── STU-bendmain: the main clip's bend, drawn as the film draws it (ClipBendExportEffect.Place) ──

    /** What the playhead clip's bend needs: the bend, the clip's own time and where the clip sits. */
    private static final class SpineBend {
        final com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec spec;
        final long localMs;
        final float[] pose;
        SpineBend(com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec spec, long localMs, float[] pose) {
            this.spec = spec;
            this.localMs = localMs;
            this.pose = pose;
        }
    }

    @Nullable private volatile SpineBend spineBend;
    /** {texture, frame buffer, width, height}: the clip's picture lifted out of the frame, its top row first. */
    @Nullable private int[] spineBendTop;
    private boolean spineBendFailed;

    /**
     * The playhead clip's bend, or null for none. {@code pose} is the clip's place ({@code Clip.spinePoseAt}), the
     * identity for a clip that sits where the fit put it. The bend and the place are drawn in one stroke, in the
     * slot of the flat place pass, so a bend that swells past the clip's edge is not cut at the frame's.
     */
    public void setSpineBend(@Nullable com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec spec, long localMs,
                             @Nullable float[] pose) {
        if (spec == null) {
            if (spineBend == null) return;
            spineBend = null;
            requestFrame();
            return;
        }
        float[] p = new float[com.fadcam.ui.faditor.model.SpineTransform.POSE];
        if (pose != null) System.arraycopy(pose, 0, p, 0, p.length);
        else com.fadcam.ui.faditor.model.SpineTransform.identity(p);
        spineBend = new SpineBend(spec, Math.max(0L, localMs), p);
        requestFrame();
    }

    /** The picture's share of the frame's width and height once staged and cropped: the film's fit box. */
    @NonNull
    private float[] spineBox(int vw, int vh) {
        float[] pr = pictureRect(vw, vh);
        float[] c = drawn.crop;
        if (c == null || c.length < 4) return new float[]{pr[2], pr[3]};
        float cw = c[2] - c[0], ch = c[3] - c[1];
        if (cw <= 0.001f || ch <= 0.001f || cw > 1f || ch > 1f) return new float[]{pr[2], pr[3]};
        int sw = drawn.sourceW > 0 ? drawn.sourceW : vw, sh = drawn.sourceH > 0 ? drawn.sourceH : vh;
        float content = (cw * sw) / (ch * sh), frame = (float) vw / (float) vh;
        return content >= frame ? new float[]{1f, frame / content} : new float[]{content / frame, 1f};
    }

    /** The bent clip at its place: {@code src} to the other slot; -1 when it cannot be drawn (the flat pass runs). */
    private int drawSpineBend(@NonNull SpineBend bend, int src, int vw, int vh) {
        if (spineBendFailed || cropProgram == 0) return -1;
        try {
            float[] box = spineBox(vw, vh);
            int bw = Math.max(1, Math.round(box[0] * vw)), bh = Math.max(1, Math.round(box[1] * vh));
            if (spineBendTop == null || spineBendTop[2] != bw || spineBendTop[3] != bh) {
                if (spineBendTop != null) {
                    GLES20.glDeleteFramebuffers(1, new int[]{spineBendTop[1]}, 0);
                    GLES20.glDeleteTextures(1, new int[]{spineBendTop[0]}, 0);
                }
                int tex = androidx.media3.common.util.GlUtil.createTexture(bw, bh, false);
                spineBendTop = new int[]{tex, androidx.media3.common.util.GlUtil.createFboForTexture(tex), bw, bh};
            }
            // The picture's box out of the frame, turned over: the stamp reads a picture top row first.
            GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, spineBendTop[1]);
            GLES20.glViewport(0, 0, bw, bh);
            GLES20.glClearColor(0f, 0f, 0f, 0f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glUseProgram(cropProgram);
            bindQuad(cropProgram);
            setSampler(cropProgram, "uTexSampler", targets[src][0], 0, true);
            setFn(cropProgram, "uCropSrc",
                    new float[]{(1f - box[0]) / 2f, (1f - box[1]) / 2f + box[1], box[0], -box[1]}, 4);
            setFn(cropProgram, "uCropDst", new float[]{0f, 0f, 1f, 1f}, 4);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);

            float[] pose = bend.pose;
            meshStamp.configure(vw, vh);
            int stamp = meshStamp.renderTextureToStamp(spineBendTop[0], bend.spec, bend.localMs,
                    pose[com.fadcam.ui.faditor.model.SpineTransform.CX], pose[com.fadcam.ui.faditor.model.SpineTransform.CY],
                    com.fadcam.ui.faditor.export.ClipBend.across(pose) * box[0],
                    com.fadcam.ui.faditor.export.ClipBend.down(pose) * box[1],
                    pose[com.fadcam.ui.faditor.model.SpineTransform.ROT], 1f,
                    com.fadcam.ui.faditor.export.ClipBend.mirrorX(pose),
                    com.fadcam.ui.faditor.export.ClipBend.mirrorY(pose));
            if (stamp == 0) return -1;
            // The stamp is the whole frame already.
            int dst = src == 0 ? 1 : 0;
            GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
            GLES20.glViewport(0, 0, vw, vh);
            GLES20.glClearColor(0f, 0f, 0f, 0f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glUseProgram(cropProgram);
            bindQuad(cropProgram);
            setSampler(cropProgram, "uTexSampler", stamp, 0, true);
            setFn(cropProgram, "uCropSrc", new float[]{0f, 0f, 1f, 1f}, 4);
            setFn(cropProgram, "uCropDst", new float[]{0f, 0f, 1f, 1f}, 4);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            return dst;
        } catch (Exception e) {
            spineBendFailed = true;
            FLog.w(TAG, "a bent main clip did not draw; it is shown flat", e);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[src][1]);
            GLES20.glViewport(0, 0, vw, vh);
            return -1;
        }
    }

    private int drawSpineWithShutter(int src, int width, int height) {
        // A bent clip has no trail in the film either (ClipPicture): the bend and the place in one stroke.
        SpineBend bend = drawn.bend;
        if (bend != null) {
            int bent = drawSpineBend(bend, src, width, height);
            if (bent >= 0) return bent;
        }
        var frame = motionFrame;
        var sampler = drawnOld ? null : spineShutter;   // its path is the playhead clip's
        var source = RigidTextureShutterPass.Source.SPINE;
        if (frame != null && sampler != null && !failedStillShutters.contains(source)) {
            var exposure = sampler.at(frame.editorTimeUs(), frame.periodUs(), width, height);
            if (exposure != null) {
                int dst = src == 0 ? 1 : 0;
                try {
                    var pass = shutterProgram(source);
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
                    GLES20.glViewport(0, 0, width, height);
                    pass.draw(targets[src][0], width, height, exposure.plan(), 0, 1f);
                    if (com.fadcam.BuildConfig.DEBUG && loggedStillShutters.add(source)) {
                        FLog.i(TAG, "live spine shutter editorUs=" + frame.editorTimeUs()
                                + " periodUs=" + frame.periodUs() + " taps="
                                + exposure.plan().taps().size());
                    }
                    return dst;
                } catch (androidx.media3.common.util.GlUtil.GlException error) {
                    failedStillShutters.add(source);
                    FLog.w(TAG, "Spine shutter unavailable; drawing sharp", error);
                } finally {
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                }
            }
        }
        float[] pose = drawn.pose;
        return pose == null ? src : drawSpineTransform(pose, src, width, height);
    }

    private int drawRung(Rung rung, int src, int width, int height) {
        if (rung.avatar != null) {
            var frame = motionFrame;
            if (frame != null && !rung.avatar.placement().isVisibleAt(frame.editorTimeUs() / 1000L)) return src;
            return drawAvatarShutter(rung, src, width, height);
        }
        if (rung.pipShutter != null) {
            return drawLivePipShutter(rung.pip, rung.pipShutter, src, width, height);
        }
        if (rung.neighboringCells != null && motionFrame != null) {
            for (var cell : rung.neighboringCells) {
                if (cell.covers(motionFrame.editorTimeUs())) {
                    return drawStillShutter(cell.pip(), cell.shutter(), src, width, height);
                }
            }
            return drawPipRung(rung.pip, src, width, height);
        }
        return rung.shutter == null ? drawPipRung(rung.pip, src, width, height)
                : drawStillShutter(rung.pip, rung.shutter, src, width, height);
    }

    private RecordedAvatarMotion.Source avatarSource;
    private RecordedAvatarMotion.PreviewReplay avatarReplay;
    private RecordedAvatarStampGl avatarStamp;
    // A failed replay should fall back for this source without blocking a replacement.
    private RecordedAvatarMotion.Source failedAvatarSource;

    private int drawAvatarShutter(Rung rung, int src, int width, int height) {
        var motion = rung.avatar;
        var frame = motionFrame;
        if (motion == null || frame == null || motion.source() == failedAvatarSource) {
            return drawPipRung(rung.pip, src, width, height);
        }
        var source = motion.source();
        try {
            long editorUs = frame.editorTimeUs();
            var item = motion.placement();
            long itemStartUs = item.getStartMs() * 1000L;
            var segment = source.takeBreaks().splitWindow(editorUs,
                    Math.max(itemStartUs, motion.pieceStartUs()),
                    Math.min(RecordedAvatarMotion.itemEndUs(item), motion.pieceEndUs()));
            if (segment.hasSamples()) {
                var schedule = RecordedAvatarMotion.plan(item, editorUs, frame.periodUs(),
                        segment.firstValidUs(), segment.lastValidUs() + 1L, motion.placementBreaks());
                if (schedule != null) {
                    if (source != avatarSource) {
                        releaseAvatarShutter();
                        avatarReplay = source.open(getContext(), Math.max(256, Math.max(width, height)));
                        avatarSource = source;
                    }
                    long[] times = schedule.timesUs();
                    var taps = avatarReplay.begin(times[0] - itemStartUs, times[times.length - 1] - itemStartUs);
                    if (taps != null) {
                        if (avatarStamp == null) avatarStamp = new RecordedAvatarStampGl();
                        int stamp = avatarStamp.render(width, height, schedule, itemStartUs, taps,
                                com.fadcam.ui.faditor.motion.MotionItemAdapters.sprite(
                                        item, width, height, source.aspect()),
                                us -> RecordedAvatarMotion.opacity(item, us));
                        if (stamp != 0) {
                            int dst = src == 0 ? 1 : 0;
                            avatarStamp.composite(targets[dst][1], targets[src][0], stamp, width, height);
                            return dst;
                        }
                    }
                }
            }
        } catch (Exception | OutOfMemoryError failure) {
            releaseAvatarShutter();
            failedAvatarSource = source;
            FLog.w(TAG, "Recorded avatar shutter unavailable; drawing sharp", failure);
        }
        return drawPipRung(rung.pip, src, width, height);
    }

    private void releaseAvatarShutter() {
        if (avatarStamp != null) {
            try { avatarStamp.release(); } catch (Exception ignored) { }
        }
        if (avatarReplay != null) {
            try { avatarReplay.release(); } catch (Exception ignored) { }
        }
        avatarReplay = null;
        avatarSource = null;
        avatarStamp = null;
        failedAvatarSource = null;
    }

    private int drawStillShutter(Pip p, StillShutter shutter, int src, int width, int height) {
        var frame = motionFrame;
        var source = shutter.source();
        var exposure = frame == null || failedStillShutters.contains(source) ? null
                : shutter.exposure().at(frame.editorTimeUs(), frame.periodUs(), width, height);
        if (exposure == null) return drawPipRung(p, src, width, height);
        int still = stillTextureFor(p);
        if (still == 0) return src;
        int dst = src == 0 ? 1 : 0;
        try {
            var pass = shutterProgram(source);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
            GLES20.glViewport(0, 0, width, height);
            pass.draw(still, width, height, exposure.plan(), targets[src][0], exposure.opacity());
            if (com.fadcam.BuildConfig.DEBUG && loggedStillShutters.add(source)) {
                FLog.i(TAG, "live " + (p.clipId.startsWith("title-motion#") ? "title"
                        : source == RigidTextureShutterPass.Source.PICTURE ? "picture" : "sprite")
                        + " shutter editorUs=" + frame.editorTimeUs() + " periodUs=" + frame.periodUs()
                        + " taps=" + exposure.plan().taps().size());
            }
            return dst;
        } catch (androidx.media3.common.util.GlUtil.GlException e) {
            failedStillShutters.add(source);
            FLog.w(TAG, "Still shutter unavailable; drawing sharp", e);
            return drawPipRung(p, src, width, height);
        } finally {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        }
    }

    private int motionPipTex, motionPipFbo, motionPipWidth, motionPipHeight;

    private int drawLivePipShutter(Pip p, LivePipShutter motion, int src, int width, int height) {
        var frame = motionFrame;
        var source = RigidTextureShutterPass.Source.VIDEO_OVERLAY;
        var exposure = frame == null || failedStillShutters.contains(source) ? null
                : motion.shutter().exposure().at(frame.editorTimeUs(), frame.periodUs(), width, height);
        if (exposure == null) return drawPipRung(p, src, width, height);
        if (!p.rendersAnything()) return src;
        int slot = p.liveSlot;
        SurfaceTexture input = slot >= 0 && slot < livePipInputs ? pipTextures[slot] : null;
        if (input == null || !pipHasFrame[slot]) return src;
        int dst = src == 0 ? 1 : 0;
        try {
            input.updateTexImage();
            input.getTransformMatrix(pipTexMatrix[slot]);
            float maxEdge = Math.min(2048, Math.max(width, height));
            float scale = Math.min(1f, maxEdge / Math.max(motion.sourceWidth(), motion.sourceHeight()));
            ensureMotionPipTarget(Math.max(1, Math.round(scale * motion.sourceWidth())),
                    Math.max(1, Math.round(scale * motion.sourceHeight())));
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, motionPipFbo);
            GLES20.glViewport(0, 0, motionPipWidth, motionPipHeight);
            GLES20.glUseProgram(stageProgram);
            bindQuad(stageProgram);
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(stageProgram, "uTexMatrix"),
                    1, false, pipTexMatrix[slot], 0);
            setF(stageProgram, "uRotation", 0f);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, pipTexIds[slot]);
            GLES20.glUniform1i(GLES20.glGetUniformLocation(stageProgram, "uOesTexture"), 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);

            var pass = shutterProgram(source);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[dst][1]);
            GLES20.glViewport(0, 0, width, height);
            int picture = motionPipTex;
            if (p.look != null && lookReady(p.look)) {   // the table before the blur, as on the main clip; a keyed one is never blurred
                int looked = lookedPicture.draw(lookTable, p.look, motionPipTex, false, motionPipWidth, motionPipHeight, p.keyColor, p.keyParams);
                if (looked != 0) picture = looked;
            }
            pass.draw(picture, width, height, exposure.plan(), targets[src][0], exposure.opacity());
            if (com.fadcam.BuildConfig.DEBUG && loggedStillShutters.add(source)) {
                FLog.i(TAG, "live pip shutter editorUs=" + frame.editorTimeUs()
                        + " periodUs=" + frame.periodUs() + " taps=" + exposure.plan().taps().size());
            }
            return dst;
        } catch (RuntimeException | androidx.media3.common.util.GlUtil.GlException error) {
            failedStillShutters.add(source);
            FLog.w(TAG, "PiP shutter unavailable; drawing sharp", error);
            return drawPipRung(p, src, width, height);
        } finally {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        }
    }

    private void ensureMotionPipTarget(int width, int height)
            throws androidx.media3.common.util.GlUtil.GlException {
        if (motionPipFbo != 0 && motionPipWidth == width && motionPipHeight == height) return;
        releaseMotionPipTarget();
        motionPipTex = androidx.media3.common.util.GlUtil.createTexture(width, height, false);
        motionPipFbo = androidx.media3.common.util.GlUtil.createFboForTexture(motionPipTex);
        motionPipWidth = width;
        motionPipHeight = height;
    }

    private void releaseMotionPipTarget() {
        if (motionPipFbo != 0) GLES20.glDeleteFramebuffers(1, new int[]{motionPipFbo}, 0);
        if (motionPipTex != 0) GLES20.glDeleteTextures(1, new int[]{motionPipTex}, 0);
        motionPipFbo = 0;
        motionPipTex = 0;
    }

    private int drawPipRung(@NonNull Pip p, int src, int vw, int vh) {
        if (!p.rendersAnything()) return src;
        // SPEC E mesh: bent images render via the shared stamp (frame-sized FBO) then composite
        // as identity; identity/false/degraded fall back to the flat path below (recoverable, never
        // vanishing — same ranking as the corner-pin fallback).
        if (p.mesh != null && p.mesh.spec != null) {
            return drawMeshRung(p, src, vw, vh);
        }
        int dst = src == 0 ? 1 : 0;
        if (p.still == null) {
            // This PiP's own live decoder, on its own OES surface. A slot that has not been
            // built or has not produced a frame contributes nothing rather than sampling
            // whatever another PiP last left in a neighbouring texture.
            int slot = p.liveSlot;
            SurfaceTexture st = slot < livePipInputs ? pipTextures[slot] : null;
            if (st == null || !pipHasFrame[slot]) return src;
            st.updateTexImage();
            st.getTransformMatrix(pipTexMatrix[slot]);
            if (p.look != null && drawLooked(p, src, dst, vw, vh, 0)) return dst;
            return drawPip(p, src, dst, vw, vh, 0) ? dst : src;
        }
        int tex = stillTextureFor(p);
        if (tex == 0) return src;
        if (p.look != null && drawLooked(p, src, dst, vw, vh, tex)) return dst;
        return drawPip(p, src, dst, vw, vh, tex) ? dst : src;
    }

    /**
     * STU-pipfilter: a small video that has a look, its table first and then all the rest as {@link #drawPip} does it. {@code still} is its
     * uploaded picture, or 0 for the live one. False when the table cannot be drawn: the caller draws it without.
     */
    private boolean drawLooked(@NonNull Pip p, int src, int dst, int vw, int vh, int still) {
        if (p.look == null || !lookReady(p.look)) return false;
        int[] size = OesFrameCopy.sizeFor(2f * p.halfW, 2f * p.halfH, vw, vh);
        int picture = still != 0 ? still : liveMeshCopy.copy(pipTexIds[p.liveSlot], pipTexMatrix[p.liveSlot], size[0], size[1]);
        int looked = lookedPicture.draw(lookTable, p.look, picture, true, size[0], size[1], p.keyColor, p.keyParams);
        return looked != 0 && drawPip(p.afterLook(), src, dst, vw, vh, looked);
    }

    /**
     * SPEC E mesh rung: stamp the bend into the shared frame-sized FBO, then composite as
     * identity (alpha/reveal already baked in the stamp, so 1,1 here avoids doubling; mask,
     * key, FX and blend ride the composite exactly as the flat path does, in frame space).
     * Identity/false/degraded stamp (0) falls back to the flat still path — a bent image drawn
     * flat for a frame is recoverable, a vanished image is not.
     */
    private int drawMeshRung(@NonNull Pip p, int src, int vw, int vh) {
        MeshInputs mi = p.mesh;
        if (mi == null) return src;
        var authored = mi.authored;
        var frame = motionFrame;
        if (authored != null && frame != null && motionClock.isCurrent(frame)) {
            long editorUs = frame.editorTimeUs();
            if (editorUs >= authored.pieceStartUs() && editorUs < authored.pieceEndUs()) {
                long editorMs = Math.floorDiv(editorUs, 1000L);
                if (!authored.item().isVisibleAt(editorMs)) return src;
                var cell = authored.cellAt(editorUs);
                if (cell != null) {
                    int dst = src == 0 ? 1 : 0;
                    if (drawAuthoredMesh(authored, cell, frame, src, dst, vw, vh)) return dst;
                    return drawSharpAuthoredMesh(authored, cell, editorUs, src, vw, vh);
                }
            }
        }
        return drawMeshStamp(p, mi, src, vw, vh);
    }

    private int drawSharpAuthoredMesh(AuthoredMeshSource authored,
            com.fadcam.ui.faditor.sprite.SpriteOverlayView.MotionCell cell, long editorUs,
            int src, int width, int height) {
        var item = authored.item();
        var pose = AuthoredSpriteMeshExposure.sharpPoseAt(item, editorUs);
        if (pose == null) return src;
        float wNorm = pose.height() * cell.aspect() * height / width;
        Pip sharp = Pip.ofImage(pose.cx(), pose.cy(), wNorm / 2f, pose.height() / 2f,
                pose.rotation(), pose.alpha(), null, pose.editorMs(), null, 0f, width, height,
                item.getId(), cell.bitmap(), 1f);
        var mesh = new MeshInputs(item.getMesh(), pose.localMs(), pose.cx(), pose.cy(), wNorm, pose.height(),
                0f, 0f, false, pose.rotation(), 1f, 1f, 0f, 0f, pose.alpha(), 1f, null,
                pose.mirrorX(), pose.mirrorY(), null);
        return drawMeshStamp(sharp, mesh, src, width, height);
    }

    private int drawMeshStamp(Pip p, MeshInputs mi, int src, int vw, int vh) {
        android.graphics.Bitmap bmp = p.still;
        if (bmp == null) return drawLiveMeshStamp(p, mi, src, vw, vh);
        if (bmp.isRecycled()) return src;
        int dst = src == 0 ? 1 : 0;
        meshStamp.configure(vw, vh);
        int stampTex = 0;
        try {
            stampTex = meshStamp.renderToStamp(bmp, mi.spec, mi.localMs,
                    mi.cx, mi.cy, mi.wNorm, mi.hNorm,
                    mi.pivOffX, mi.pivOffY, mi.applyPivot, mi.rotDeg,
                    mi.presetScaleX, mi.presetScaleY, mi.presetDx, mi.presetDy,
                    mi.alpha, mi.reveal, mi.cornerPin8,
                    mi.mirrorX, mi.mirrorY);
        } catch (Exception e) {
            FLog.w(TAG, "mesh stamp failed; drawing flat", e);
            stampTex = 0;
        }
        if (stampTex == 0) {
            int tex = stillTextureFor(p);
            if (tex == 0) return src;
            return drawPip(p, src, dst, vw, vh, tex) ? dst : src;
        }
        Pip comp = p.meshCompositePip();
        return drawPip(comp, src, dst, vw, vh, stampTex) ? dst : src;
    }

    /**
     * P010: a BENT live PiP. Its decoder frame is copied out of the OES texture into a plain 2D
     * texture ({@link OesFrameCopy}, the export's copy too), stamped by the shared mesh stamp and
     * composited exactly as a bent picture is. If the copy or the stamp cannot run, the frame is
     * drawn flat from the decoder, as an unbent PiP would be.
     */
    private int drawLiveMeshStamp(Pip p, MeshInputs mi, int src, int vw, int vh) {
        int slot = p.liveSlot;
        SurfaceTexture st = slot >= 0 && slot < livePipInputs ? pipTextures[slot] : null;
        if (st == null || !pipHasFrame[slot]) return src;
        st.updateTexImage();
        st.getTransformMatrix(pipTexMatrix[slot]);
        int dst = src == 0 ? 1 : 0;
        int stampTex = 0;
        try {
            int[] size = OesFrameCopy.sizeFor(mi.wNorm, mi.hNorm, vw, vh);
            int frameTex = liveMeshCopy.copy(pipTexIds[slot], pipTexMatrix[slot], size[0], size[1]);
            if (frameTex != 0) {
                meshStamp.configure(vw, vh);
                stampTex = meshStamp.renderTextureToStamp(frameTex, mi.spec, mi.localMs,
                        mi.cx, mi.cy, mi.wNorm, mi.hNorm, mi.rotDeg, mi.alpha,
                        mi.mirrorX, mi.mirrorY);
            }
        } catch (Exception e) {
            FLog.w(TAG, "bent PiP stamp failed; drawing flat", e);
            stampTex = 0;
        }
        if (stampTex == 0) return drawPip(p, src, dst, vw, vh, 0) ? dst : src;
        if (p.look != null && lookReady(p.look)) {   // the film's place for it too: on the bent picture
            int looked = lookedPicture.draw(lookTable, p.look, stampTex, false, vw, vh, p.keyColor, p.keyParams);
            if (looked != 0) return drawPip(p.meshCompositePip().afterLook(), src, dst, vw, vh, looked) ? dst : src;
        }
        return drawPip(p.meshCompositePip(), src, dst, vw, vh, stampTex) ? dst : src;
    }

    private boolean drawAuthoredMesh(AuthoredMeshSource authored,
            com.fadcam.ui.faditor.sprite.SpriteOverlayView.MotionCell cell, PreviewMotionClock.Frame frame,
            int src, int dst, int width, int height) {
        var shutter = authored.shutter();
        if (shutter == null || frame.periodUs() <= 0L) return false;
        try {
            var taps = shutter.planHeldCell(cell.window(), frame.editorTimeUs(), frame.periodUs(),
                    AuthoredSpriteMeshExposure.RENDER_TAPS, authored.pieceStartUs(), authored.pieceEndUs());
            if (taps == null) return false;
            if (authoredMeshExposure == null) authoredMeshExposure = new MeshExposureGl(meshStamp);
            return authoredMeshExposure.compositeSprite(targets[dst][1], targets[src][0], width, height,
                    cell.window().cell(), cell.aspect(), cell.bitmap(), taps);
        } catch (Exception error) {
            if (!loggedMeshExposureFailure) {
                FLog.w(TAG, "authored mesh shutter failed; drawing the ordinary mesh", error);
                loggedMeshExposureFailure = true;
            }
            return false;
        }
    }

    private void releaseAuthoredMeshExposure() {
        if (authoredMeshExposure != null) {
            try { authoredMeshExposure.release(); } catch (Exception ignored) { }
            authoredMeshExposure = null;
        }
        loggedMeshExposureFailure = false;
    }

    /**
     * The GL texture holding {@code p}'s still frame, uploading only when the bitmap changed.
     * Keyed by clip id so an unchanged still is uploaded once per decode, not once per frame;
     * a texture outlives a re-decode so the PiP keeps showing its last frame instead of blinking.
     */
    private int stillTextureFor(@NonNull Pip p) {
        stillKeysInFrame.add(p.clipId);
        android.graphics.Bitmap b = p.still;
        Integer have = stillTexIds.get(p.clipId);
        if (b == null || b.isRecycled()) return have == null ? 0 : have;
        if (have != null && stillUploaded.get(p.clipId) == b) return have;
        int id = have == null ? newStillTexture() : have;
        try {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id);
            android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
            FLog.d("FxMultiPip", "still upload OK " + p.clipId + " tex=" + id
                    + " " + b.getWidth() + "x" + b.getHeight());
        } catch (RuntimeException e) {
            // A bitmap the stills cache recycled underneath us must not take the preview down;
            // keep whatever frame this clip last uploaded. (A native mid-upload crash is avoided
            // by the stillTrash deferral — see OverlayVideoPreviewView.recycleStill.)
            FLog.w(TAG, "still upload failed for " + p.clipId, e);
            return have == null ? 0 : have;
        }
        stillTexIds.put(p.clipId, id);
        stillUploaded.put(p.clipId, b);
        return id;
    }

    /** A plain 2D texture with the clamped, linear sampling the still frames want. */
    private int newStillTexture() {
        int[] ids = new int[1];
        GLES20.glGenTextures(1, ids, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return ids[0];
    }

    /**
     * Free still textures no visible PiP referenced this frame — bounded memory, and a clip
     * that comes back simply re-uploads from its (still cached) bitmap.
     */
    private void evictUnusedStills() {
        java.util.Iterator<java.util.Map.Entry<String, Integer>> it =
                stillTexIds.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<String, Integer> e = it.next();
            if (stillKeysInFrame.contains(e.getKey())) continue;
            try { GLES20.glDeleteTextures(1, new int[]{e.getValue()}, 0); }
            catch (Exception ignored) { }
            it.remove();
            stillUploaded.remove(e.getKey());
        }
    }

    private int matteTextureFor(@NonNull Pip p) {
        if (!p.matteOn || p.matteClipId == null) return 0;
        String key = p.clipId + "#matte#" + p.matteClipId;
        matteKeysInFrame.add(key);
        android.graphics.Bitmap b = p.matteStill;
        Integer have = matteTexIds.get(key);
        if (b == null || b.isRecycled()) return have == null ? 0 : have;
        if (have != null && matteUploaded.get(key) == b) return have;
        int id = have == null ? newStillTexture() : have;
        try {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id);
            android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
            FLog.d("FxMatte", "matte upload OK " + key + " tex=" + id + " " + b.getWidth() + "x" + b.getHeight());
        } catch (RuntimeException e) {
            FLog.w(TAG, "matte upload failed for " + key, e);
            return have == null ? 0 : have;
        }
        matteTexIds.put(key, id);
        matteUploaded.put(key, b);
        return id;
    }

    private void evictUnusedMattes() {
        java.util.Iterator<java.util.Map.Entry<String, Integer>> it =
                matteTexIds.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<String, Integer> e = it.next();
            if (matteKeysInFrame.contains(e.getKey())) continue;
            try { GLES20.glDeleteTextures(1, new int[]{e.getValue()}, 0); }
            catch (Exception ignored) { }
            it.remove();
            matteUploaded.remove(e.getKey());
        }
    }

    /**
     * Run ONE layer's compiled steps over the frame at {@code from}; returns the slot holding
     * the result.
     *
     * <p><b>Three targets, and the reason is the composite.</b> The last render of each layer
     * reads its own INPUT through {@code uBaseSampler} at the same time as the previous pass's
     * output through {@code uTexSampler}, so the layer's base must survive until that layer is
     * finished. One slot holds the base and the other two ping-pong; when the layer completes,
     * its output becomes the next rung's base and the old base is free again.</p>
     *
     * <p>The interleaved composite walk calls this once per adjustment-layer rung, so a layer
     * sitting between two PiPs grades only the frame beneath it — the export's ordering.</p>
     */
    private int drawOneLayer(@NonNull Layer layer, @NonNull LayerSteps ls, int layerIndex,
                             int vw, int vh, int from) {
        List<Step> steps = ls.steps;
        if (steps.isEmpty()) return from;
        int base = from;
        int src = from;
        // The texture the next pass reads: a slot's, or an Echo Trails history picture.
        int srcTex = targets[from][0];
        int dst = -1;
        long ms = Math.round(layer.timeSec * 1000.0);
        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            // Echo Trails draws into its own history picture and reads last frame's, exactly as
            // the export does (FxHistory); the planner never makes it the last pass.
            FxHistory.Target hist = step.passIndex < layer.plan.passes.size()
                    && layer.plan.passes.get(step.passIndex).feedback && i < steps.size() - 1
                    ? history.begin(layerIndex + ":" + i, vw, vh, ms) : null;
            boolean settle = hist != null && settlingTrails && hist.jumped();
            if (hist != null && !settle) {
                if (previewPlaying) history.played(hist); else if (hist.jumped()) settleTrailsSoon();
            }
            if (settle) history.settle(hist, 0);
            // Any slot that is neither the layer's base nor the current source is free.
            dst = freeTargetOther(base, src);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,
                    hist != null ? hist.writeFbo() : targets[dst][1]);
            GLES20.glViewport(0, 0, vw, vh);
            GLES20.glUseProgram(step.program);
            bindQuad(step.program);

            setSampler(step.program, "uTexSampler", srcTex, 0, false);
            if (hist != null) {
                setSampler(step.program, FxCompiler.U_PREV, hist.prevTex(), 2, false);
                setF(step.program, FxCompiler.U_PREV_VALID, hist.prevValid());
                setF(step.program, FxCompiler.U_DT, hist.dt());
            }
            // The layer's own INPUT, on unit 1 so it cannot collide with the pass input.
            setSampler(step.program, "uBaseSampler", targets[base][0], 1, false);
            setF2(step.program, "uTexel", texelScale / vw, texelScale / vh);   // one SOURCE pixel (STU-7j)
            setF(step.program, "uAspect", (float) vw / (float) vh);
            setF(step.program, "uTime", layer.timeSec);
            setF2(step.program, "uDir", step.dirX, step.dirY);
            for (FxUniforms.Value v : layer.uniforms.get(step.passIndex)) {
                setFn(step.program, v.name, v.data, v.components());
            }
            setF(step.program, "uLayerOpacity", layer.opacity);
            setF(step.program, "uMaskCount", layer.hasMask ? 1f : 0f);
            // EVERY packed shape, not shape 0. See Layer.maskShapes. ls.shapes is what actually
            // compiled — the single-shape retry can be below the layer's own count.
            int shapes = Math.min(layer.maskShapes, Math.max(1, ls.shapes));
            setF4v(step.program, "uMaskGeo", layer.maskGeo4, shapes);
            setF2v(step.program, "uMaskRot", layer.maskRot2, shapes);
            setF1v(step.program, "uMaskCorner", layer.maskCorner, shapes);
            setF1v(step.program, "uMaskFeather", layer.maskFeather, shapes);
            setF1v(step.program, "uMaskOp", layer.maskOpCodes, shapes);
            setF(step.program, "uMaskInvert", layer.invertMask ? 1f : 0f);
            setFn(step.program, "uKeyColor", layer.keyColor, 3);
            setFn(step.program, "uKeyParams", layer.keyParams, 4);
            setF(step.program, "uBlendMode", layer.blendMode);

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            for (int n = 1; settle && n < FxHistory.SETTLE; n++) {
                history.end(hist, ms);
                history.settle(hist, n);
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, hist.writeFbo());
                setSampler(step.program, FxCompiler.U_PREV, hist.prevTex(), 2, false);
                setF(step.program, FxCompiler.U_PREV_VALID, hist.prevValid());
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            }
            if (hist != null) {
                srcTex = hist.writeTex();
                history.end(hist, ms);
            } else {
                src = dst;
                srcTex = targets[dst][0];
            }
        }
        return dst >= 0 ? dst : base;
    }

    /** The one slot that is neither {@code a} nor {@code b}. */
    private static int freeTargetOther(int a, int b) {
        for (int i = 0; i < 3; i++) {
            if (i != a && i != b) return i;
        }
        return 0;
    }

    /**
     * Blit the finished video-resolution frame into the view, letterboxed to preserve aspect —
     * matching the {@code PlayerView} {@code resize_mode="fit"} this view stands in front of, so
     * routing the decoder here does not move the picture on screen.
     */
    private void drawPresent(int tex) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        int vw = videoW > 0 ? videoW : surfaceW;
        int vh = videoH > 0 ? videoH : surfaceH;
        if (vw <= 0 || vh <= 0 || surfaceW <= 0 || surfaceH <= 0) return;
        float scale = Math.min((float) surfaceW / vw, (float) surfaceH / vh);
        int w = Math.max(1, Math.round(vw * scale));
        int h = Math.max(1, Math.round(vh * scale));
        GLES20.glViewport((surfaceW - w) / 2, (surfaceH - h) / 2, w, h);
        GLES20.glUseProgram(presentProgram);
        bindQuad(presentProgram);
        setSampler(presentProgram, "uTexSampler", tex, 0, true);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    // ── Program management ───────────────────────────────────────────────────────────────────

    /**
     * Compile one program per RENDER for the live layer set, reusing them while the stack's
     * source is unchanged.
     *
     * <p>The structure is the export's: a pass declaring two renders (a separable kernel) gets
     * two steps sharing one program with {@code uDir} flipped, horizontal then vertical, which is
     * the order the kernel weights assume. Only the very last render of a layer composites.</p>
     *
     * @return false when nothing is compiled and the frame should pass through ungraded.
     */
    private boolean ensurePrograms(@NonNull List<Layer> live) {
        StringBuilder key = new StringBuilder();
        // The shape count SIZES THE SOURCE (FxGlSource.fragment), so it belongs in the key:
        // without it, adding a second mask shape would keep the one-slot program and the extra
        // shape would never be uploaded.
        for (Layer l : live) key.append(l.sourceKey).append('m').append(l.maskShapes).append('#');
        String want = key.toString();
        if (want.equals(compiledKey) && !compiled.isEmpty()) return true;
        // A stack that already failed to compile is not retried every frame — but a DIFFERENT
        // stack is. Latching on the key rather than on a boolean is what lets the user delete
        // the offending card and get their preview back, instead of having to reopen the editor.
        if (want.equals(failedKey)) return false;

        try {
            try {
                buildLayerPrograms(live, /* singleShape= */ false);
            } catch (RuntimeException first) {
                // A many-shape mask is the one thing here that can outgrow a GPU's fragment
                // uniform budget, and previewing UNGRADED would be worse than the shape-0-only
                // preview this replaced. Retry at one shape before giving up; drawOneLayer
                // uploads whatever count actually compiled, so arrays and shader agree. A stack
                // with no multi-shape mask cannot be over budget FOR THIS REASON, so it rethrows
                // rather than compiling the same source twice.
                boolean multi = false;
                for (Layer l : live) if (l.maskShapes > 1) multi = true;
                if (!multi) throw first;
                FLog.w(TAG, "FX shader compile failed at the full mask shape count;"
                        + " previewing the first shape only", first);
                buildLayerPrograms(live, /* singleShape= */ true);
            }
        } catch (Exception e) {
            FLog.w(TAG, "FX shader compile failed; previewing ungraded"
                    + " (max fragment uniform vectors on this device: "
                    + maxFragmentUniformVectors() + ")", e);
            releasePrograms();
            failedKey = want;
            // Told, not just logged. The latch above means this fires once per failing stack, so
            // the user gets one message rather than one per frame, and a different stack reports
            // again — which is what makes deleting the offending card feel like it worked.
            final SurfaceListener l = surfaceListener;
            if (l != null) {
                // Deliberately does NOT claim the cause. A link failure is the LIKELY reason (the
                // uniform ceiling), but this catch also covers a genuine shader bug, and telling
                // the user their phone is too weak when the app miscompiled would be worse than
                // saying nothing. The limit is included because it is the number a bug report
                // needs; the log carries the exception.
                final String reason = getContext().getString(R.string.studio_fx_shader_unavailable,
                        maxFragmentUniformVectors());
                post(() -> l.onFxShaderUnavailable(reason));
            }
            return false;
        }
        compiledKey = want;
        return true;
    }

    /**
     * Compile one program per RENDER for every layer in {@code live}, replacing whatever is
     * compiled now. {@code singleShape} clamps every layer's mask arrays to one slot — the
     * uniform-budget retry {@link #ensurePrograms} falls back to.
     *
     * <p>Throws on the first failure, having released what it had already built: a half-compiled
     * set would draw some layers and silently drop others.</p>
     */
    private void buildLayerPrograms(@NonNull List<Layer> live, boolean singleShape) {
        releasePrograms();
        try {
            for (Layer l : live) {
                LayerSteps ls = new LayerSteps();
                ls.shapes = singleShape ? 1 : l.maskShapes;
                for (int i = 0; i < l.plan.passes.size(); i++) {
                    FxCompiler.Pass pa = l.plan.passes.get(i);
                    boolean lastPass = i == l.plan.passes.size() - 1;
                    int renders = Math.max(1, pa.repeats);
                    for (int r = 0; r < renders; r++) {
                        boolean lastRender = lastPass && r == renders - 1;
                        int prog = buildProgram(FxGlSource.VERTEX_SHADER,
                                FxGlSource.fragment(pa, FxGlSource.KERNEL_HALF, lastRender,
                                        ls.shapes));
                        float dx = (renders > 1 && r == 1) ? 0f : 1f;
                        float dy = (renders > 1 && r == 1) ? 1f : 0f;
                        ls.steps.add(new Step(prog, i, dx, dy, lastRender));
                    }
                }
                compiled.add(ls);
            }
        } catch (RuntimeException e) {
            releasePrograms();
            throw e;
        }
    }

    private void releasePrograms() {
        for (LayerSteps ls : compiled) {
            for (Step s : ls.steps) {
                try { GLES20.glDeleteProgram(s.program); } catch (Exception ignored) { }
            }
        }
        compiled.clear();
        compiledKey = null;
    }

    /** (Re)allocate the three video-sized ping-pong targets when the video size changes. */
    private void ensureTargets(int w, int h) {
        if (targets[0] != null && targetW == w && targetH == h) return;
        releaseTargets();
        for (int i = 0; i < 3; i++) {
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            // CLAMP matters: the compiler's fxClamp keeps sampling in range, but a blur reading
            // past the edge on a REPEAT texture would wrap the opposite side of the picture in.
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            int[] f = new int[1];
            GLES20.glGenFramebuffers(1, f, 0);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0]);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D, t[0], 0);
            int status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                FLog.w(TAG, "FX target FBO incomplete: " + status);
                releaseTargets();
                return;
            }
            targets[i] = new int[]{t[0], f[0]};
        }
        targetW = w;
        targetH = h;
    }

    private void releaseTargets() {
        // Echo Trails' pictures are frame-sized too: a new size, or the end, frees them.
        history.release();
        for (int i = 0; i < 3; i++) {
            if (targets[i] == null) continue;
            try {
                GLES20.glDeleteTextures(1, new int[]{targets[i][0]}, 0);
                GLES20.glDeleteFramebuffers(1, new int[]{targets[i][1]}, 0);
            } catch (Exception ignored) { }
            targets[i] = null;
        }
        targetW = targetH = 0;
    }

    // ── Small GL helpers ─────────────────────────────────────────────────────────────────────

    /**
     * Bind the full-frame quad to {@code aFramePosition}.
     *
     * <p>Not optional and not obvious: without an attribute bound, the draw produces nothing at
     * all — the export path's equivalent omission threw "call setBuffer before bind" on the very
     * first frame.</p>
     */
    private void bindQuad(int program) {
        int loc = GLES20.glGetAttribLocation(program, "aFramePosition");
        if (loc < 0) return;
        quadBuf.position(0);
        GLES20.glVertexAttribPointer(loc, 4, GLES20.GL_FLOAT, false, 0, quadBuf);
        GLES20.glEnableVertexAttribArray(loc);
    }

    /**
     * Bind a sampler, tolerating one the driver stripped.
     *
     * <p>{@code glGetUniformLocation} returns -1 for a uniform no code path reads, and every
     * {@code glUniform*} on -1 is a defined no-op — so unlike the export path, a pass that does
     * not read {@code uBaseSampler} needs no special case. {@code required} exists only so the
     * presentation blit, which genuinely cannot work without its sampler, says so once.</p>
     */
    private void setSampler(int program, @NonNull String name, int tex, int unit,
                            boolean required) {
        int loc = GLES20.glGetUniformLocation(program, name);
        if (loc < 0) {
            if (required) noteMissing(name);
            return;
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glUniform1i(loc, unit);
    }

    /** Cached: one GL query, on the GL thread, the first time anything asks. -1 until then. */
    private int maxFragUniformVecs = -1;

    /**
     * {@code GL_MAX_FRAGMENT_UNIFORM_VECTORS} for this device — the ceiling a shader's uniforms
     * have to fit under, and the one number that explains a link failure.
     *
     * <p>ES 2.0 GUARANTEES only 16. A gradient card declares around 35, which the Note 9 links
     * without complaint; a weaker driver need not. Reading the real figure means a failure report
     * says which side of that line the device actually falls on instead of leaving it a guess.</p>
     */
    private int maxFragmentUniformVectors() {
        if (maxFragUniformVecs < 0) {
            int[] v = new int[1];
            try {
                GLES20.glGetIntegerv(GLES20.GL_MAX_FRAGMENT_UNIFORM_VECTORS, v, 0);
            } catch (RuntimeException ignored) { }
            // 0 means the query failed or there is no context — report the guaranteed floor
            // rather than a zero that reads as "this device supports no uniforms at all".
            maxFragUniformVecs = v[0] > 0 ? v[0] : 16;
        }
        return maxFragUniformVecs;
    }

    private void setF(int program, @NonNull String name, float v) {
        int loc = GLES20.glGetUniformLocation(program, name);
        if (loc >= 0) GLES20.glUniform1f(loc, v);
    }

    private void setF2(int program, @NonNull String name, float a, float b) {
        int loc = GLES20.glGetUniformLocation(program, name);
        if (loc >= 0) GLES20.glUniform2f(loc, a, b);
    }

    private void setF4(int program, @NonNull String name, float a, float b, float c, float d) {
        int loc = GLES20.glGetUniformLocation(program, name);
        if (loc >= 0) GLES20.glUniform4f(loc, a, b, c, d);
    }

    private void setFn(int program, @NonNull String name, @NonNull float[] v, int components) {
        int loc = GLES20.glGetUniformLocation(program, name);
        if (loc < 0) return;
        switch (components) {
            case 2: GLES20.glUniform2f(loc, v[0], v[1]); break;
            case 3: GLES20.glUniform3f(loc, v[0], v[1], v[2]); break;
            case 4: GLES20.glUniform4f(loc, v[0], v[1], v[2], v[3]); break;
            default: GLES20.glUniform1f(loc, v[0]);
        }
    }

    /** Array uniform setters — {@link #setFn} only ever handled a single element. */
    private void setF1v(int program, @NonNull String name, @NonNull float[] v, int count) {
        int loc = GLES20.glGetUniformLocation(program, name);
        if (loc >= 0) GLES20.glUniform1fv(loc, Math.max(1, count), v, 0);
    }

    private void setF2v(int program, @NonNull String name, @NonNull float[] v, int count) {
        int loc = GLES20.glGetUniformLocation(program, name);
        if (loc >= 0) GLES20.glUniform2fv(loc, Math.max(1, count), v, 0);
    }

    private void setF4v(int program, @NonNull String name, @NonNull float[] v, int count) {
        int loc = GLES20.glGetUniformLocation(program, name);
        if (loc >= 0) GLES20.glUniform4fv(loc, Math.max(1, count), v, 0);
    }

    private static final java.util.Set<String> MISSING =
            java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private static void noteMissing(@NonNull String name) {
        if (MISSING.add(name)) FLog.w(TAG, "required uniform absent from program: " + name);
    }

    private int buildProgram(@NonNull String vertex, @NonNull String fragment) {
        int vs = compileShader(GLES20.GL_VERTEX_SHADER, vertex);
        int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragment);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, vs);
        GLES20.glAttachShader(p, fs);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetProgramInfoLog(p);
            GLES20.glDeleteProgram(p);
            throw new RuntimeException("FX program link failed: " + log);
        }
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        return p;
    }

    private int compileShader(int type, @NonNull String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetShaderInfoLog(s);
            GLES20.glDeleteShader(s);
            // Named loudly with the source: a silent compile failure looks exactly like "the
            // effect does nothing", which is the bug this whole tier exists to make impossible.
            throw new RuntimeException("FX shader compile failed: " + log + "\n--- source ---\n"
                    + src);
        }
        return s;
    }

    /**
     * Tear down on the GL thread, then let the caller join. Ordering matters: the player must be
     * told the surface is gone BEFORE it is released, or media3 writes into a dead Surface.
     */
    private void releaseGl() {
        Handler h = glHandler;
        HandlerThread t = glThread;
        glHandler = null;
        glThread = null;
        // SYNCHRONOUS, and we are already on the main thread. Posting it meant the callback
        // could not run until onSurfaceTextureDestroyed's join(500) returned -- by which time
        // the GL thread had already released the Surface. The comment promised the opposite
        // ordering to what the code did.
        SurfaceListener sl = surfaceListener;
        if (sl != null) sl.onFxInputSurfaceLost();
        if (h != null) {
            h.post(() -> {
                releasePrograms();
                releaseFastFootage();
                fastFootageFailed = false;
                releaseHighFootage();
                highFootageFailed = false;
                for (var shutter : stillShutters.values()) {
                    try { shutter.release(); } catch (Exception ignored) { }
                }
                stillShutters.clear();
                releaseMotionPipTarget();
                failedStillShutters.clear();
                loggedStillShutters.clear();
                releaseTargets();
                // The cached PiP programs and uploaded still textures belong to this context —
                // free them while it is still current. Retired still bitmaps are recycled here
                // too: it is the GL thread, the only thread that ever touches their pixels.
                for (Integer prog : pipPrograms.values()) {
                    try { GLES20.glDeleteProgram(prog); } catch (Exception ignored) { }
                }
                pipPrograms.clear();
                shapesCompiled.clear();
                for (Integer id : stillTexIds.values()) {
                    try { GLES20.glDeleteTextures(1, new int[]{id}, 0); }
                    catch (Exception ignored) { }
                }
                stillTexIds.clear();
                stillUploaded.clear();
                for (Integer id : matteTexIds.values()) {
                    try { GLES20.glDeleteTextures(1, new int[]{id}, 0); }
                    catch (Exception ignored) { }
                }
                matteTexIds.clear();
                matteUploaded.clear();
                matteKeysInFrame.clear();
                if (baseStillTexId != 0) {
                    try { GLES20.glDeleteTextures(1, new int[]{baseStillTexId}, 0); }
                    catch (Exception ignored) { }
                    baseStillTexId = 0;
                }
                baseStillUploaded = null;
                if (belowBlendTexId != 0) {
                    try { GLES20.glDeleteTextures(1, new int[]{belowBlendTexId}, 0); }
                    catch (Exception ignored) { }
                    belowBlendTexId = 0;
                }
                belowBlendUploaded = null;
                if (dissolveTexId != 0) {
                    try { GLES20.glDeleteTextures(1, new int[]{dissolveTexId}, 0); }
                    catch (Exception ignored) { }
                    dissolveTexId = 0;
                }
                dissolveUploaded = null;
                if (dissolveStage != null) dissolveStage.release();
                if (lookTable != null) lookTable.release();
                lookTable = null;
                lookedPicture.release();
                for (java.util.Map.Entry<String, Integer> e : overlayTexIds.entrySet()) {
                    try { GLES20.glDeleteTextures(1, new int[]{e.getValue()}, 0); } catch (Exception ignored) {}
                }
                overlayTexIds.clear();
                overlayUploaded.clear();
                overlayKeysInFrame.clear();
                // SPEC E mesh stamp owns GL objects in this context — free them while current.
                try { meshStamp.release(); } catch (Exception ignored) { }
                liveMeshCopy.release();
                releaseAuthoredMeshExposure();
                releaseAvatarShutter();
                releaseAvatarBaseStage();
                for (android.graphics.Bitmap b; (b = stillTrash.poll()) != null; ) b.recycle();
                if (inputSurface != null) { inputSurface.release(); inputSurface = null; }
                if (inputTexture != null) { inputTexture.release(); inputTexture = null; }
                int built = livePipInputs;
                livePipInputs = 0;
                for (int i = 0; i < built; i++) {
                    Surface ps = pipSurfaces[i];
                    pipSurfaces[i] = null;
                    if (ps != null) ps.release();
                    if (pipTextures[i] != null) { pipTextures[i].release(); pipTextures[i] = null; }
                    pipHasFrame[i] = false;
                }
                if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE,
                            EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                    if (eglSurface != EGL14.EGL_NO_SURFACE) {
                        EGL14.eglDestroySurface(eglDisplay, eglSurface);
                    }
                    if (eglContext != EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglDestroyContext(eglDisplay, eglContext);
                    }
                    EGL14.eglTerminate(eglDisplay);
                }
                eglSurface = EGL14.EGL_NO_SURFACE;
                eglContext = EGL14.EGL_NO_CONTEXT;
                eglDisplay = EGL14.EGL_NO_DISPLAY;
                if (t != null) t.quitSafely();
            });
        } else if (t != null) {
            t.quitSafely();
        }
    }

    @NonNull
    private static FloatBuffer toBuffer(@NonNull float[] data) {
        FloatBuffer b = ByteBuffer.allocateDirect(data.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(data);
        b.position(0);
        return b;
    }
}
