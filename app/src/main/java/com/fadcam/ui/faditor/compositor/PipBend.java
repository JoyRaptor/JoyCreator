package com.fadcam.ui.faditor.compositor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

/**
 * P010 stage 1: the few rules a BENT picture-in-picture video shares between the editor's bend
 * tool, the preview composite and the export. One copy, so the three cannot drift.
 *
 * <p>A PiP clip has carried a {@link MeshWarpSpec} since SPEC ZB; nothing drew it. The route
 * (STATE "Bend VIDEO", 2026-09-16): bend the GEOMETRY, not the sampler. Each side copies the
 * decoded frame into a plain 2D texture ({@link OesFrameCopy}) and hands it to the same
 * {@link MeshStampGl} pictures and sprites already use.
 *
 * <p>Scope, deliberately: video PiP clips only (an image clip on the overlay track has no
 * live decoder on the export side, so it keeps the flat path), static bends only (the bend
 * tool writes the static pose; no pose track is created for a clip).
 */
public final class PipBend {

    private PipBend() { }

    /** Can the bend tool be offered on this clip? Video PiP clips only. */
    public static boolean canBend(@Nullable Clip clip) {
        return clip != null && clip.isOverlayClip() && !clip.isImageClip();
    }

    /** Is this clip drawn bent? The gate every renderer checks before any GL object exists. */
    public static boolean bends(@Nullable Clip clip) {
        return canBend(clip) && clip.hasMesh();
    }

    /**
     * The bend's clock for a PiP: clip-local milliseconds (timeline time minus the clip's start),
     * the base {@code Clip}'s distortion block states for every animated distortion it holds.
     */
    public static long localMs(@NonNull Clip clip, long timelineMs) {
        return Math.max(0L, timelineMs - clip.getOverlayStartMs());
    }

    /**
     * A private copy of the clip's bend for one frame, or null when it does not bend. Renderers
     * never hold the live spec: a drag on the UI thread must not tear a pose mid-draw.
     */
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
}
