package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link ItemOps} on the real objects: a picture-in-picture ({@link Clip} on a lane) and a sound clip
 * ({@link AudioClip}). The ONE place a trim handle, a trim button, a cut and their undo write a lane object's start
 * and source stretch (STU-8 C-1).
 *
 * <p>A picture-in-picture's motion keys are timed on the project's clock, so a trim or a cut leaves them alone: the
 * picture is where it was at every moment. Volume, opacity and pan keys are timed from the object's own start, so
 * they are re-timed here ({@link ItemOps#keysAfterTrim}, {@link ItemOps#keysAfterCut}, {@link ItemOps#keysMoved}):
 * a dip, a fade or a swing to one side stays on the moment it was put on.</p>
 */
public final class ItemOpsBind {
    private ItemOpsBind() {}

    /** The shortest a handle may make a lane object, in timeline milliseconds (the handles' rule since the lane model). */
    public static final long MIN_LEN_MS = 500;

    /**
     * The shortest a SOUND may be made: one breath, one click, one "um" is far under half a second, and a cut there is
     * the point of editing sound (W1-P014). Pictures keep {@link #MIN_LEN_MS}.
     */
    public static final long SOUND_MIN_LEN_MS = 50;

    // ── picture-in-picture ──────────────────────────────────────────────────────────────────────────────────────────

    @NonNull
    public static ItemOps.Window of(@NonNull Clip c) {
        return new ItemOps.Window(c.getOverlayStartMs(), c.getInPointMs(), c.getOutPointMs(),
                c.getSpeedMultiplier(), c.getSourceDurationMs(), c.isImageClip());
    }

    /**
     * A picture-in-picture's timing, the curves that are timed from its own start (volume, opacity, pan) and its
     * two edge fades, to put back exactly (a cancelled drag, undo). Its motion keys are on the project's clock and
     * are not part of this.
     */
    public static final class PipState {
        @NonNull public final ItemOps.Window window;
        @NonNull final ItemOps.Keys volume, opacity, pan;
        final long fadeInMs, fadeOutMs;
        /** The sound cards as they were, for their keys (EQ-1b); null = no cards. */
        @Nullable com.fadcam.ui.faditor.audio.fx.AudioFxStack fx;
        /** For its bend, whose keys are counted from its own start too. */
        ClipKeys all;

        PipState(@NonNull ItemOps.Window window, @NonNull ItemOps.Keys volume, @NonNull ItemOps.Keys opacity,
                 @NonNull ItemOps.Keys pan, long fadeInMs, long fadeOutMs) {
            this.window = window;
            this.volume = volume;
            this.opacity = opacity;
            this.pan = pan;
            this.fadeInMs = fadeInMs;
            this.fadeOutMs = fadeOutMs;
        }

        public boolean sameAs(@NonNull PipState o) {
            return window.startMs == o.window.startMs && window.inMs == o.window.inMs && window.outMs == o.window.outMs
                    && same(volume, o.volume) && same(opacity, o.opacity) && same(pan, o.pan)
                    && fadeInMs == o.fadeInMs && fadeOutMs == o.fadeOutMs;
        }
    }

    @NonNull
    public static PipState state(@NonNull Clip c) {
        PipState s = new PipState(of(c), volumeKeys(c), opacityKeys(c), panKeys(c), c.getMasterFadeInMs(),
                c.getMasterFadeOutMs());
        s.fx = cards(c);
        s.all = ClipKeys.of(c);
        return s;
    }

    /** Put a state back exactly as it was read. */
    public static void restore(@NonNull Clip c, @NonNull PipState s) {
        writeTiming(c, s.window);
        setVolumeKeys(c, s.volume);
        setOpacityKeys(c, s.opacity);
        setPanKeys(c, s.pan);
        cardKeys(c, s.fx, 0);
        s.all.moveBend(c, 1d, 0);
        c.setMasterFadeInMs(s.fadeInMs);
        c.setMasterFadeOutMs(s.fadeOutMs);
    }

    /**
     * Trim a picture-in-picture to {@code w}, starting from {@code from} (its state when the drag began). Its volume
     * and opacity curves keep their place against the footage when the front moves.
     */
    public static void trim(@NonNull Clip c, @NonNull PipState from, @NonNull ItemOps.Window w) {
        writeTiming(c, w);
        long front = w.startMs - from.window.startMs;
        setVolumeKeys(c, ItemOps.keysMoved(from.volume, front));
        setOpacityKeys(c, ItemOps.keysMoved(from.opacity, front));
        setPanKeys(c, ItemOps.keysMoved(from.pan, front));
        cardKeys(c, from.fx, front);
        from.all.moveBend(c, 1d, front);
    }

    /**
     * Cut a picture-in-picture at {@code cutMs} on the timeline. {@code c} becomes the left piece; the right piece is
     * returned, a full copy (same lane, effects, mask, motion) that starts where the left one ends and carries on in
     * the film from there. The seam gets no fade: the left piece keeps the fade-in, the right piece the fade-out.
     *
     * @return the right piece, not yet added to the timeline; {@code null} when the cut is not inside the clip
     */
    @Nullable
    public static Clip cut(@NonNull Clip c, long cutMs, @NonNull String rightId) {
        ItemOps.Window[] h = ItemOps.splitAt(of(c), cutMs, 1);
        if (h == null) return null;
        // COPY FIRST, then give each piece its stretch. Cutting the left piece's end first and copying it afterwards
        // handed the right piece an end equal to its start: it collapsed to a millisecond and everything after the
        // playhead was gone (owner 12-13).
        Clip right = new Clip(c, rightId);
        writeTiming(c, h[0]);
        writeTiming(right, h[1]);
        long leftLen = h[0].lengthMs();
        setVolumeKeys(right, ItemOps.keysAfterCut(volumeKeys(right), leftLen));
        setOpacityKeys(right, ItemOps.keysAfterCut(opacityKeys(right), leftLen));
        setPanKeys(right, ItemOps.keysAfterCut(panKeys(right), leftLen));
        cardKeys(right, cards(right), leftLen);
        ClipKeys.of(right).moveBend(right, 1d, leftLen);
        c.setMasterFadeOutMs(0);
        right.setMasterFadeInMs(0);
        return right;
    }

    /** Both ends go in together: one setter alone clamps against the other end's old value. */
    private static void writeTiming(@NonNull Clip c, @NonNull ItemOps.Window w) {
        c.setOutPointMs(c.getSourceDurationMs());
        c.setInPointMs(w.inMs);
        c.setOutPointMs(w.outMs);
        c.setOverlayStartMs(w.startMs);
    }

    @NonNull
    static ItemOps.Keys volumeKeys(@NonNull Clip c) {
        List<? extends VolumeKeyframe> src = c.getVolumeKeyframes();
        long[] t = new long[src.size()];
        float[] v = new float[src.size()];
        for (int i = 0; i < t.length; i++) { t[i] = src.get(i).timeMs; v[i] = src.get(i).volume; }
        return new ItemOps.Keys(t, v);
    }

    static void setVolumeKeys(@NonNull Clip c, @NonNull ItemOps.Keys k) {
        if (k.timeMs.length == 0 && !c.hasVolumeKeyframes()) return;
        List<Clip.VolumeKeyframe> out = new ArrayList<>(k.timeMs.length);
        for (int i = 0; i < k.timeMs.length; i++) out.add(new Clip.VolumeKeyframe(k.timeMs[i], k.value[i]));
        c.setVolumeKeyframes(out);
    }

    @NonNull
    static ItemOps.Keys opacityKeys(@NonNull Clip c) {
        List<Clip.OpacityKeyframe> src = c.getOpacityKeyframes();
        long[] t = new long[src.size()];
        float[] v = new float[src.size()];
        for (int i = 0; i < t.length; i++) { t[i] = src.get(i).timeMs; v[i] = src.get(i).opacity; }
        return new ItemOps.Keys(t, v);
    }

    static void setOpacityKeys(@NonNull Clip c, @NonNull ItemOps.Keys k) {
        if (k.timeMs.length == 0 && !c.hasOpacityKeyframes()) return;
        List<Clip.OpacityKeyframe> out = new ArrayList<>(k.timeMs.length);
        for (int i = 0; i < k.timeMs.length; i++) out.add(new Clip.OpacityKeyframe(k.timeMs[i], k.value[i]));
        c.setOpacityKeyframes(out);
    }

    @NonNull
    static ItemOps.Keys panKeys(@NonNull AudioParams p) {
        java.util.SortedMap<Long, Float> src = p.getPanKeys();
        long[] t = new long[src.size()];
        float[] v = new float[src.size()];
        int i = 0;
        for (java.util.Map.Entry<Long, Float> e : src.entrySet()) { t[i] = e.getKey(); v[i] = e.getValue(); i++; }
        return new ItemOps.Keys(t, v);
    }

    static void setPanKeys(@NonNull AudioParams p, @NonNull ItemOps.Keys k) {
        if (k.timeMs.length == 0 && !p.hasPanKeys()) return;
        java.util.TreeMap<Long, Float> out = new java.util.TreeMap<>();
        for (int i = 0; i < k.timeMs.length; i++) out.put(k.timeMs[i], k.value[i]);
        p.setPanKeys(out);
    }

    /** A copy of the clip's sound cards when any has keys; null otherwise. */
    @Nullable
    static com.fadcam.ui.faditor.audio.fx.AudioFxStack cards(@NonNull AudioParams p) {
        com.fadcam.ui.faditor.audio.fx.AudioFxStack s = p.getAudioFx();
        return s == null || !s.hasKeys() ? null : s.copy();
    }

    /** The cards' keys as they were in {@code from}, moved with the clip's front, so they keep their place on the sound. */
    private static void cardKeys(@NonNull AudioParams p, @Nullable com.fadcam.ui.faditor.audio.fx.AudioFxStack from, long front) {
        cardKeys(p, from, 1d, front);
    }

    static void cardKeys(@NonNull AudioParams p, @Nullable com.fadcam.ui.faditor.audio.fx.AudioFxStack from, double ratio, long front) {
        com.fadcam.ui.faditor.audio.fx.AudioFxStack s = p.getAudioFx();
        if (from == null || s == null) return;
        s.takeKeys(from);
        s.retimeKeys(ratio);
        s.moveKeys(front);
    }

    private static boolean same(@NonNull ItemOps.Keys a, @NonNull ItemOps.Keys b) {
        return java.util.Arrays.equals(a.timeMs, b.timeMs) && java.util.Arrays.equals(a.value, b.value);
    }

    // ── sound clip ──────────────────────────────────────────────────────────────────────────────────────────────────

    @NonNull
    public static ItemOps.Window of(@NonNull AudioClip a) {
        // STU-8p: a sound clip's own speed, so a cut or a trim lands on the same sound at any speed.
        return new ItemOps.Window(a.getOffsetMs(), a.getInPointMs(), a.getOutPointMs(), a.getSpeed(),
                a.getSourceDurationMs(), false);
    }

    /** A sound clip's timing, volume curve and pan curve, to put back exactly (a cancelled drag, undo). */
    public static final class SoundState {
        @NonNull public final ItemOps.Window window;
        @NonNull public final ItemOps.Keys keys;
        @NonNull final ItemOps.Keys pan;
        @Nullable com.fadcam.ui.faditor.audio.fx.AudioFxStack fx;

        SoundState(@NonNull ItemOps.Window window, @NonNull ItemOps.Keys keys, @NonNull ItemOps.Keys pan) {
            this.window = window;
            this.keys = keys;
            this.pan = pan;
        }

        public boolean sameAs(@NonNull SoundState o) {
            return window.startMs == o.window.startMs && window.inMs == o.window.inMs && window.outMs == o.window.outMs
                    && same(keys, o.keys) && same(pan, o.pan);
        }
    }

    @NonNull
    public static SoundState state(@NonNull AudioClip a) {
        SoundState s = new SoundState(of(a), keys(a), panKeys(a));
        s.fx = cards(a);
        return s;
    }

    /** Put a state back exactly as it was read. */
    public static void restore(@NonNull AudioClip a, @NonNull SoundState s) {
        writeTiming(a, s.window);
        setKeys(a, s.keys);
        setPanKeys(a, s.pan);
        cardKeys(a, s.fx, 0);
    }

    /**
     * Trim a sound clip to {@code w}, starting from {@code from} (its state when the drag began, or now for a button).
     * The volume curve follows: dips stay on their sound, fades stay on the edges.
     */
    public static void trim(@NonNull AudioClip a, @NonNull SoundState from, @NonNull ItemOps.Window w) {
        writeTiming(a, w);
        long front = w.startMs - from.window.startMs;
        setKeys(a, ItemOps.keysAfterTrim(from.keys, from.window.lengthMs(), front, w.lengthMs()));
        setPanKeys(a, ItemOps.keysMoved(from.pan, front));
        cardKeys(a, from.fx, front);
    }

    /**
     * The sound clip's speed has changed (it was {@code oldSpeed} when {@code from} was read): its volume, pan and card
     * keys stay on the sound they were put on, and a curve that ended on the clip's end (a fade-out) still does.
     */
    public static void followSpeed(@NonNull AudioClip a, @NonNull SoundState from, float oldSpeed) {
        final double ratio = SpeedSpan.ratio(oldSpeed, a.getSpeed());
        ItemOps.Keys k = ItemOps.keysScaled(from.keys, ratio);
        final int last = k.timeMs.length - 1;
        if (last >= 0 && from.keys.timeMs[last] == SpeedSpan.editor(oldSpeed, a.getOutPointMs() - a.getInPointMs())) {
            k = new ItemOps.Keys(k.timeMs.clone(), k.value);
            k.timeMs[last] = a.getTrimmedDurationMs();
        }
        setKeys(a, k);
        setPanKeys(a, ItemOps.keysScaled(from.pan, ratio));
        cardKeys(a, from.fx, ratio, 0);
    }

    /** The keys alone, as they were read: Undo of a speed change. */
    public static void restoreKeys(@NonNull AudioClip a, @NonNull SoundState s) {
        setKeys(a, s.keys);
        setPanKeys(a, s.pan);
        cardKeys(a, s.fx, 0);
    }

    /**
     * Cut a sound clip at {@code cutMs} on the timeline into two NEW clips (the original is left untouched, which is
     * what its undo step expects).
     *
     * @return {left, right}, neither added to the timeline; {@code null} when the cut is outside the clip or would
     *         leave a piece shorter than {@code minLenMs}
     */
    @Nullable
    public static AudioClip[] cut(@NonNull AudioClip a, long cutMs, long minLenMs) {
        ItemOps.Window[] h = ItemOps.splitAt(of(a), cutMs, minLenMs);
        if (h == null) return null;
        ItemOps.Keys k = keys(a);
        AudioClip left = new AudioClip(a);
        AudioClip right = new AudioClip(a);
        writeTiming(left, h[0]);
        writeTiming(right, h[1]);
        setKeys(right, ItemOps.keysAfterCut(k, h[0].lengthMs()));
        setPanKeys(right, ItemOps.keysAfterCut(panKeys(a), h[0].lengthMs()));
        cardKeys(right, cards(a), h[0].lengthMs());
        return new AudioClip[] {left, right};
    }

    private static void writeTiming(@NonNull AudioClip a, @NonNull ItemOps.Window w) {
        a.setInPointMs(w.inMs);
        a.setOutPointMs(w.outMs);
        a.setOffsetMs(w.startMs);
    }

    @NonNull
    private static ItemOps.Keys keys(@NonNull AudioClip a) {
        List<AudioClip.VolumeKeyframe> src = a.getVolumeKeyframes();
        long[] t = new long[src.size()];
        float[] v = new float[src.size()];
        for (int i = 0; i < t.length; i++) { t[i] = src.get(i).timeMs; v[i] = src.get(i).volume; }
        return new ItemOps.Keys(t, v);
    }

    private static void setKeys(@NonNull AudioClip a, @NonNull ItemOps.Keys k) {
        List<AudioClip.VolumeKeyframe> out = new ArrayList<>(k.timeMs.length);
        for (int i = 0; i < k.timeMs.length; i++) out.add(new AudioClip.VolumeKeyframe(k.timeMs[i], k.value[i]));
        a.setVolumeKeyframes(out);
    }
}
