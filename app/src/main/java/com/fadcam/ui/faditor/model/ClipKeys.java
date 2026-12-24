package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshPoseTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * A film clip's keyframes stay on the footage they were put on. The ONE place that re-times everything a clip keeps
 * counted from its own start (opacity, volume, pan, the picture's move, its bend, the sound cards, the caption look) when
 * its start in the footage or its speed changes: a split, a cut into pieces, a front trim, a speed change.
 *
 * <p>Use: take the keys as they are ({@link #of}), change the clip, then {@link #follow} it. {@link #restore} puts them
 * back exactly (Undo). Following always reads the keys taken, never the clip's own, so a slider that calls it at every
 * step does not wear the keys down.</p>
 *
 * <p>A key that lands before the new start: the move and the bend keep it (their clocks stop at 0, so it still shapes
 * what follows and trimming back out returns it); the others, which are stored from 0 up, get one key at the start with
 * the height the curve had there ({@link ItemOps#keysMoved}).</p>
 */
public final class ClipKeys {
    private final long inMs, outMs;
    private final float speed;
    private final ItemOps.Keys volume, opacity, pan;
    @Nullable private final AudioFxStack cards;
    @Nullable private final KeyframeSet spine;
    @Nullable private final MeshPoseTrack bend, bendGroupZ, bendHandleZ;
    private final List<Clip.CaptionStyleKeyframe> looks = new ArrayList<>();
    @NonNull private final String look;
    /** Keys on the project's clock, and the place on it they are counted from here; -1 = leave them alone. */
    private final long clock;
    private final boolean film;
    @Nullable private final KeyframeSet place, effects, masks;
    @NonNull private final com.fadcam.ui.faditor.motion.ShutterKeys shutter;

    private ClipKeys(@NonNull Clip c, long inMs, long outMs, float speed) {
        this.inMs = inMs;
        this.outMs = outMs;
        this.speed = speed > 0f ? speed : 1f;
        volume = ItemOpsBind.volumeKeys(c);
        opacity = ItemOpsBind.opacityKeys(c);
        pan = ItemOpsBind.panKeys(c);
        cards = ItemOpsBind.cards(c);
        spine = c.getSpineTransform() == null ? null : c.getSpineTransform().copy();
        MeshWarpSpec m = c.getMesh();
        bend = m == null || m.track() == null ? null : m.track().copy();
        bendGroupZ = m == null || m.groupZTrackOrNull() == null ? null : m.groupZTrackOrNull().copy();
        bendHandleZ = m == null || m.handleZTrackOrNull() == null ? null : m.handleZTrackOrNull().copy();
        for (Clip.CaptionStyleKeyframe k : c.getCaptionStyleKeyframes()) looks.add(new Clip.CaptionStyleKeyframe(k.timeMs, k.styleId));
        look = c.getCaptionStyleId();
        film = !c.isOverlayClip();
        clock = film ? c.getKeyClockMs() : c.getOverlayStartMs();
        place = c.getOverlayTransform() == null ? null : c.getOverlayTransform().copy();
        effects = c.getFx() == null || c.getFx().keys == null ? null : c.getFx().keys.copy();
        masks = c.getCompositing() == null || c.getCompositing().maskKeys == null ? null : c.getCompositing().maskKeys.copy();
        shutter = c.getRigidMotionShutterKeys();
    }

    /** The clip's keys, and the stretch of footage and speed they are counted against now. */
    @NonNull
    public static ClipKeys of(@NonNull Clip c) {
        return new ClipKeys(c, c.getInPointMs(), c.getOutPointMs(), c.getSpeedMultiplier());
    }

    /** The clip's keys, for a clip whose stretch or speed has already been changed: they are counted against these. */
    @NonNull
    public static ClipKeys of(@NonNull Clip c, long inMs, long outMs, float speed) {
        return new ClipKeys(c, inMs, outMs, speed);
    }

    /** Put these keys on the clip, each on the moment of the footage it was taken from. */
    public void follow(@NonNull Clip c) {
        final float now = c.getSpeedMultiplier();
        final double ratio = SpeedSpan.ratio(speed, now);                  // a moment that was at t is at t * ratio
        final long front = c.getInPointMs() - inMs;                    // footage ms the front moved
        final long frontAt = front < 0 ? -SpeedSpan.editor(now, -front) : SpeedSpan.editor(now, front);
        ItemOpsBind.setVolumeKeys(c, ItemOps.keysMoved(ItemOps.keysScaled(volume, ratio), frontAt));
        ItemOpsBind.setOpacityKeys(c, ItemOps.keysMoved(ItemOps.keysScaled(opacity, ratio), frontAt));
        ItemOpsBind.setPanKeys(c, ItemOps.keysMoved(ItemOps.keysScaled(pan, ratio), frontAt));
        ItemOpsBind.cardKeys(c, cards, ratio, frontAt);
        if (spine != null) {
            KeyframeSet s = spine.copy();
            if (ratio != 1d) {
                for (KeyframeTrack t : s.tracks()) for (Keyframe k : t.keyframes) k.timeMs = Math.round(k.timeMs * ratio);
            }
            s.shiftAll(-frontAt);
            c.setSpineTransform(s);
        }
        moveBend(c, ratio, frontAt);
        followLooks(c, front);
        // A picture-in-picture's front moves on the timeline with its footage, so there only the speed counts.
        if (clock >= 0) writeClockKeys(c, ratio, film ? -frontAt : 0);
    }

    private void writeClockKeys(@NonNull Clip c, double ratio, long byMs) {
        if (place != null) c.setOverlayTransform(KeyRide.retimed(place, clock, ratio, byMs));
        if (effects != null && c.getFx() != null) c.getFx().keys = KeyRide.retimed(effects, clock, ratio, byMs);
        if (masks != null && c.getCompositing() != null) c.getCompositing().maskKeys = KeyRide.retimed(masks, clock, ratio, byMs);
        c.setRigidMotionShutterKeys(KeyRide.retimed(shutter, clock, ratio, byMs));
        if (film) c.setKeyClockMs(clock);   // Timeline.syncFilmKeys takes them on to where the clip now stands
    }

    /** The bend's keys alone (a picture-in-picture: its move is timed on the project's clock and stays). */
    void moveBend(@NonNull Clip c, double ratio, long frontAt) {
        MeshWarpSpec m = c.getMesh();
        if (m == null) return;
        if (bend != null) m.setTrack(moved(bend, ratio, frontAt));
        if (bendGroupZ != null) m.setGroupZTrack(moved(bendGroupZ, ratio, frontAt));
        if (bendHandleZ != null) m.setHandleZTrack(moved(bendHandleZ, ratio, frontAt));
    }

    /** Caption looks are counted in the footage's own time, so a speed change leaves them; each holds until the next. */
    private void followLooks(@NonNull Clip c, long front) {
        if (looks.isEmpty()) return;
        List<Clip.CaptionStyleKeyframe> out = new ArrayList<>();
        Clip.CaptionStyleKeyframe held = null;
        for (Clip.CaptionStyleKeyframe k : looks) {
            long t = k.timeMs - front;
            if (t <= 0) held = new Clip.CaptionStyleKeyframe(0, k.styleId);
            else out.add(new Clip.CaptionStyleKeyframe(t, k.styleId));
        }
        if (held != null) out.add(0, held);
        c.setCaptionStyleKeyframes(out);
    }

    @NonNull
    private static MeshPoseTrack moved(@NonNull MeshPoseTrack from, double ratio, long frontAt) {
        MeshPoseTrack t = from.copy();
        t.scaleAll(ratio);
        t.shiftAll(-frontAt);
        return t;
    }

    /** Put the keys back exactly as they were taken. The clip's stretch and speed are the caller's. */
    public void restore(@NonNull Clip c) {
        ItemOpsBind.setVolumeKeys(c, volume);
        ItemOpsBind.setOpacityKeys(c, opacity);
        ItemOpsBind.setPanKeys(c, pan);
        ItemOpsBind.cardKeys(c, cards, 1d, 0);
        if (spine != null) c.setSpineTransform(spine.copy());
        moveBend(c, 1d, 0);
        c.setCaptionStyleKeyframes(looks);
        c.setCaptionStyleId(look);
        if (clock >= 0) writeClockKeys(c, 1d, 0);
    }

    /**
     * {@code piece} is a copy of {@code whole} that now shows only a part of its footage: its keys carry on where the
     * whole had them, and only an end it shares with the whole keeps that end's fade.
     */
    public static void piece(@NonNull Clip whole, @NonNull Clip piece) {
        of(whole).follow(piece);
        if (piece.getInPointMs() > whole.getInPointMs()) piece.setMasterFadeInMs(0);
        if (piece.getOutPointMs() < whole.getOutPointMs()) piece.setMasterFadeOutMs(0);
    }

    /**
     * The other way round: {@code left} has just been given the footage of {@code right} as well (a healed split). Up to
     * the old cut it keeps its own keys, after it the right one's; the key a split puts at the right half's start is
     * dropped where the curve passes through it anyway.
     */
    public static void join(@NonNull Clip left, @NonNull Clip right) {
        final long cutAtMs = SpeedSpan.editor(left.getSpeedMultiplier(), right.getInPointMs() - left.getInPointMs());
        ItemOpsBind.setVolumeKeys(left, ItemOps.keysJoined(ItemOpsBind.volumeKeys(left), ItemOpsBind.volumeKeys(right), cutAtMs));
        ItemOpsBind.setOpacityKeys(left, ItemOps.keysJoined(ItemOpsBind.opacityKeys(left), ItemOpsBind.opacityKeys(right), cutAtMs));
        ItemOpsBind.setPanKeys(left, ItemOps.keysJoined(ItemOpsBind.panKeys(left), ItemOpsBind.panKeys(right), cutAtMs));
        KeyframeSet ls = left.getSpineTransform(), rs = right.getSpineTransform();
        if (rs != null) {
            KeyframeSet out = ls == null ? new KeyframeSet() : ls.copy();
            for (KeyframeTrack t : rs.tracks()) {
                KeyframeTrack o = out.getOrCreate(t.property);
                o.keyframes.removeIf(k -> k.timeMs > cutAtMs);
                for (Keyframe k : t.copy().keyframes) {
                    if (k.timeMs < 0 || (k.timeMs == 0 && !o.keyframes.isEmpty() && o.keyframes.get(o.keyframes.size() - 1).timeMs == cutAtMs)) continue;
                    k.timeMs += cutAtMs;
                    o.keyframes.add(k);
                }
            }
            left.setSpineTransform(out);
        }
        MeshWarpSpec lm = left.getMesh(), rm = right.getMesh();
        if (lm != null && rm != null && lm.track() != null && rm.track() != null) lm.track().joinAfter(rm.track(), cutAtMs);
        if (!right.getCaptionStyleKeyframes().isEmpty()) {
            final long film = right.getInPointMs() - left.getInPointMs();
            List<Clip.CaptionStyleKeyframe> looks = new ArrayList<>(left.getCaptionStyleKeyframes());
            looks.removeIf(k -> k.timeMs > film);
            for (Clip.CaptionStyleKeyframe k : right.getCaptionStyleKeyframes()) {
                boolean carriedOver = k.timeMs <= 0 && !looks.isEmpty() && looks.get(looks.size() - 1).styleId.equals(k.styleId);
                if (!carriedOver) looks.add(new Clip.CaptionStyleKeyframe(k.timeMs + film, k.styleId));
            }
            left.setCaptionStyleKeyframes(looks);
        }
        left.setMasterFadeOutMs(right.getMasterFadeOutMs());
    }
}
