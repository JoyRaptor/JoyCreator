package com.fadcam.ui.faditor.compositor.lane;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.compositor.LayerPreviewController;
import com.fadcam.ui.faditor.compositor.RigidTitleRaster;
import com.fadcam.ui.faditor.model.ChromaKey;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.util.List;

/**
 * STU-7 step 2, S1: the ONE rule for whether a piece of a timeline can be drawn in true layer
 * order. Preview and export both ask it, so a project never looks one way in the editor and
 * another in the file.
 *
 * <p>Before this class the two hosts kept their own lists and disagreed (export took several and
 * blended PiPs, preview one plain one; preview took any title, export only a plain raster; the
 * sprite atlas checks were export-only; preview refused any transition or picture lane in the
 * project, export only the transition piece). Where they differed this takes the STRICTER answer;
 * each case is widened later, once, here, with its own proof (roadmap: transitions per piece, two
 * PiPs, time mapping, waveforms).
 *
 * <p>A non-null answer is a short reason, logged once as {@code LANE_FALLBACK <reason>}; the piece
 * then keeps the legacy route whole. Pure: no GL, no Android views, no time filter. What it
 * cannot know (a title raster too big for the frame, a decoder not ready yet) the host still
 * refuses at draw time, whole-frame.
 */
public final class LaneRoute {
    /** The reason for any change of clock inside the piece; the C4 capture tools match it. */
    public static final String TIME_MAPPED = "transition, loop, cut or retime";
    // A spine clip's SPEED is no longer one (12-08): export retimes it before the lanes draw
    // (SpeedChangeEffect, then the lane composite on editor time, as every overlay effect), the
    // preview draws the player's frame at the playhead; MotionOrderParityTest's 2x case proves
    // both, on the right frame. A sped PiP draws in true order too (12-09): every PiP picture path maps
    // its time through Clip.overlaySourceMsAt; MotionOrderParityTest's sped-PiP case proves it.
    // A TRANSITION is refused only for its own piece (12-08), not for the whole project.

    private LaneRoute() {}

    /**
     * The spine piece being drawn. Export knows the piece; the preview has the playhead clip and
     * whether the playhead is inside a transition piece ({@code TimeMap.inTransitionPiece}).
     */
    public record Piece(@Nullable Clip clip, boolean transition, boolean loopBefore, boolean cut) {
        @NonNull
        public static Piece preview(@Nullable Clip playheadClip, boolean inTransitionPiece) {
            return new Piece(playheadClip, inTransitionPiece, false, false);
        }

        @NonNull
        public static Piece export(@NonNull Clip clip, boolean transition, boolean loopBefore, boolean cut) {
            return new Piece(clip, transition, loopBefore, cut);
        }
    }

    /**
     * Why {@code piece} of {@code timeline} cannot be drawn in true layer order, or null when it
     * can. {@code plan} is {@code LanePlan.of(timeline)}; {@code sheets} are the project's sprite
     * sheets.
     */
    @Nullable
    public static String fallback(@NonNull Timeline timeline, @NonNull LanePlan plan, @NonNull Piece piece,
                                  boolean trueLayerOrder, @NonNull List<SpriteSheet> sheets) {
        String reason = pieceFallback(timeline, piece);
        return reason != null ? reason : planFallback(plan, trueLayerOrder, sheets);
    }

    /** The timeline- and piece-wide half of {@link #fallback}. */
    @Nullable
    public static String pieceFallback(@NonNull Timeline timeline, @NonNull Piece piece) {
        Clip clip = piece.clip();
        if (clip == null) return "no spine clip";
        // Only the blend itself (12-08): the preview tells the export's transition piece by the
        // same editor window (TimeMap.inTransitionPiece); MotionOrderParityTest's dissolve case
        // proves both sides of it. A whole project with any transition used to fall back.
        // Loops draw in true order too: each repeat replays the source (forwards, or its last
        // frame for a still loop, or backwards from its reversed copy for a ping-pong loop) while
        // the lanes stay on editor time, in both hosts. Normal loops since STU-7f (12-09), still
        // loops since STU-7n (12-10), ping-pong loops since STU-7n's second half (12-11, once the
        // editor bakes their reversed copies on open, STU-5o); MotionOrderParityTest's loop cases
        // prove them (ping-pong on a phone: the emulators cannot bake).
        if (piece.transition() || piece.cut() || clip.hasRemovedSpans()) {
            return TIME_MAPPED;
        }
        // Visualizers draw in their lane in both hosts since STU-7g (12-10): the export gives each
        // its own overlay pass, the preview takes over its frame (MotionOrderParityTest's case).
        // A picture lane (TrackKind.IMAGE) holds overlay clips the ordered PiP route was never
        // proven on; the preview has always refused it.
        if (!LayerPreviewController.visibleImageItems(timeline).isEmpty()) return "picture lane";
        return null;
    }

    /** The lane-plan half of {@link #fallback}: project policy, then every entry's producer domain. */
    @Nullable
    public static String planFallback(@NonNull LanePlan plan, boolean trueLayerOrder,
                                      @NonNull List<SpriteSheet> sheets) {
        String policy = plan.projectExportFallback(trueLayerOrder);
        if (policy != null) return policy;
        // Two or more PiPs draw in true order too (STU-7f, 12-09): the export binds one blend per
        // PiP entry (LaneCompositeGlEffect) and the preview one rung per visible PiP
        // (buildOrderedPreviewRungs); MotionOrderParityTest's two-PiP case proves both.
        for (LanePlan.Entry entry : plan.entries()) {
            String reason = entryFallback(entry, sheets);
            if (reason != null) return reason;
        }
        return null;
    }

    @Nullable
    private static String entryFallback(@NonNull LanePlan.Entry entry, @NonNull List<SpriteSheet> sheets) {
        switch (entry.kind) {
            case IMAGE:
                return LanePlan.supportsOrderedPicture(entry.item.getTextOverlay()) ? null : "picture " + entry.id;
            case TEXT: {
                var title = entry.item.getTextOverlay();
                // Letter animations too (STU-7g, 12-10): both hosts redraw the raster whenever
                // RigidTitleRaster.letterFrame moves; MotionOrderParityTest's letter-title case.
                return title != null && RigidTitleRaster.supportsOrdered(title) ? null : "title " + entry.id;
            }
            case SPRITE: {
                var sprite = entry.item.getSprite();
                if (!LanePlan.supportsOrderedSprite(sprite)) return "sprite " + entry.id;
                SpriteSheet atlas = null;
                for (SpriteSheet sheet : sheets) {
                    if (sheet.getId().equals(sprite.getSheetId())) { atlas = sheet; break; }
                }
                if (atlas == null || atlas.isSequence()
                        || atlas.getCellTransforms().values().stream().anyMatch(t -> !t.isIdentity())) {
                    return "sprite cell source " + entry.id;
                }
                return null;
            }
            case PIP:
                return orderedPip(entry.item.getClip()) ? null : "PiP " + entry.id;
            case VISUALIZER:
                // Any visualizer (STU-7g, 12-10): the export draws each with the plain route's own
                // overlay and blend; the preview takes over the visualizer view's frame.
                return entry.item.getWaveform() != null ? null : "visualizer " + entry.id;
            case ADJUSTMENT: {
                var adjustment = entry.item.getAdjustment();
                return adjustment != null && !adjustment.getFx().hearsMusic() ? null : "adjustment " + entry.id;
            }
            default:
                return "unported lane kind " + entry.kind;
        }
    }

    /**
     * A video PiP with no effects, matte, key, loop or cut (a speed is fine). MASKS and a BLEND MODE
     * draw in true order too (12-13, owner report: the "old layer order" line on every masked or
     * blended PiP): both hosts already draw them with the one PiP drawer each route shares - the
     * preview's rung is {@code OverlayVideoPreviewView.fxPipFor} (mask and blend packed into the
     * composite's PiP pass), the export's lane binding is the plain route's own
     * {@code BlendModeGlEffect} (mask cut by {@code PipFrameOverlay}/the bent stamp, blend in its
     * shader) - so the true order changes only WHERE in the stack the PiP lands, never how it is
     * drawn. MotionOrderParityTest's masked-and-blended PiP case proves both.
     *
     * <p>Still refused: a key (the preview's keyed PiP keeps its own view, outside the composite), a
     * matte (its peer is resolved and hidden by the plain route only), effects, loops and cuts.
     */
    private static boolean orderedPip(@Nullable Clip clip) {
        if (clip == null || clip.isImageClip() || clip.hasActiveFx() || clip.hasLoopExtension()
                || clip.hasRemovedSpans()) return false;
        var compositing = clip.getCompositing();
        return compositing == null || (compositing.mattePeerId == null && !ChromaKey.isActive(compositing));
    }
}
