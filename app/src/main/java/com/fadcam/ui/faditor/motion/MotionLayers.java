package com.fadcam.ui.faditor.motion;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.compositor.lane.LanePlan;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TimeMap;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.List;

/**
 * STU-7 plan step 3 (owner, 11-28): an effect layer's Motion Blur card. "It blurs each moving
 * thing beneath the layer with that thing's own motion. Things that already carry their own blur
 * keep theirs."
 *
 * <p>So the layer lends its settings, and each object is blurred by the producer that already
 * blurs it (spec §7 "isolated producers use their own exact blur"): the same pictures, titles,
 * sprites, characters, puppets, PiPs, keyframed clips and filmed video, in the preview and the
 * export, in legacy and in true layer order. Nothing new is drawn and no pixels below the layer
 * are re-composited, so it needs neither the one-GL compositor nor a second blur path to keep in
 * step with the first.</p>
 *
 * <p>Rules:</p>
 * <ul>
 *   <li><b>Beneath</b> is the true layer order ({@link LanePlan#entries()}): every lane entry
 *       below the layer, and the main clips, which are below everything. Hidden lanes and hidden
 *       layers lend nothing. Captions sit above every lane, so they never borrow.</li>
 *   <li><b>Own card wins</b>, whatever its state: an object whose card is Off stays sharp.</li>
 *   <li><b>Time:</b> the blur applies only while the layer is on the timeline (sharp outside it,
 *       {@link ShutterKeys#windowed}).</li>
 *   <li><b>Several layers:</b> the nearest one above the object that shares some time with it.
 *       An object under two layers at different times takes the nearer one only.</li>
 *   <li><b>Filmed video</b> blurs one frame at most (a longer trail on it is not built yet), so a
 *       layer's long trail reaches footage as a one-frame shutter rather than leaving it sharp.</li>
 * </ul>
 *
 * <p>Pure: reads the timeline and writes only the transient {@link MotionBorrow} on each object.
 * Called whenever a project is loaded (ProjectStorage, which covers the export, the exact frame
 * and undo snapshots) and whenever the editor changes it.</p>
 */
public final class MotionLayers {

    /** A shutter of one frame: the longest filmed video takes. */
    public static final int FOOTAGE_MAX_ANGLE = 360;

    private MotionLayers() {}

    /** Work out every object's borrowed blur again from the layers. */
    public static void resolve(@Nullable Timeline timeline) {
        if (timeline == null) return;
        for (Clip c : timeline.getClips()) c.setMotionBorrow(null);
        for (Clip c : timeline.getOverlayClips()) c.setMotionBorrow(null);
        for (var t : timeline.getTextOverlays()) t.setMotionBorrow(null);
        for (var s : timeline.getSpriteOverlays()) s.setMotionBorrow(null);
        if (timeline.getAdjustmentLayers().isEmpty()) return;

        List<LanePlan.Entry> entries = LanePlan.of(timeline).entries();
        boolean any = false;
        for (LanePlan.Entry e : entries) any |= lends(e);
        if (!any) return;

        final long far = Long.MAX_VALUE / 4;
        // Top lender first, so a nearer one below overwrites it: the nearest wins.
        for (int i = entries.size() - 1; i >= 0; i--) {
            LanePlan.Entry lender = entries.get(i);
            if (!lends(lender)) continue;
            AdjustmentLayer layer = lender.item.getAdjustment();
            long from = layer.getStartMs();
            long to = layer.getDurationMs() <= 0 ? Long.MAX_VALUE : layer.getEndMs();
            for (int j = 0; j < i; j++) {
                LanePlan.Entry e = entries.get(j);
                MotionBlurItem item = borrower(e.item);
                if (item == null) continue;
                long start = Math.max(0L, e.item.getTimelineStartMs());
                long end = start + e.item.getDisplayDurationMs(far);
                if (overlaps(start, end, from, to)) item.setMotionBorrow(lend(layer, from, to, false));
            }
        }
        // The main clips are below every lane: the nearest overlapping lender is the lowest one.
        TimeMap map = TimeMap.of(timeline);
        for (int c = 0; c < timeline.getClipCount(); c++) {
            Clip clip = timeline.getClip(c);
            long start = map.clipEditorStartMs(c);
            long end = map.clipEditorStartMs(c + 1);
            if (end <= start) end = start + Math.max(1L, clip.getTrimmedDurationMs());
            for (LanePlan.Entry lender : entries) {
                if (!lends(lender)) continue;
                AdjustmentLayer layer = lender.item.getAdjustment();
                long from = layer.getStartMs();
                long to = layer.getDurationMs() <= 0 ? Long.MAX_VALUE : layer.getEndMs();
                if (!overlaps(start, end, from, to)) continue;
                clip.setMotionBorrow(lend(layer, from, to, isFootage(clip)));
                break;
            }
        }
    }

    /** Filmed video that blurs by its picture's own motion (no placement keys of its own). */
    public static boolean isFootage(@NonNull Clip clip) {
        return !clip.isOverlayClip() && !clip.isImageClip() && !clip.hasSpineTransform();
    }

    /**
     * An effect layer that changes no pixel itself: empty, or holding only Motion Blur (which its
     * objects borrow). It leaves the surface order alone, so the preview's item runs skip it.
     */
    public static boolean drawsNothing(@NonNull TimedItem item) {
        AdjustmentLayer layer = item.getAdjustment();
        return layer != null && !layer.rendersAnything();
    }

    private static boolean lends(@NonNull LanePlan.Entry e) {
        if (e.kind != LanePlan.Kind.ADJUSTMENT) return false;
        AdjustmentLayer layer = e.item.getAdjustment();
        return layer != null && !layer.isHidden() && layer.isRigidMotionBlurEnabled();
    }

    @Nullable
    private static MotionBlurItem borrower(@NonNull TimedItem item) {
        if (item.getTextOverlay() != null) return item.getTextOverlay();
        if (item.getSprite() != null) return item.getSprite();
        if (item.getClip() != null) return item.getClip();
        return null;
    }

    private static boolean overlaps(long start, long end, long from, long to) {
        return start < to && from < Math.max(end, start + 1);
    }

    @NonNull
    private static MotionBorrow lend(@NonNull AdjustmentLayer layer, long from, long to, boolean footage) {
        MotionShutter.Controls shutter = layer.getRigidMotionShutter();
        ShutterKeys keys = layer.getRigidMotionShutterKeys();
        if (footage) {
            if (shutter.angle() > FOOTAGE_MAX_ANGLE) {
                shutter = shutter.withWindow(FOOTAGE_MAX_ANGLE, MotionShutter.Timing.TRAILING, 0);
            }
            keys = keys.cappedAngle(FOOTAGE_MAX_ANGLE);
        }
        return new MotionBorrow(layer.getId(), shutter, keys.windowed(from, to, shutter),
                layer.isMotionBlurExportOnly());
    }
}
