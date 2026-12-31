package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.opengl.GLES20;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Effect;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.Crop;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.ScaleAndRotateTransformation;

import com.fadcam.ui.faditor.fx.FxMusic;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;

/**
 * A main-track clip's OWN picture: turned and mirrored, cropped, graded, fitted on the canvas (bent, if it is), with its effects, where it
 * is placed, masked, at its opacity and fades. {@link #effects} is the one list of that, in the film's order. The film runs it on
 * a clip's own frames ({@code ExportManager.assembleClipVideoEffects}); an instance runs the same effects on any picture,
 * in whatever GL context is current, for a clip that is not the one being decoded: the incoming side of a transition in
 * the film, and both sides of one in the editor.
 *
 * <p>Until 12-25 a transition piece of the film left all of this out and blended the two raw pictures, so a clip with an
 * effect, a turn or a place of its own jumped back to its raw self for the length of every transition.</p>
 */
public final class ClipPicture {

    /** Whether the clip's picture is anything but its (cropped) footage fitted on the canvas. */
    public static boolean treated(@NonNull Clip c) {
        return turned(c) || c.getEffectStack().isActive()
                || c.getFx() != null && !c.getFx().active().isEmpty()
                || c.hasSpineTransform() || c.hasOpacityKeyframes() || c.hasMasterFade() || ClipBend.bends(c)
                || com.fadcam.ui.faditor.model.CompositingSpec.masked(c.getCompositing());
    }

    /** Whether the clip is a film turned by a quarter or more, or mirrored. */
    public static boolean turned(@NonNull Clip c) {
        return !c.isImageClip() && (c.getRotationDegrees() != 0 || c.isFlipHorizontal() || c.isFlipVertical());
    }

    /** Whether the clip is a film that a turn lays on its side: its width and height change places. */
    public static boolean onItsSide(@NonNull Clip c) {
        return !c.isImageClip() && c.getRotationDegrees() % 180 != 0;
    }

    /**
     * Adds the clip's own picture to {@code out}, in this order, each part only when the clip has it:
     * turn and mirror, crop (both film clips only), the older colour grade and LUT, the fit on the canvas, its effect
     * cards (at canvas size, as the preview runs them), its place on the canvas (the cards travel with it), and its
     * opacity with its fades. Everything drawn over the clip comes after, so nothing here touches it (owner, 09-02:
     * "the opacity should fade the clip, not everything above it").
     *
     * @param originMs  the presentation time at which the clip's own clock reads 0 (place, opacity and fade keys)
     * @param editorOffsetMs added to a presentation time it gives the editor's time (effect card keys)
     * @param pieceStartMs   where this piece starts, for the exported shutter of a moving place
     * @param shutterMs      how long the piece is for that shutter, 0 for a sharp one
     * @param avatarRun      a recorded avatar run whose decoder may already hand over the canvas's own size
     * @param ears           what music-linked cards hear at an editor time, or null
     */
    static void effects(@NonNull List<Effect> out, @NonNull Context context, @NonNull Clip clip, int canvasW, int canvasH,
                        long originMs, long editorOffsetMs, long pieceStartMs, long shutterMs, boolean avatarRun,
                        @Nullable LongFunction<FxMusic.Ears> ears) {
        boolean film = !clip.isImageClip();
        if (film) {
            int turn = clip.getRotationDegrees();
            boolean flipH = clip.isFlipHorizontal(), flipV = clip.isFlipVertical();
            if (turn != 0 || flipH || flipV) {
                ScaleAndRotateTransformation.Builder b = new ScaleAndRotateTransformation.Builder();
                // The clip's turn is clockwise, as its button, its icon and the editor's picture show it. Media3 counts the
                // other way round: handed over as it was, a quarter turn came out of the film upside down (12-25).
                if (turn != 0) b.setRotationDegrees(360 - turn);
                if (flipH || flipV) b.setScale(flipH ? -1f : 1f, flipV ? -1f : 1f);
                out.add(b.build());
            }
            // The ONE crop decision per clip; the GL preview reads the same method.
            float[] cr = clip.effectiveCropRectNdc();
            if (cr != null) out.add(new Crop(cr[0], cr[1], cr[2], cr[3]));
        }
        if (clip.getEffectStack().isActive()) out.addAll(clip.getEffectStack().toEffects(context, false));

        // THE CANVAS, before anything placed in canvas coordinates. A 16x16 gap picture, a clip of another shape than the
        // canvas or a cropped one would otherwise squash every title and picture drawn after it: those are laid out on the
        // canvas and scaled to the frame they are handed. Same shape already: the same single resample, only earlier.
        // A bent clip (STU-bendmain): its fit notes the box the picture covers, and its place below bends that box.
        float[] bentBox = canvasW > 0 && canvasH > 0 && ClipBend.bends(clip) ? new float[]{1f, 1f} : null;
        if (bentBox != null) {
            out.add(new ClipBendExportEffect.Fit(canvasW, canvasH, bentBox));
        } else if (canvasW > 0 && canvasH > 0) {
            Presentation canvas = Presentation.createForWidthAndHeight(canvasW, canvasH, Presentation.LAYOUT_SCALE_TO_FIT);
            out.add(avatarRun && film && out.isEmpty() ? new FootageFrameProcessor.AvatarCanvas(canvas) : canvas);
        }

        // The effect cards, by the same class as an adjustment layer's: with no mask, key or transform it is "run this
        // stack over the whole frame". active(), not isEmpty(): a stack of switched-off cards costs nothing.
        if (clip.getFx() != null && !clip.getFx().active().isEmpty()) {
            AdjustmentLayer cards = new AdjustmentLayer();
            cards.setName("clip:" + clip.getId());
            cards.setFx(clip.getFx());   // the live stack, not a copy: keys resolve as an adjustment layer's do
            out.add(new AdjustmentLayerGlEffect(context, cards, editorOffsetMs, clip.getFx().hearsMusic() ? ears : null));
        }
        // Its place on the canvas: keys are clip-local, hence originMs and not the editor's clock.
        if (bentBox != null) {
            out.add(new ClipBendExportEffect.Place(clip, originMs, bentBox));
        } else if (clip.hasSpineTransform()) {
            out.add(new SpineTransformExportEffect(clip, originMs, pieceStartMs, shutterMs));
        }
        // STU-maskwhere: its mask, in the canvas's frame like every mask: after its place, before its fade.
        if (com.fadcam.ui.faditor.model.CompositingSpec.masked(clip.getCompositing())) {
            out.add(new ClipMaskExportEffect(clip.getCompositing(), editorOffsetMs));
        }
        if (clip.hasOpacityKeyframes() || clip.hasMasterFade()) out.add(new OpacityExportEffect(clip, originMs));
    }

    // ── The same effects on a picture somebody else decoded ───────────────────

    @NonNull private final Context context;
    @NonNull private final List<Effect> effects = new ArrayList<>();
    @NonNull private final List<BaseGlShaderProgram> programs = new ArrayList<>();
    /** One target per program: texture, frame buffer, width, height. */
    @NonNull private final List<int[]> targets = new ArrayList<>();
    private int inW, inH;
    private boolean failed;

    /** See {@link #effects} for the clocks. Makes no GL objects until {@link #draw}. */
    public ClipPicture(@NonNull Context context, @NonNull Clip clip, int canvasW, int canvasH, long originMs,
                       long editorOffsetMs, @Nullable LongFunction<FxMusic.Ears> ears) {
        this.context = context.getApplicationContext();
        effects(effects, this.context, clip, canvasW, canvasH, originMs, editorOffsetMs, 0L, 0L, false, ears);
    }

    /**
     * Draws the clip's picture from {@code texture}, a raw frame of the clip as a 2D texture with its foot at 0, as every
     * GL target. The result, laid the same way, is a texture of this object's own: {@link #width} by {@link #height}, good
     * until the next call. The frame buffer and viewport bound before the call are bound again after it. A clip whose
     * effects will not build on this GPU gives the frame back as it came, as the film's own passes do.
     */
    public int draw(int texture, int width, int height, long presentationTimeUs) {
        if (failed || effects.isEmpty()) {
            inW = width;
            inH = height;
            return texture;
        }
        int[] frame = new int[1], port = new int[4];
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, frame, 0);
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, port, 0);
        try {
            if (programs.isEmpty()) build();
            if (width != inW || height != inH) size(width, height);
            int from = texture;
            for (int i = 0; i < programs.size(); i++) {
                int[] to = targets.get(i);
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, to[1]);
                GLES20.glViewport(0, 0, to[2], to[3]);
                GLES20.glClearColor(0f, 0f, 0f, 0f);
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                programs.get(i).drawFrame(from, presentationTimeUs);
                from = to[0];
            }
            return from;
        } catch (GlUtil.GlException | VideoFrameProcessingException | RuntimeException e) {
            failed = true;
            com.fadcam.FLog.w("ClipPicture", "a clip's own look did not draw; its plain frame stands in", e);
            return texture;
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]);
            GLES20.glViewport(port[0], port[1], port[2], port[3]);
        }
    }

    /** The size of what {@link #draw} last gave back. */
    public int width() { return failed || targets.isEmpty() ? inW : targets.get(targets.size() - 1)[2]; }

    public int height() { return failed || targets.isEmpty() ? inH : targets.get(targets.size() - 1)[3]; }

    private void build() throws VideoFrameProcessingException {
        for (Effect e : effects) {
            GlShaderProgram p = ((GlEffect) e).toGlShaderProgram(context, false);
            programs.add((BaseGlShaderProgram) p);   // every effect in the list above draws one frame to one frame
        }
    }

    private void size(int w, int h) throws VideoFrameProcessingException, GlUtil.GlException {
        dropTargets();
        inW = w;
        inH = h;
        for (BaseGlShaderProgram p : programs) {
            Size s = p.configure(w, h);
            w = s.getWidth();
            h = s.getHeight();
            int tex = GlUtil.createTexture(w, h, false);
            targets.add(new int[]{tex, GlUtil.createFboForTexture(tex), w, h});
        }
    }

    private void dropTargets() throws GlUtil.GlException {
        for (int[] t : targets) {
            GLES20.glDeleteFramebuffers(1, new int[]{t[1]}, 0);
            GlUtil.deleteTexture(t[0]);
        }
        targets.clear();
    }

    /** The context this was drawn in is gone, and all of its GL objects with it: the next {@link #draw} makes new ones. */
    void forget() {
        programs.clear();
        targets.clear();
        inW = inH = 0;
        failed = false;
    }

    // ── For the editor ────────────────────────────────────────────────────────

    /** What music-linked cards hear, put here by the main thread: the GL thread never walks the open project. */
    @Nullable private java.util.concurrent.atomic.AtomicReference<FxMusic.Ears> heard;

    /**
     * The look of a clip of the open project, taken now: later edits do not reach it ({@link #key} says when to take it
     * again). Its presentation time is the editor's own time.
     *
     * @param originMs the editor's time at which the clip's own clock reads 0
     */
    @NonNull
    public static ClipPicture forEditor(@NonNull Context context, @NonNull Clip clip, int canvasW, int canvasH, long originMs) {
        java.util.concurrent.atomic.AtomicReference<FxMusic.Ears> heard = new java.util.concurrent.atomic.AtomicReference<>();
        ClipPicture p = new ClipPicture(context, new Clip(clip), canvasW, canvasH, originMs, 0L, ms -> heard.get());
        if (clip.getFx() != null && clip.getFx().hearsMusic()) p.heard = heard;
        return p;
    }

    /** What a look taken by {@link #forEditor} is made of: another key, another look. */
    @NonNull
    public static String key(@NonNull Clip c, int canvasW, int canvasH, long originMs) {
        StringBuilder k = new StringBuilder(200);
        k.append(c.getId()).append(canvasW).append('x').append(canvasH).append('@').append(originMs)
                .append(' ').append(c.isImageClip()).append(c.getRotationDegrees()).append(c.isFlipHorizontal())
                .append(c.isFlipVertical()).append(java.util.Arrays.toString(c.effectiveCropFractions()))
                .append(' ').append(c.getEffectStack().isActive()).append(c.getEffectStack().hashCode());
        if (c.getFx() != null) k.append(c.getFx().toJson());
        if (c.hasSpineTransform()) {
            k.append(' ').append(c.getSpineCenterX()).append(',').append(c.getSpineCenterY()).append(',')
                    .append(c.getSpineScale()).append(',').append(c.getSpineScaleX()).append(',').append(c.getSpineScaleY())
                    .append(',').append(c.getSpineRotationDeg())
                    .append(com.fadcam.ui.faditor.keyframe.KeyframeCodec.toJson(c.getSpineTransform()));
        }
        if (ClipBend.bends(c)) k.append(" bend").append(c.getMesh().toJson());
        for (Clip.OpacityKeyframe o : c.getOpacityKeyframes()) k.append(' ').append(o.timeMs).append(':').append(o.opacity);
        return k.append(' ').append(c.getMasterFadeInMs()).append('/').append(c.getMasterFadeOutMs())
                .append('/').append(c.getTrimmedDurationMs()).append('*').append(c.getSpeedMultiplier()).toString();
    }

    /** Main thread, before a frame at {@code editorMs} is asked for: what its music-linked cards hear then. */
    public void hear(@NonNull com.fadcam.ui.faditor.model.Timeline timeline, long editorMs) {
        if (heard != null) heard.set(com.fadcam.vislab.studio.StudioEars.at(context, timeline, editorMs, "preview"));
    }

    /** On the thread and in the context {@link #draw} was called in. */
    public void release() {
        try {
            dropTargets();
            for (BaseGlShaderProgram p : programs) p.release();
        } catch (GlUtil.GlException | VideoFrameProcessingException e) {
            com.fadcam.FLog.w("ClipPicture", "release: " + e);
        }
        programs.clear();
        inW = inH = 0;
    }
}
