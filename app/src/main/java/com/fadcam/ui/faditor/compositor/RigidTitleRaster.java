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

    public static boolean supportsPlain(TextOverlayItem item) {
        if (item.isImage() || item.isLinked() || item.isProxy() || item.hasMesh()
                || item.hasCornerPin() || item.hasTextLook() || item.isTimer() || item.isGeneratedSlide()
                || item.hasStyleSpans() || item.hasActiveFx() || item.wantsGlExport()
                || item.getImageFadeInMs() != 0 || item.getImageFadeOutMs() != 0
                || CaptionAnimator.parsePreset(item.getTextAnimPreset()) != CaptionAnimator.Preset.NONE) {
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
        float pad = Math.max(4f, fontPx + decorReachPx(item, timeMs, fontPx));
        int width = (int) Math.ceil(size[0] + 2f * pad);
        int height = (int) Math.ceil(size[1] + 2f * pad);
        return new RigidTitleRaster(text, fontPx, width, height,
                (width - size[0]) * 0.5f, (height - size[1]) * 0.5f);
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
