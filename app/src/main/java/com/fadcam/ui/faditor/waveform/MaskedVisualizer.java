package com.fadcam.ui.faditor.waveform;

import android.graphics.Canvas;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.MaskPathBuilder;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.tools.MaskAids;

/**
 * STU-maskwhere: the one cut around a visualizer's picture, for the editor and the film alike. A mask lies in the frame, not in the
 * object, so the canvas must stand in the frame, not yet turned with the visualizer: {@code picture} turns it itself.
 */
public final class MaskedVisualizer {
    private MaskedVisualizer() { }

    /** In the film: only what the mask shows. */
    public static void draw(@NonNull Canvas canvas, @NonNull WaveformOverlayInstance o, long timelineMs, float frameW, float frameH,
                            @NonNull Runnable picture) {
        if (!CompositingSpec.masked(o.getCompositing())) { picture.run(); return; }
        MaskPathBuilder.MaskScope cut = MaskPathBuilder.beginMask(canvas, o.getCompositing(), o.maskLinkPose(), timelineMs, frameW, frameH, 0f, 0f);
        try { picture.run(); } finally { MaskPathBuilder.endMask(canvas, cut); }
    }

    /** In the editor: with its Mask tab open, all of it faintly first, so that what the mask hides is still seen. */
    static void drawWithAids(@NonNull Canvas canvas, @NonNull WaveformOverlayInstance o, long timelineMs, float frameW, float frameH,
                             @NonNull Runnable picture) {
        if (CompositingSpec.masked(o.getCompositing()) && MaskAids.faint(o.getCompositing())) {
            int faint = canvas.saveLayerAlpha(0, 0, frameW, frameH, Math.round(255 * MaskAids.FAINT));
            picture.run();
            canvas.restoreToCount(faint);
        }
        draw(canvas, o, timelineMs, frameW, frameH, picture);
    }
}
