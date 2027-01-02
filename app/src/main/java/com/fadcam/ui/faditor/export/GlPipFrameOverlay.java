package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.compositor.MeshStampGl;
import com.fadcam.ui.faditor.compositor.OesFrameCopy;
import com.fadcam.ui.faditor.compositor.PipBend;
import com.fadcam.ui.faditor.compositor.RigidTextureShutterPass;
import com.fadcam.ui.faditor.compositor.RigidPipMotion;
import com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.motion.ItemMotionSampler;
import com.fadcam.ui.faditor.motion.MotionBreaks;
import com.fadcam.ui.faditor.motion.MotionFrameCadence;
import com.fadcam.ui.faditor.motion.MotionItemAdapters;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * GL counterpart to {@link PipFrameOverlay}: decodes PiP frames to a SurfaceTexture's
 * OES texture and composites them as a 2D texture, so pixels never round-trip through
 * the CPU. Used only for unmasked PiPs (option 2, §4) — masked ones stay on the Canvas
 * path where {@code MaskPathBuilder} clips.
 *
 * <p>Position/scale/rotation/opacity happen here on the GPU (FBO blit), so
 * {@link BlendModeGlEffect} can keep its full-frame UV blending unchanged. The maths
 * mirrors {@code PipFrameOverlay.getBitmap} (absolute-timeline KeyframeSet sampling,
 * DEFAULT_* fallbacks, full-fit scale reference) — keep the two in lockstep.
 */
final class GlPipFrameOverlay {

    private static final String TAG = "GlPipOverlay";

    private final Context context;
    private final Clip clip;
    private final long editorTimeOffsetMs;

    private final SurfaceFrameReader surfaceReader;
    private final long motionStartUs;
    private final long motionEndUs;
    private final MotionBreaks shutterBreaks;
    private final MotionFrameCadence cadence = new MotionFrameCadence();
    private static final float[] SOURCE_IDENTITY = GlUtil.create4x4IdentityMatrix();
    private final float[] decoderMatrix = new float[16];
    private ItemMotionSampler motionSampler;
    private RigidTextureShutterPass shutter;
    private boolean motionUnavailable;
    private int sampledSourceW, sampledSourceH;
    private int sourceTex, sourceFbo, sourceTextureW, sourceTextureH;

    private int frameW = 1, frameH = 1;
    private int overlayTexId = 0;
    private int fboId = 0;
    private int blitProgram = 0;
    private int aPositionLoc = -1, uMvpLoc = -1, uTexMatrixLoc = -1, uOesTexLoc = -1, uAlphaLoc = -1;
    private FloatBuffer quadBuffer;

    private boolean degraded = false;
    private boolean glInitialized = false;
    private int transparentTexId = 0;

    /** P010 bend: frame copy + shared stamp, built on the first bent frame only. */
    @androidx.annotation.Nullable private OesFrameCopy meshCopy;
    @androidx.annotation.Nullable private MeshStampGl meshStamp;
    private boolean meshDegraded;
    private boolean lastTextureYUp;
    /** STU-pipfilter: the look of a moving blurred clip goes on before the blur, as on the main clip. */
    @androidx.annotation.Nullable private com.fadcam.ui.faditor.effects.LookTablePass lookTable;
    @androidx.annotation.Nullable private com.fadcam.ui.faditor.compositor.LookedPicture lookedPicture;
    private boolean lastTextureLooked;
    /** False for a clip read only as another clip's track matte: the preview's matte is unbent. */
    private boolean bendAllowed = true;

    /** Draw this clip flat even if it holds a bend (it is serving as a track matte). */
    GlPipFrameOverlay withoutBend() {
        bendAllowed = false;
        return this;
    }

    GlPipFrameOverlay(@NonNull Context context, @NonNull Clip clip, long editorTimeOffsetMs,
                      long pieceStartMs, long motionPieceDurationMs) {
        this.context = context.getApplicationContext();
        this.clip = clip;
        this.editorTimeOffsetMs = editorTimeOffsetMs;
        this.surfaceReader = new SurfaceFrameReader(this.context, clip.getSourceUri());
        motionStartUs = (pieceStartMs + editorTimeOffsetMs) * 1000L;
        motionEndUs = motionStartUs + motionPieceDurationMs * 1000L;
        shutterBreaks = motionPieceDurationMs > 0 && clip.blurOn()
                && RigidPipMotion.supports(clip) ? RigidPipMotion.fences(clip, motionStartUs, motionEndUs) : null;
        // A still has no video to decode: PipFrameOverlay draws it, and only its moving blurred frames are drawn here.
        degraded = clip.isImageClip() && shutterBreaks == null;
    }

    void configure(@NonNull Size videoSize) {
        frameW = Math.max(1, videoSize.getWidth());
        frameH = Math.max(1, videoSize.getHeight());
        motionSampler = null;
        resetCadence();
        // GL resources are created lazily on the effect thread (drawFrame) where EGL is current.
    }

    void resetCadence() {
        cadence.reset();
    }

    boolean activeAt(long presentationTimeUs) {
        long timelineMs = presentationTimeUs / 1000 + editorTimeOffsetMs;
        return FilmMoment.shows(clip, timelineMs);
    }

    boolean isDegraded() { return degraded || surfaceReader.isDegraded(); }

    /**
     * Return the full-frame overlay texture for this presentation time, with the PiP
     * already positioned. Must be called on the GL thread (Transformer effect thread).
     * Falls back to 0 (let caller use CPU path) if GL init or decode fails.
     */
    int getTextureId(long presentationTimeUs) {
        lastTextureYUp = false;
        lastTextureLooked = false;
        if (degraded) return 0;
        if (!ensureGlInitialized()) return 0;

        long timelineMs = presentationTimeUs / 1000 + editorTimeOffsetMs;
        long editorUs = presentationTimeUs + editorTimeOffsetMs * 1000L;
        long periodUs = shutterBreaks != null ? cadence.observe(editorUs) : 0L;
        if (!FilmMoment.shows(clip, timelineMs)) {
            return getTransparentTexture();
        }

        float opacity = RigidPipMotion.opacity(clip, timelineMs);
        if (opacity <= 0.001f) return getTransparentTexture();

        if (clip.isImageClip()) return drawMotion(editorUs, periodUs, opacity) ? overlayTexId : 0;

        long sourceMs = clip.overlaySourceMsAt(timelineMs);
        // Surface path — update decoder to this source time
        boolean ok = surfaceReader.updateTo(sourceMs * 1000L);
        if (!ok) {
            degraded = true;
            FLog.w(TAG, "Surface reader failed for " + clip.getSourceUri() + "; degrading to CPU path");
            return 0;
        }

        // P010: a bent PiP is stamped through the shared mesh stamp (the preview's own path).
        // A stamp that cannot run falls through to the flat blit below.
        int bent = drawBent(timelineMs, opacity);
        if (bent != 0) {
            lastTextureYUp = true;
            return bent;
        }

        // Composite OES into full-frame FBO at the clip's position
        if (drawMotion(editorUs, periodUs, opacity)) return overlayTexId;
        return blitToOverlay(timelineMs, opacity);
    }

    /**
     * True when the texture the last {@link #getTextureId} returned is a mesh STAMP, stored
     * bottom-up like every GL target, rather than this overlay's own top-down store. The caller
     * samples it without the V-flip (the same rule {@code ImageBlendGlEffect}'s mesh branch states).
     */
    boolean lastTextureYUp() { return lastTextureYUp; }

    /** True when the last texture has the clip's look already; the caller must not put it on again. */
    boolean lastTextureLooked() { return lastTextureLooked; }

    /** The picture's own size as shown, {0, 0} before its first frame. */
    @NonNull
    int[] sourceSize() { return new int[]{surfaceReader.getDisplayWidth(), surfaceReader.getDisplayHeight()}; }

    /**
     * P010: stamp this frame bent. Placement is {@link #blitToOverlay}'s own (same keyframes, same
     * {@code PipPlacement.fitSize}), expressed in the stamp's model space; the frame is copied out
     * of the decoder by {@link OesFrameCopy}, the preview's copy. Returns the stamp or 0.
     */
    private int drawBent(long timelineMs, float opacity) {
        if (!bendAllowed || meshDegraded) return 0;
        com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec spec = PipBend.frameSpec(clip);
        if (spec == null) return 0;
        int srcW = surfaceReader.getDisplayWidth();
        int srcH = surfaceReader.getDisplayHeight();
        if (srcW <= 0 || srcH <= 0) return 0;
        try {
            KeyframeSet kf = clip.getOverlayTransform();
            float ddx = OverlayVideoPreviewView.DEFAULT_X;
            float ddy = OverlayVideoPreviewView.DEFAULT_Y;
            float dds = OverlayVideoPreviewView.DEFAULT_SCALE;
            float x = kf == null ? ddx : kf.valueAt(KeyframeSet.X, timelineMs, ddx);
            float y = kf == null ? ddy : kf.valueAt(KeyframeSet.Y, timelineMs, ddy);
            float scale = kf == null ? dds : kf.valueAt(KeyframeSet.SCALE, timelineMs, dds);
            float rot = kf == null ? 0f : kf.valueAt(KeyframeSet.ROTATION, timelineMs, 0f);
            float[] size = com.fadcam.ui.faditor.model.PipPlacement.fitSize(frameW, frameH,
                    srcW, srcH, Math.max(0.01f, scale));
            float wNorm = size[0] / frameW;
            float hNorm = size[1] / frameH;
            if (meshCopy == null) meshCopy = new OesFrameCopy();
            if (meshStamp == null) meshStamp = new MeshStampGl();
            int[] copySize = OesFrameCopy.sizeFor(wNorm, hNorm, frameW, frameH);
            surfaceReader.getTransformMatrix(decoderMatrix);
            int frameTex = meshCopy.copy(surfaceReader.getOesTextureId(), decoderMatrix,
                    copySize[0], copySize[1]);
            if (frameTex == 0) return 0;
            meshStamp.configure(frameW, frameH);
            return meshStamp.renderTextureToStamp(frameTex, spec, PipBend.localMs(clip, timelineMs),
                    x, y, wNorm, hNorm, rot, opacity, 1f, 1f);
        } catch (RuntimeException e) {
            meshDegraded = true;
            FLog.w(TAG, "bent PiP stamp failed; drawing flat", e);
            return 0;
        }
    }

    private boolean ensureGlInitialized() {
        if (glInitialized) return true;
        try {
            // Overlay 2D texture + FBO (full-frame)
            int[] tex = new int[1];
            GLES20.glGenTextures(1, tex, 0);
            overlayTexId = tex[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexId);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, frameW, frameH, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);

            int[] fbo = new int[1];
            GLES20.glGenFramebuffers(1, fbo, 0);
            fboId = fbo[0];
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, overlayTexId, 0);
            int status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                FLog.w(TAG, "FBO incomplete: " + status);
                return false;
            }

            // Transparent fallback 1x1
            int[] ttex = new int[1];
            GLES20.glGenTextures(1, ttex, 0);
            transparentTexId = ttex[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, transparentTexId);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            ByteBuffer zero = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
            zero.putInt(0); zero.position(0);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, zero);

            // Blit program: OES -> positioned quad
            String vertex = "attribute vec2 aPosition;\n"
                    + "varying vec2 vTexCoord;\n"
                    + "uniform mat4 uMvp;\n"
                    + "void main() {\n"
                    + "  gl_Position = uMvp * vec4(aPosition, 0.0, 1.0);\n"
                    + "  vTexCoord = aPosition * 0.5 + 0.5;\n"
                    + "}\n";
            String fragment = "#extension GL_OES_EGL_image_external : require\n"
                    + "precision mediump float;\n"
                    + "varying vec2 vTexCoord;\n"
                    + "uniform samplerExternalOES uOesTex;\n"
                    + "uniform mat4 uTexMatrix;\n"
                    + "uniform float uAlpha;\n"
                    + "void main() {\n"
                    + "  vec2 uv = (uTexMatrix * vec4(vTexCoord, 0.0, 1.0)).xy;\n"
                    + "  vec4 c = texture2D(uOesTex, uv);\n"
                    // PREMULTIPLIED out, like the Canvas bitmaps this texture stands in for:
                    // BlendModeGlEffect divides by alpha. Straight colour here kept a 50% PiP at
                    // full brightness over black (Codex round 2, R2-FX-03).
                    + "  float a = c.a * uAlpha;\n"
                    + "  gl_FragColor = vec4(c.rgb * a, a);\n"
                    + "}\n";
            blitProgram = createProgram(vertex, fragment);
            aPositionLoc = GLES20.glGetAttribLocation(blitProgram, "aPosition");
            uMvpLoc = GLES20.glGetUniformLocation(blitProgram, "uMvp");
            uTexMatrixLoc = GLES20.glGetUniformLocation(blitProgram, "uTexMatrix");
            uOesTexLoc = GLES20.glGetUniformLocation(blitProgram, "uOesTex");
            uAlphaLoc = GLES20.glGetUniformLocation(blitProgram, "uAlpha");

            quadBuffer = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            quadBuffer.put(new float[]{-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f});
            quadBuffer.position(0);

            glInitialized = true;
            return true;
        } catch (Exception e) {
            FLog.w(TAG, "GL init failed; degrading", e);
            degraded = true;
            return false;
        }
    }

    private static int createProgram(@NonNull String vertex, @NonNull String fragment) {
        int v = GLES20.glCreateShader(GLES20.GL_VERTEX_SHADER);
        GLES20.glShaderSource(v, vertex);
        GLES20.glCompileShader(v);
        int f = GLES20.glCreateShader(GLES20.GL_FRAGMENT_SHADER);
        GLES20.glShaderSource(f, fragment);
        GLES20.glCompileShader(f);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glLinkProgram(p);
        GLES20.glDeleteShader(v);
        GLES20.glDeleteShader(f);
        return p;
    }

    private int getTransparentTexture() {
        if (transparentTexId != 0) return transparentTexId;
        // Fallback: overlayTexId is cleared to transparent when not active
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId);
        GLES20.glViewport(0, 0, frameW, frameH);
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        return overlayTexId;
    }

    private boolean drawMotion(long editorUs, long periodUs, float opacity) {
        if (periodUs <= 0 || motionUnavailable || shutterBreaks == null
                || editorUs < motionStartUs || editorUs >= motionEndUs) return false;
        boolean still = clip.isImageClip();
        if (still && !loadStill()) return false;
        int sourceW = still ? sourceTextureW : surfaceReader.getDisplayWidth();
        int sourceH = still ? sourceTextureH : surfaceReader.getDisplayHeight();
        if (sourceW <= 0 || sourceH <= 0) return false;
        if (motionSampler == null || sourceW != sampledSourceW || sourceH != sampledSourceH) {
            motionSampler = MotionItemAdapters.pip(clip, frameW, frameH, sourceW, sourceH,
                    OverlayVideoPreviewView.DEFAULT_X, OverlayVideoPreviewView.DEFAULT_Y,
                    OverlayVideoPreviewView.DEFAULT_SCALE);
            sampledSourceW = sourceW;
            sampledSourceH = sourceH;
        }
        var plan = RigidTextureShutterPass.plan(clip.blurShutterAt(editorUs / 1000L),
                motionSampler, editorUs, periodUs, shutterBreaks, frameW, frameH);
        if (plan == null) return false;

        boolean blend = GLES20.glIsEnabled(GLES20.GL_BLEND);
        boolean cull = GLES20.glIsEnabled(GLES20.GL_CULL_FACE);
        try {
            float limit = Math.min(2048, Math.max(frameW, frameH));
            float scale = Math.min(1f, limit / Math.max(sourceW, sourceH));
            int width = Math.max(1, Math.round(sourceW * scale));
            int height = Math.max(1, Math.round(sourceH * scale));
            if (!still && (sourceFbo == 0 || sourceTextureW != width || sourceTextureH != height)) {
                releaseMotionSource();
                sourceTex = GlUtil.createTexture(width, height, false);
                sourceFbo = GlUtil.createFboForTexture(sourceTex);
                sourceTextureW = width;
                sourceTextureH = height;
            }
            if (shutter == null) {
                shutter = new RigidTextureShutterPass(RigidTextureShutterPass.Source.PIP);
            }
            GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            if (!still) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, sourceFbo);
                GLES20.glViewport(0, 0, width, height);
                // Normalize decoder orientation once for the current decoded frame.
                drawOes(SOURCE_IDENTITY, 1f);
            }
            int picture = looked(sourceTex);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId);
            GLES20.glViewport(0, 0, frameW, frameH);
            shutter.draw(picture, frameW, frameH, plan, 0, opacity);
            lastTextureLooked = picture != sourceTex;
            return true;
        } catch (GlUtil.GlException | RuntimeException e) {
            motionUnavailable = true;
            FLog.w(TAG, "PiP shutter unavailable; drawing sharp", e);
            return false;
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            if (blend) GLES20.glEnable(GLES20.GL_BLEND);
            if (cull) GLES20.glEnable(GLES20.GL_CULL_FACE);
        }
    }

    /** The shutter's source through the clip's look, or as it is without one. Never keyed: a keyed clip is not blurred. */
    private int looked(int source) {
        var look = com.fadcam.ui.faditor.effects.LookTablePass.Look.of(clip.getEffectStack());
        if (look == null) return source;
        if (lookTable == null) lookTable = new com.fadcam.ui.faditor.effects.LookTablePass(context);
        if (lookedPicture == null) lookedPicture = new com.fadcam.ui.faditor.compositor.LookedPicture();
        if (!lookTable.ready(look)) return source;
        int t = lookedPicture.draw(lookTable, look, source, false, sourceTextureW, sourceTextureH,
                com.fadcam.ui.faditor.model.ChromaKey.packColor(null), com.fadcam.ui.faditor.model.ChromaKey.packParams(null));
        return t != 0 ? t : source;
    }

    /** The still as the shutter's source, once: bottom row first, as a decoded frame is copied there (STU-stillkey). */
    private boolean loadStill() {
        if (sourceTex != 0) return true;
        android.graphics.Bitmap b = com.fadcam.ui.faditor.compositor.ImageBaseStillCache.decode(context,
                clip.getSourceUri(), Math.min(2048, 2 * Math.max(frameW, frameH)));
        if (b == null) {
            degraded = true;   // PipFrameOverlay tries it its own way, and says so
            return false;
        }
        android.graphics.Bitmap up = null;
        try {
            android.graphics.Matrix flip = new android.graphics.Matrix();
            flip.setScale(1f, -1f);
            up = android.graphics.Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), flip, false);
            sourceTex = GlUtil.createTexture(up.getWidth(), up.getHeight(), false);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sourceTex);
            android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, up, 0);
            sourceTextureW = up.getWidth();
            sourceTextureH = up.getHeight();
            return true;
        } catch (GlUtil.GlException | RuntimeException | OutOfMemoryError e) {
            degraded = true;
            FLog.w(TAG, "a still's shutter picture failed; drawing sharp", e);
            return false;
        } finally {
            if (up != null && up != b) up.recycle();
            b.recycle();
        }
    }

    private void releaseMotionSource() {
        if (sourceFbo != 0) GLES20.glDeleteFramebuffers(1, new int[]{sourceFbo}, 0);
        if (sourceTex != 0) GLES20.glDeleteTextures(1, new int[]{sourceTex}, 0);
        sourceFbo = 0;
        sourceTex = 0;
    }

    private int blitToOverlay(long timelineMs, float opacity) {
        KeyframeSet kf = clip.getOverlayTransform();
        float ddx = OverlayVideoPreviewView.DEFAULT_X;
        float ddy = OverlayVideoPreviewView.DEFAULT_Y;
        float dds = OverlayVideoPreviewView.DEFAULT_SCALE;
        float x = kf == null ? ddx : kf.valueAt(KeyframeSet.X, timelineMs, ddx);
        float y = kf == null ? ddy : kf.valueAt(KeyframeSet.Y, timelineMs, ddy);
        float scale = kf == null ? dds : kf.valueAt(KeyframeSet.SCALE, timelineMs, dds);
        float rot = kf == null ? 0f : kf.valueAt(KeyframeSet.ROTATION, timelineMs, 0f);

        // The SAME fit as the editor and the Canvas path (PipPlacement, R2-FX-01): the clip's own
        // picture fitted whole into the frame, times its scale. This used a 30%-of-the-frame
        // placeholder, so every unmasked PiP exported about a third of its size and in the
        // project's shape instead of its own.
        float[] size = com.fadcam.ui.faditor.model.PipPlacement.fitSize(frameW, frameH,
                surfaceReader.getDisplayWidth(), surfaceReader.getDisplayHeight(),
                Math.max(0.01f, scale));
        float cx = x * frameW;
        float cy = y * frameH;
        float[] mvp = com.fadcam.ui.faditor.model.PipPlacement.quadMatrix(
                frameW, frameH, cx, cy, size[0], size[1], rot);

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId);
        GLES20.glViewport(0, 0, frameW, frameH);
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);

        // Replace, never blend, into the cleared FBO: the texture must hold this PiP's own
        // premultiplied pixels whatever blend state an earlier GL step left on. The quad's
        // winding flips with the y-down store, so culling must be off too.
        boolean blendWas = GLES20.glIsEnabled(GLES20.GL_BLEND);
        boolean cullWas = GLES20.glIsEnabled(GLES20.GL_CULL_FACE);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        drawOes(mvp, opacity);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        if (blendWas) GLES20.glEnable(GLES20.GL_BLEND);
        if (cullWas) GLES20.glEnable(GLES20.GL_CULL_FACE);
        try { GlUtil.checkGlError(); } catch (Exception ignored) {}
        return overlayTexId;
    }

    private void drawOes(float[] mvp, float opacity) {
        GLES20.glUseProgram(blitProgram);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, surfaceReader.getOesTextureId());
        GLES20.glUniform1i(uOesTexLoc, 0);
        surfaceReader.getTransformMatrix(decoderMatrix);
        GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, decoderMatrix, 0);
        GLES20.glUniform1f(uAlphaLoc, opacity);
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvp, 0);

        GLES20.glEnableVertexAttribArray(aPositionLoc);
        quadBuffer.position(0);
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 0, quadBuffer);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aPositionLoc);
    }

    void release() {
        surfaceReader.release();
        releaseMotionSource();
        if (lookTable != null) { lookTable.release(); lookTable = null; }
        if (lookedPicture != null) { lookedPicture.release(); lookedPicture = null; }
        if (meshCopy != null) { meshCopy.release(); meshCopy = null; }
        if (meshStamp != null) { try { meshStamp.release(); } catch (Exception ignored) { } meshStamp = null; }
        if (shutter != null) {
            try { shutter.release(); } catch (GlUtil.GlException ignored) { }
            shutter = null;
        }
        if (blitProgram != 0) { try { GLES20.glDeleteProgram(blitProgram); } catch (Exception ignored) {} blitProgram = 0; }
        if (fboId != 0) { int[] fbo = {fboId}; try { GLES20.glDeleteFramebuffers(1, fbo, 0); } catch (Exception ignored) {} fboId = 0; }
        if (overlayTexId != 0) { int[] tex = {overlayTexId}; try { GLES20.glDeleteTextures(1, tex, 0); } catch (Exception ignored) {} overlayTexId = 0; }
        if (transparentTexId != 0) { int[] tex = {transparentTexId}; try { GLES20.glDeleteTextures(1, tex, 0); } catch (Exception ignored) {} transparentTexId = 0; }
    }
}
