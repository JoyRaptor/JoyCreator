package com.fadcam.ui.faditor.compositor;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.overlay.TextBoxRenderer;
import com.fadcam.ui.faditor.transcript.CaptionAnimator;

/** An upright, padded title tile. Placement and the shutter are applied after rasterization. */
public record RigidTitleRaster(String text, float fontPx, int width, int height, float left, float top) {
    private static final int MAX_EDGE = 2048;

    public static boolean supports(TextOverlayItem item) {
        return item.isAnimated() && supportsPlain(item);
    }

    /** A title whose one raster serves every frame (no letter animation): the motion blur's tile. */
    public static boolean supportsPlain(TextOverlayItem item) {
        // STU-maskwhere: a masked title is drawn sharp; its cut lies in the frame and does not ride the shutter's tile.
        return supportsOrdered(item) && !com.fadcam.ui.faditor.model.CompositingSpec.masked(item.getCompositing()) && letterPreset(item) == CaptionAnimator.Preset.NONE;
    }

    /**
     * STU-7g: a title true layer order can draw as an upright raster. A letter animation (text
     * anim preset) is fine: its raster is redrawn whenever {@link #letterFrame} moves, in both
     * hosts. The motion blur still asks {@link #supportsPlain} (its shutter needs one tile).
     */
    public static boolean supportsOrdered(TextOverlayItem item) {
        if (item.isImage() || item.isLinked() || item.isProxy() || item.hasMesh()
                || item.hasCornerPin() || item.hasTextLook() || item.isTimer() || item.isGeneratedSlide() || item.isDocument()
                || item.hasStyleSpans() || item.hasActiveFx() || item.wantsGlExport()
                || item.getImageFadeInMs() != 0 || item.getImageFadeOutMs() != 0
                || !letterPreset(item).implemented) {
            return false;
        }
        for (var track : item.getKeyframes().tracks()) {
            if (!track.isEmpty() && !KeyframeSet.X.equals(track.property)
                    && !KeyframeSet.Y.equals(track.property) && !KeyframeSet.ROTATION.equals(track.property)) {
                return false;
            }
        }
        return true;
    }

    public static RigidTitleRaster measure(TextOverlayItem item, long timeMs, long projectDurationMs, int layoutH) {
        String text = TextBoxRenderer.textAt(item, timeMs, projectDurationMs);
        float fontPx = Math.max(1f, item.animatedSizeFraction(timeMs) * layoutH);
        float[] size = new float[2];
        TextBoxRenderer.measure(item, text, fontPx, size);
        // STU-7g: room for the outline, glow and shadow too (each a share of the font size, as
        // TextBoxRenderer draws them), so a styled title is never clipped at the raster's edge.
        float pad = Math.max(4f, fontPx + decorReachPx(item, timeMs, fontPx)
                + letterReachPx(item, fontPx, size));
        int width = (int) Math.ceil(size[0] + 2f * pad);
        int height = (int) Math.ceil(size[1] + 2f * pad);
        return new RigidTitleRaster(text, fontPx, width, height,
                (width - size[0]) * 0.5f, (height - size[1]) * 0.5f);
    }

    /**
     * How far a letter animation can carry ink past the title's box, px: UNSCRAMBLE scatters a
     * letter 1.6 font sizes, RISE drops it 0.9, NEON_FLICKER's glow and GHOST's blur add about
     * half a font size, and GHOST (scale 1.18) and BEAM (2x tall) grow a unit about its centre,
     * up to a tenth of a whole-block box on each side.
     */
    static float letterReachPx(TextOverlayItem item, float fontPx, float[] size) {
        if (letterPreset(item) == CaptionAnimator.Preset.NONE) return 0f;
        return fontPx * 2.2f + 0.1f * Math.max(size[0], size[1]);
    }

    @androidx.annotation.NonNull
    private static CaptionAnimator.Preset letterPreset(TextOverlayItem item) {
        return CaptionAnimator.parsePreset(item.getTextAnimPreset());
    }

    /** {@link #letterFrame}'s answer when every letter is at rest. */
    public static final long LETTERS_AT_REST = Long.MIN_VALUE;

    /**
     * Which picture of the title's letter animation shows at {@code timeMs}: {@code timeMs}
     * itself inside the in- or out-zone, {@link #LETTERS_AT_REST} between them (or with no
     * preset), where every frame draws the same. A host redraws its raster when this changes.
     * Mirrors the zones {@code TextBoxRenderer.draw} animates in (CaptionAnimator.unitProgress).
     */
    public static long letterFrame(TextOverlayItem item, long timeMs, long projectDurationMs) {
        if (letterPreset(item) == CaptionAnimator.Preset.NONE) return LETTERS_AT_REST;
        long spanMs = item.motionSpanMs(projectDurationMs);
        long inZone = CaptionAnimator.zoneForSpan(item.getTextAnimInPct(), spanMs);
        long outZone = CaptionAnimator.zoneForSpan(item.getTextAnimOutPct(), spanMs);
        if (spanMs <= 0 || (inZone <= 0 && outZone <= 0)) return LETTERS_AT_REST;
        long start = item.motionRangeStartMs();
        long span = Math.max(1L, item.motionRangeEndMs(projectDurationMs) - start);
        long local = Math.max(0L, Math.min(timeMs - start, span));
        boolean moving = (inZone > 0 && local < inZone) || (outZone > 0 && local > span - outZone);
        return moving ? timeMs : LETTERS_AT_REST;
    }

    /** How far outside the glyphs the outline, glow and shadow can reach, px. */
    static float decorReachPx(TextOverlayItem item, long timeMs, float fontPx) {
        float stroke = TextOverlayItem.decorRadiusPx(item.animatedStrokeWidthPx(timeMs), fontPx);
        float glow = TextOverlayItem.decorRadiusPx(item.animatedGlowRadiusPx(timeMs), fontPx);
        float shadow = 0f;
        if (item.getShadowRadiusPx() > 0f || item.getShadowDistancePx() > 0f) {
            float radius = item.animatedShadowRadiusPx(timeMs) > 0f
                    ? TextOverlayItem.decorRadiusPx(item.animatedShadowRadiusPx(timeMs), fontPx) : fontPx * 0.10f;
            float distance = TextOverlayItem.decorRadiusPx(item.animatedShadowDistancePx(timeMs), fontPx);
            shadow = radius + distance;
        }
        return stroke + Math.max(glow, shadow);
    }

    public boolean fits() {
        return width > 0 && height > 0 && width <= MAX_EDGE && height <= MAX_EDGE;
    }

    @Nullable
    public Bitmap draw(TextOverlayItem item, long timeMs, long durationMs, float opacity) {
        if (!fits()) return null;
        Bitmap bitmap = null;
        try {
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            TextBoxRenderer.draw(new Canvas(bitmap), item, text, left, top, fontPx,
                    timeMs, durationMs, true, opacity);
            return bitmap;
        } catch (RuntimeException | OutOfMemoryError error) {
            if (bitmap != null) bitmap.recycle();
            com.fadcam.FLog.w("RigidTitleRaster", "Title source unavailable", error);
            return null;
        }
    }
}
