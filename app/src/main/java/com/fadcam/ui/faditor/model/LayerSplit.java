package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.transform.mesh.MeshPoseTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

/**
 * Splitting a text, a picture, a document or a sprite in two at a moment, so that the two halves together play exactly
 * what the whole did. Everything the object keeps counted from its own start (its keyframes, its bend, a look's keys, a
 * document's scroll) is re-timed on the right half, which starts later; nothing is thrown away, so pulling the right
 * half's front back out shows the earlier part of the move again. The entrance stays on the left half and the exit on the
 * right one, each as long as it was, and the cut itself does not fade.
 *
 * <p>Undo: take {@link #whole} first and give it back with {@link TextState#restore} / {@link SpriteState#restore}.</p>
 */
public final class LayerSplit {
    private LayerSplit() {
    }

    /** All that a split changes on the text, picture or document that becomes the left half. */
    public static final class TextState {
        private final TextOverlayItem item;
        private final TextOverlayItem.TransformSnapshot pose;
        private final long motionStart, motionEnd;
        private final float inPct, outPct;

        private TextState(@NonNull TextOverlayItem o) {
            item = o;
            pose = o.snapshotTransform();
            motionStart = o.getMotionStartMs();
            motionEnd = o.getMotionEndMs();
            inPct = o.getTextAnimInPct();
            outPct = o.getTextAnimOutPct();
        }

        public void restore() {
            item.restoreTransform(pose);
            if (motionStart >= 0 && motionEnd >= 0) item.setMotionRange(motionStart, motionEnd);
            else item.clearMotionRange();
            item.setTextAnimZonePct(inPct, outPct);
        }
    }

    /** All that a split changes on the sprite that becomes the left half. */
    public static final class SpriteState {
        private final SpriteOverlayItem item;
        private final long start, end, fadeOut;

        private SpriteState(@NonNull SpriteOverlayItem s) {
            item = s;
            start = s.getStartMs();
            end = s.getEndMs();
            fadeOut = s.getFadeOutMs();
        }

        public void restore() {
            item.setTimeRange(start, end);
            item.setFadeOutMs(fadeOut);
        }
    }

    @NonNull
    public static TextState whole(@NonNull TextOverlayItem o) { return new TextState(o); }

    @NonNull
    public static SpriteState whole(@NonNull SpriteOverlayItem s) { return new SpriteState(s); }

    /** Where an object that may run "to the end" really ends. */
    private static long endOf(long endMs, long cutMs, long projectMs) {
        return endMs == Long.MAX_VALUE || endMs <= 0 ? Math.max(cutMs + 1, projectMs) : endMs;
    }

    /** {@code item} ends at the cut from now on; the returned one, on the same lane, is the rest. Null when the cut is not inside it. */
    @Nullable
    public static TextOverlayItem cut(@NonNull TextOverlayItem item, long cutMs, long projectMs, @NonNull String newId) {
        final long start = item.getStartMs(), end = item.getEndMs(), stop = endOf(end, cutMs, projectMs);
        if (cutMs <= start || cutMs >= stop) return null;
        final long front = cutMs - start;
        final long from = item.motionRangeStartMs(), to = item.motionRangeEndMs(projectMs), span = Math.max(1, to - from);
        final long in = Math.round((double) item.getTextAnimInPct() * span), out = Math.round((double) item.getTextAnimOutPct() * span);
        final long fadeIn = item.getImageFadeInMs(), fadeOut = item.getImageFadeOutMs();
        // A ready-made move is two keys tied to the object's ends; on half an object they would play the whole move again.
        item.keepPresetKeysAsPlain();
        final TextOverlayItem right = item.copyWithNewId(newId);
        right.setLayerId(item.getLayerId());
        endAt(item, cutMs, from, to, in, out);

        right.placeTimeRange(cutMs, end);
        if (right.getKeyframes() != null) right.getKeyframes().shiftAll(-front);
        shiftBend(right.getMesh(), -front);
        if (right.getTextLook() != null) right.getTextLook().keys.shiftAll(-front);
        if (right.getDocObject() != null) right.getDocObject().keys().shiftAll(-front);
        if (from < cutMs) {
            if (to > cutMs) zones(right, 0, out, to - cutMs);
            else if (out > 0) goneBy(right, cutMs);
            else right.setTextAnimZonePct(0f, 0f);
        }
        right.setImageFadeInMs(0, projectMs);
        right.setImageFadeOutMs(fadeOut, projectMs);
        item.setImageFadeOutMs(0, cutMs);
        item.setImageFadeInMs(fadeIn, cutMs);
        // an object riding on a clip counts its place from that clip's start
        if (right.getHostClipId() != null) right.setHostAnchor(right.getHostClipId(), right.getHostOffsetMs() + front);
        return right;
    }

    /** The left half's own window and entrance; its exit goes with the right half. */
    private static void endAt(TextOverlayItem left, long cutMs, long from, long to, long in, long out) {
        final long start = left.getStartMs();
        if (to <= cutMs) {                          // the whole animation is inside the left half (a motion range)
            left.setTimeRange(start, cutMs);
            return;
        }
        if (from >= cutMs) {                        // it has not begun yet: the left half stays as it was before it begins
            left.setTimeRange(start, cutMs);
            if (in > 0) {
                left.setMotionRange(cutMs - 1, cutMs);
                left.setTextAnimZonePct(0.5f, 0f);
            } else {
                left.setTextAnimZonePct(0f, 0f);
            }
            return;
        }
        left.setTimeRange(start, cutMs);
        zones(left, in, 0, cutMs - from);
    }

    /** The exit was over before the cut: the right half stays gone. */
    private static void goneBy(TextOverlayItem right, long cutMs) {
        right.setMotionRange(cutMs, cutMs + 1);
        right.setTextAnimZonePct(0f, 0.5f);
    }

    /** The entrance and exit take the time they took, as fractions of the new span (at most half of it each). */
    private static void zones(TextOverlayItem o, long inMs, long outMs, long spanMs) {
        o.setTextAnimZonePct(inMs / (float) Math.max(1, spanMs), outMs / (float) Math.max(1, spanMs));
    }

    /** As {@link #cut(TextOverlayItem, long, long, String)}, for a sprite: its frames and recorded motion carry on too. */
    @Nullable
    public static SpriteOverlayItem cut(@NonNull SpriteOverlayItem item, long cutMs, long projectMs, @NonNull String newId) {
        final long start = item.getStartMs(), end = item.getEndMs();
        if (cutMs <= start || cutMs >= endOf(end, cutMs, projectMs)) return null;
        final long front = cutMs - start;
        final SpriteOverlayItem right = item.copyWithNewId(newId);
        right.setLayerId(item.getLayerId());
        item.setTimeRange(start, cutMs);
        item.setFadeOutMs(0);
        right.placeTimeRange(cutMs, end);
        right.carryOnFrom(front);
        right.getKeyframes().shiftAll(-front);
        shiftBend(right.getMesh(), -front);
        right.setFadeInMs(0);
        return right;
    }

    /** Every track of a bend: the pins, and how far forward the pieces and handles sit. */
    public static void shiftBend(@Nullable MeshWarpSpec m, long byMs) {
        if (m == null || byMs == 0) return;
        for (MeshPoseTrack t : new MeshPoseTrack[]{m.track(), m.groupZTrackOrNull(), m.handleZTrackOrNull()})
            if (t != null) t.shiftAll(byMs);
    }
}
