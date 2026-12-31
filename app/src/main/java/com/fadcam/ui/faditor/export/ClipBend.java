package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.transform.mesh.PuppetTopology;

/**
 * The rules of a BENT main-track clip, one copy for the bend tool, the film and the preview (STU-bendmain). A video on
 * top has its own in {@code compositor.PipBend}; the drawing is the same {@code MeshStampGl} for both.
 *
 * <p>What bends is the clip's picture as it is fitted on the canvas: turned, mirrored, cropped and graded first, its
 * effect cards, its place on the canvas and its fades after. So the net spans the box the main clip's handles hug, and
 * a bent clip moved or turned by those handles carries its bend with it. Static bends only, as on a video on top.</p>
 */
public final class ClipBend {

    private ClipBend() { }

    /** A clip of the main track, film or still. */
    public static boolean isMain(@Nullable Clip clip) {
        return clip != null && !clip.isOverlayClip();
    }

    /** One mesh field, two tools: while pins own it, the bend tool leaves it alone. */
    public static boolean meshIsPuppet(@Nullable Clip clip) {
        MeshWarpSpec m = clip == null ? null : clip.getMesh();
        return m != null && m.topology() instanceof PuppetTopology;
    }

    /** Can the bend tool be used on this clip? */
    public static boolean canBend(@Nullable Clip clip) {
        return isMain(clip) && !meshIsPuppet(clip);
    }

    /** Is this clip drawn bent? Asked before any GL object exists. */
    public static boolean bends(@Nullable Clip clip) {
        return isMain(clip) && clip.hasMesh();
    }

    /** A private copy of the clip's bend for one frame, or null: a drag on the main thread must not tear a pose. */
    @Nullable
    public static MeshWarpSpec frameSpec(@NonNull Clip clip) {
        if (!bends(clip)) return null;
        try {
            clip.installMeshCurve();
            MeshWarpSpec live = clip.getMesh();
            return live == null || !live.hasWarp() ? null : live.copy();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * How much of the canvas a picture of {@code picW} by {@code picH} covers when fitted on it whole: the fraction of
     * the canvas's width and of its height, each at most 1. The same numbers are the half extents of the handles' box in
     * a space that runs from -1 to 1.
     */
    public static void fit(float picW, float picH, float canvasW, float canvasH, @NonNull float[] outWH) {
        outWH[0] = 1f;
        outWH[1] = 1f;
        if (picW <= 0f || picH <= 0f || canvasW <= 0f || canvasH <= 0f) return;
        float pic = picW / picH, canvas = canvasW / canvasH;
        if (pic > canvas) outWH[1] = canvas / pic; else outWH[0] = pic / canvas;
    }

    // ── A placed clip's pose (SpineTransform) as the bend stamp's placement: the same centre, turn and stretch ──

    /** How many times its fitted width the clip is drawn across, at this pose. */
    public static float across(@NonNull float[] pose) {
        return Math.abs(pose[com.fadcam.ui.faditor.model.SpineTransform.SC] * pose[com.fadcam.ui.faditor.model.SpineTransform.SX]);
    }

    /** How many times its fitted height the clip is drawn down, at this pose. */
    public static float down(@NonNull float[] pose) {
        return Math.abs(pose[com.fadcam.ui.faditor.model.SpineTransform.SC] * pose[com.fadcam.ui.faditor.model.SpineTransform.SY]);
    }

    /** -1 when the pose mirrors the clip left to right (a stretch below zero), else 1. */
    public static float mirrorX(@NonNull float[] pose) {
        return pose[com.fadcam.ui.faditor.model.SpineTransform.SC] * pose[com.fadcam.ui.faditor.model.SpineTransform.SX] < 0f ? -1f : 1f;
    }

    /** -1 when the pose mirrors the clip top to bottom, else 1. */
    public static float mirrorY(@NonNull float[] pose) {
        return pose[com.fadcam.ui.faditor.model.SpineTransform.SC] * pose[com.fadcam.ui.faditor.model.SpineTransform.SY] < 0f ? -1f : 1f;
    }
}
