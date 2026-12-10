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

    /** Is this a clip the bend belongs to at all? Video PiP clips only. */
    public static boolean isVideoPip(@Nullable Clip clip) {
        return clip != null && clip.isOverlayClip() && !clip.isImageClip();
    }

    /**
     * P010 stage 2: does this clip's drawer get the PUPPET tab? Every video PiP does, from the
     * first open: a fresh clip with no rig and no mesh is how a user starts pinning. A colour key
     * or track matte does not remove the tab (it explains why pins are off, in the tab's place).
     */
    public static boolean offersPins(@Nullable Clip clip) {
        return isVideoPip(clip);
    }

    /** Why a video PiP cannot bend right now; {@link #NONE} when it can. */
    public enum Off { NONE, KEY, MATTE }

    /**
     * A KEYED PiP keeps its own preview tier ({@code ChromaKeyTextureView}), a rectangle, and a
     * track-matte recipient's preview composite carries no matte once stamped. Rather than let
     * the preview and the export disagree, a bend is OFF on both while a key or a matte is on:
     * the bend stays stored and comes back when the key or matte goes.
     */
    @NonNull
    public static Off offReason(@NonNull Clip clip) {
        com.fadcam.ui.faditor.model.CompositingSpec cs = clip.getCompositing();
        if (com.fadcam.ui.faditor.model.ChromaKey.isActive(cs)) return Off.KEY;
        if (cs != null && cs.mattePeerId != null) return Off.MATTE;
        return Off.NONE;
    }

    /** Can the bend tool be used on this clip now? A video PiP with no key and no matte. */
    public static boolean canBend(@Nullable Clip clip) {
        return isVideoPip(clip) && offReason(clip) == Off.NONE;
    }

    /**
     * P010 stage 2: is the clip's mesh a PIN puppet rather than a hand bend? One mesh field, two
     * tools, as on a picture ({@code CornerPinTransformHost.meshIsPuppet}): while pins own it the
     * ring's Bend slot stays off, so a stray drag cannot overwrite a rig. Renderers do not care
     * which tool wrote it; both draw any mesh the same way.
     */
    public static boolean meshIsPuppet(@Nullable Clip clip) {
        MeshWarpSpec m = clip == null ? null : clip.getMesh();
        return m != null && m.topology()
                instanceof com.fadcam.ui.faditor.transform.mesh.PuppetTopology;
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
