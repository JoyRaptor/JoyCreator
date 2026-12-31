package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.CanvasShape;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;

/**
 * Whether an export is nothing but one film cut shorter. Then its picture can be passed on as it was filmed, quick and
 * without loss. Nothing is drawn on that way, so anything that changes a picture or a sound has to be asked about here:
 * what is forgotten is silently missing from the file.
 */
final class PlainTrim {

    private PlainTrim() {}

    static boolean only(@NonNull FaditorProject project) {
        Timeline t = project.getTimeline();
        return t.getClipCount() == 1
                && !t.hasAudioClips() && !t.hasTextOverlays() && !t.hasWaveformOverlays()
                && !ExportManager.usesLayerFeaturesAffectingExport(t)
                && CanvasShape.ORIGINAL.equals(project.getCanvasPreset())
                && asFilmed(project.getExportSettings())
                && untouched(t.getClip(0), project.isMotionBlurEnabled());
    }

    /** A size or quality of its own means every picture is made anew. */
    private static boolean asFilmed(ExportSettings e) {
        return e == null || e.getQuality() == ExportSettings.Quality.HIGH && e.getResolution() == ExportSettings.Resolution.ORIGINAL;
    }

    private static boolean untouched(@NonNull Clip c, boolean blurOn) {
        return !c.isImageClip()
                && c.getSpeedMultiplier() == 1f && !c.hasLoopExtension()
                && !c.isAudioMuted() && Math.abs(c.getVolumeLevel() - 1f) < 0.01f
                && c.getRotationDegrees() == 0 && !c.isFlipHorizontal() && !c.isFlipVertical()
                && "none".equals(c.getCropPreset())
                && !c.hasSpineTransform()
                && !c.hasMesh()
                && !c.hasOpacityKeyframes() && !c.hasMasterFade()
                && !(blurOn && c.blurOn())
                && !ExportManager.hasAnyVisibleCaptionBinding(c);
    }
}
