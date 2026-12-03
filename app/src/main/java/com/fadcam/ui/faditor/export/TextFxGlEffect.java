package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.BitmapOverlay;
import androidx.media3.effect.GlEffect;

import cc.joycreator.textlab.ExportTitleTexture;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.fx.FxCompiler;
import com.fadcam.ui.faditor.fx.FxInstance;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.fx.FxUniforms;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.overlay.TextOverlayRenderer;

/**
 * Renders ONE text overlay that carries its own effects (SPEC_ADJUSTMENT_LAYERS_FX M7).
 *
 * <p><b>Why text needed its own effect at all.</b> A PiP already reaches the screen through a GL
 * shader ({@code BlendModeGlEffect}), so M7 spliced the compiled FX straight into it. Text
 * reaches the screen through {@code CompositeExportOverlay} — a {@code BitmapOverlay} drawn on a
 * Canvas — and there is no shader there to splice into. This class gives a text overlay the same
 * GL path a PiP has: rasterise it, upload it, run its FX on those pixels, composite the result.</p>
 *
 * <p><b>It reuses the rasteriser, not a copy of it.</b> {@link TextOverlayRenderer#render} is the
 * same call {@code CompositeExportOverlay} makes, producing a full-frame bitmap with the text
 * already positioned — the exact role {@code PipFrameOverlay} plays for a PiP. So the glyphs,
 * decorations and placement are identical whichever path a given overlay takes.</p>
 *
 * <p><b>Only overlays that actually HAVE effects come here.</b> Everything else stays on the
 * Canvas path untouched, which is what makes this inert for every existing project.</p>
 *
 * <p><b>Z-ORDER CAVEAT, stated rather than discovered.</b> This runs inside the video effect
 * chain, so a text overlay with effects composites BEFORE the Canvas overlay pass — meaning
 * beneath any other text, sprite or caption. For the ordinary case (one styled title) that is
 * invisible; for a project that deliberately stacks text over text it is a real difference, and
 * the fix is to move the whole overlay pass into GL rather than to special-case it here.</p>
 */
public final class TextFxGlEffect implements GlEffect {

    @NonNull private final Context context;
    @NonNull private final TextOverlayItem overlay;
    private final long editorTimeOffsetMs;

    public TextFxGlEffect(@NonNull Context context, @NonNull TextOverlayItem overlay,
                          long editorTimeOffsetMs) {
        this.context = context.getApplicationContext();
        this.overlay = overlay;
        this.editorTimeOffsetMs = editorTimeOffsetMs;
    }

    @NonNull
    @Override
    public BaseGlShaderProgram toGlShaderProgram(@NonNull Context ignored, boolean useHdr)
            throws VideoFrameProcessingException {
        if (useHdr) {
            throw new VideoFrameProcessingException("HDR text effects are not supported");
        }
        return new Program(context, overlay, editorTimeOffsetMs);
    }

    /** The text raster, as a texture. {@link BitmapOverlay} owns the upload and the cache. */
    private static final class TextFrame extends BitmapOverlay {
        @NonNull private final TextOverlayItem item;
        private final long editorTimeOffsetMs;
        private int outW = 1, outH = 1;
        /** Scratch for the corner pin. Allocated once; getBitmap runs every exported frame. */
        @Nullable private android.graphics.Matrix textFxPinMatrix;
        /** The two reusable pictures and the fixed empty one (code review 11-11, E17). */
        private final OverlayFramePair frames = new OverlayFramePair();

        @NonNull private final Context context;
        private final com.fadcam.ui.faditor.sprite.SpriteMeshDraw meshDraw = new com.fadcam.ui.faditor.sprite.SpriteMeshDraw();
        private final android.graphics.Paint lookPaint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);

        TextFrame(@NonNull Context context, @NonNull TextOverlayItem item, long editorTimeOffsetMs) {
            this.context = context;
            this.item = item;
            this.editorTimeOffsetMs = editorTimeOffsetMs;
        }

        @Override
        public void configure(@NonNull Size videoSize) {
            outW = Math.max(1, videoSize.getWidth());
            outH = Math.max(1, videoSize.getHeight());
        }

        @NonNull
        @Override
        public Bitmap getBitmap(long presentationTimeUs) {
            long timelineMs = (presentationTimeUs / 1000L) + editorTimeOffsetMs;
            if (textFxPinMatrix == null) textFxPinMatrix = new android.graphics.Matrix();
            // The ONE drawing the preview's GL composite uses too (TextFxRaster, STU-C6), into one of two reusable
            // pictures, never the one handed over last (code review 11-11, E17; OverlayFramePair).
            if (!TextFxRaster.draw(context, item, timelineMs, outW, outH,
                    () -> frames.begin(outW, outH), textFxPinMatrix, lookPaint, meshDraw)) {
                return frames.empty(outW, outH);
            }
            // A DIFFERENT instance from last frame: BitmapOverlay caches the GL texture on
            // bitmap IDENTITY, so returning the same scratch would freeze frame one forever.
            return frames.finish();
        }

        @Override
        public void release() throws VideoFrameProcessingException {
            super.release();
            frames.release();
        }
    }

    private static final class Program extends BaseGlShaderProgram {

        private static final String VERTEX_SHADER =
                "#version 100\n"
                + "attribute vec4 aFramePosition;\n"
                + "varying vec2 vTexSamplingCoord;\n"
                + "void main() {\n"
                + "  gl_Position = aFramePosition;\n"
                + "  vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;\n"
                + "}\n";

        /** Composite the FX'd text over the frame. Straight SRC_OVER — text carries no blend. */
        private static final String BASE_FRAGMENT =
                "#version 100\n"
                + "precision mediump float;\n"
                + "varying vec2 vTexSamplingCoord;\n"
                + "uniform sampler2D uVideoTexSampler0;\n"
                + "uniform sampler2D uTextTexSampler0;\n"
                + "void main() {\n"
                + "  vec4 base = texture2D(uVideoTexSampler0, vTexSamplingCoord);\n"
                // V-FLIPPED, for the reason BlendModeGlEffect documents at length: overlay UVs
                // are Y-up, and sampling unflipped composites every overlay upside-down.
                + "  vec2 ovc = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);\n"
                + "  vec4 src = texture2D(uTextTexSampler0, ovc);\n"
                + "  vec3 sc = src.rgb / max(src.a, 0.001);\n"
                + "  float a = src.a;\n"
                + "  gl_FragColor = vec4(mix(base.rgb, clamp(sc, 0.0, 1.0), a), base.a);\n"
                + "}\n";

        @NonNull private final TextOverlayItem item;
        @NonNull private final TextFrame frame;
        @NonNull private final Context app;
        @Nullable private ExportTitleTexture gpuTitle;
        @Nullable private GlProgram textureProgram;
        private boolean triedTexture;
        private int width, height;
        private final Matrix placement = new Matrix(), pin = new Matrix(), inverse = new Matrix();
        private final float[] coefficients = new float[9], row = new float[3];
        private final long editorTimeOffsetMs;
        @Nullable private GlProgram program;
        private boolean degraded;

        Program(@NonNull Context context, @NonNull TextOverlayItem item, long editorTimeOffsetMs)
                throws VideoFrameProcessingException {
            super(/* useHighPrecisionColorComponents= */ false, /* texturePoolCapacity= */ 1);
            this.item = item;
            this.app = context;
            this.frame = new TextFrame(context, item, editorTimeOffsetMs);
            this.editorTimeOffsetMs = editorTimeOffsetMs;
            try {
                this.program = new GlProgram(VERTEX_SHADER, fragmentFor(item));
                this.program.setBufferAttribute("aFramePosition",
                        GlUtil.getNormalizedCoordinateBounds(), 4);
            } catch (Exception e) {
                // A lost text effect beats a lost export — the same call the adjustment layer
                // makes, and for the same reason.
                FLog.w("TextFx", "shader failed, text will render unstyled: " + e);
                degraded = true;
            }
        }

        /**
         * Splice this overlay's FX into the composite, exactly as {@code BlendModeGlEffect} does
         * for a PiP — the compiler's declarations ahead of {@code main}, its per-card functions
         * folded onto the text's own colour.
         */
        @NonNull
        private static String fragmentFor(@NonNull TextOverlayItem item) {
            FxStack stack = item.getFx();
            if (stack == null || stack.active().isEmpty()) return BASE_FRAGMENT;
            FxCompiler.Plan plan = FxCompiler.plan(stack);
            FxCompiler.Pass fused = null;
            for (FxCompiler.Pass p : plan.passes) {
                if (!p.sampler) { fused = p; break; }
            }
            if (fused == null) return BASE_FRAGMENT;
            String emitted = FxCompiler.emitGlsl(fused, 8);
            int mainAt = emitted.indexOf("void main()");
            if (mainAt < 0) return BASE_FRAGMENT;
            String decls = emitted.substring(0, mainAt)
                    .replace("uniform sampler2D uTexSampler;\n", "")
                    .replace("varying vec2 vFxUv;\n", "")
                    .replace("precision mediump float;\n", "")
                    .replace("precision highp float;\n", "");
            StringBuilder fold = new StringBuilder();
            for (FxInstance card : fused.cards) {
                fold.append("  fxc = fxBlendOver(fxc, fx").append(card.slot)
                        .append("(ovc, fxc), ")
                        .append(FxCompiler.foldOpacityName(card)).append(", ")
                        .append(FxCompiler.foldBlendName(card)).append(");\n");
            }
            return BASE_FRAGMENT
                    .replace("varying vec2 vTexSamplingCoord;\n",
                            "varying vec2 vTexSamplingCoord;\n" + decls)
                    .replace("  gl_FragColor = vec4(mix(base.rgb",
                            "  vec4 fxc = vec4(sc, 1.0);\n" + fold + "  sc = fxc.rgb;\n"
                                    + "  gl_FragColor = vec4(mix(base.rgb");
        }

        private static final String TEXTURE_SAMPLE =
                "  highp vec3 point = vec3(ovc, 1.0);\n"
                + "  highp vec3 h = vec3(dot(uTitleX, point), dot(uTitleY, point), dot(uTitleW, point));\n"
                + "  highp vec2 uv = h.xy / max(h.z, 0.0000001);\n"
                + "  vec4 src = vec4(0.0);\n"
                + "  if (h.z > 0.0 && all(greaterThanEqual(uv, vec2(0.0))) && all(lessThan(uv, vec2(1.0)))) {\n"
                + "    src = texture2D(uTextTexSampler0, vec2(uv.x, 1.0 - uv.y));\n"
                + "    src = floor(src * 255.0 + 0.5) / 255.0;\n"
                + "  }";

        /** The shader's FX coordinates stay in full-frame space on both paths. */
        private void openTexture() {
            triedTexture = true;
            try {
                String shader = fragmentFor(item)
                        .replace("void main() {", "uniform highp vec3 uTitleX, uTitleY, uTitleW;\nvoid main() {")
                        .replace("varying vec2 vTexSamplingCoord;", "varying highp vec2 vTexSamplingCoord;")
                        .replace("vec2 ovc = vec2(", "highp vec2 ovc = vec2(")
                        .replace("vec4 src = texture2D(uTextTexSampler0, ovc);", TEXTURE_SAMPLE);
                if (textureProgram == null) {
                    textureProgram = new GlProgram(VERTEX_SHADER.replace("varying vec2", "varying highp vec2"), shader);
                    textureProgram.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4);
                }
                gpuTitle = ExportTitleTexture.open(app);
                if (gpuTitle == null) {
                    textureProgram.delete();
                    textureProgram = null;
                }
            } catch (androidx.media3.common.util.GlUtil.GlException e) {
                FLog.w("TextFx", "Title texture shader unavailable; using bitmap export", e);
            }
        }

        private void bindPlacement(GlProgram program, long ms, float fontPx) {
            float cx = item.animatedCenterX(ms) * width, cy = item.animatedCenterY(ms) * height;
            float k = (float) (fontPx / gpuTitle.em());
            float w = gpuTitle.width() * k, h = gpuTitle.height() * k;
            float left = cx - w / 2f, top = cy - h / 2f;
            // Same pixel-space operations and order as Canvas in TextFrame.
            placement.setRotate(item.animatedRotation(ms), cx, cy);
            if (item.cornerPinMatrix(pin, ms, left, top, w, h)) placement.preConcat(pin);
            placement.preTranslate(left, top);
            placement.preScale(w, h);
            if (placement.invert(inverse)) {
                inverse.preScale(width, height);
                inverse.getValues(coefficients);
            } else {
                java.util.Arrays.fill(coefficients, 0f);
            }
            bindRow(program, "uTitleX", 0);
            bindRow(program, "uTitleY", 3);
            bindRow(program, "uTitleW", 6);
        }

        private void bindRow(GlProgram program, String name, int offset) {
            System.arraycopy(coefficients, offset, row, 0, 3);
            program.setFloatsUniform(name, row);
        }

        @Override
        public Size configure(int inputWidth, int inputHeight) {
            width = Math.max(1, inputWidth);
            height = Math.max(1, inputHeight);
            Size size = new Size(width, height);
            frame.configure(size);
            return size;
        }

        @Override
        public void drawFrame(int inputTexId, long presentationTimeUs)
                throws VideoFrameProcessingException {
            GlErrors.drain("pending when TextFxGlEffect began (left by an earlier step)");
            try {
                long timelineMs = (presentationTimeUs / 1000L) + editorTimeOffsetMs;
                GlProgram p = program;
                // Gate on visibility here, not in the chain: this effect is emitted once for the
                // whole clip and self-gates per frame, the way PipFrameOverlay.activeAt does.
                if (degraded || p == null || item.isHidden() || !item.isVisibleAt(timelineMs)) {
                    if (gpuTitle != null) {
                        gpuTitle.release();
                        gpuTitle = null;
                        triedTexture = false;
                    }
                    passthrough(inputTexId);
                    return;
                }
                // A bent title takes the picture route: only TextFxRaster bends it (the GPU texture is placed flat).
                if (item.hasTextLook() && !item.hasMesh() && !triedTexture) openTexture();
                int texture;
                if (gpuTitle != null) {
                    float fontPx = Math.max(1f, item.animatedSizeFraction(timelineMs) * height);
                    texture = gpuTitle.draw(item.getTextLook(), item.getText(), item.lookTime(timelineMs), fontPx);
                    p = textureProgram;
                    bindPlacement(p, timelineMs, fontPx);
                } else {
                    texture = frame.getTextureId(presentationTimeUs);
                }
                p.use();
                p.setSamplerTexIdUniform("uVideoTexSampler0", inputTexId, 0);
                p.setSamplerTexIdUniform("uTextTexSampler0", texture, 1);
                FxStack resolved = item.getFx() == null
                        ? null : item.getFx().resolveAt(timelineMs);
                if (resolved != null) {
                    FxCompiler.Plan plan = FxCompiler.plan(resolved);
                    for (FxCompiler.Pass pass : plan.passes) {
                        if (pass.sampler) continue;
                        for (FxUniforms.Value v : FxUniforms.forPass(pass)) {
                            try {
                                if (v.components() == 1) p.setFloatUniform(v.name, v.data[0]);
                                else p.setFloatsUniform(v.name, v.data);
                            } catch (RuntimeException ignored) {
                                // Stripped by the driver — guarded from the start here, because
                                // this exact thing cost an export cycle on the adjustment layer.
                            }
                        }
                        break;
                    }
                }
                p.bindAttributesAndUniforms();
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
                if (gpuTitle != null) gpuTitle.sampled();
                GlUtil.checkGlError();
            } catch (Exception e) {
                if (item.hasTextLook()) {
                    throw new VideoFrameProcessingException(e, presentationTimeUs);
                }
                if (!degraded) {
                    FLog.w("TextFx", "degrading to passthrough", e);
                    degraded = true;
                }
                passthrough(inputTexId);
            }
        }

        @Nullable private GlProgram passProgram;

        private static final String PASSTHROUGH_FRAGMENT =
                "#version 100\n"
                + "precision mediump float;\n"
                + "varying vec2 vTexSamplingCoord;\n"
                + "uniform sampler2D uVideoTexSampler0;\n"
                + "void main() {\n"
                + "  gl_FragColor = texture2D(uVideoTexSampler0, vTexSamplingCoord);\n"
                + "}\n";

        private void passthrough(int inputTexId) throws VideoFrameProcessingException {
            // A real draw, not a no-op: media3 has already bound this program's output
            // framebuffer, so writing nothing would leave whatever the texture last held.
            try {
                if (passProgram == null) {
                    passProgram = new GlProgram(VERTEX_SHADER, PASSTHROUGH_FRAGMENT);
                    passProgram.setBufferAttribute("aFramePosition",
                            GlUtil.getNormalizedCoordinateBounds(), 4);
                }
                passProgram.use();
                passProgram.setSamplerTexIdUniform("uVideoTexSampler0", inputTexId, 0);
                passProgram.bindAttributesAndUniforms();
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
                GlUtil.checkGlError();
            } catch (Exception e) {
                throw new VideoFrameProcessingException(e);
            }
        }

        @Override
        public void release() throws VideoFrameProcessingException {
            super.release();
            try {
                if (gpuTitle != null) gpuTitle.release();
                if (textureProgram != null) textureProgram.delete();
                if (program != null) program.delete();
                if (passProgram != null) passProgram.delete();
                frame.release();
            } catch (Exception e) {
                throw new VideoFrameProcessingException(e);
            }
        }
    }
}
