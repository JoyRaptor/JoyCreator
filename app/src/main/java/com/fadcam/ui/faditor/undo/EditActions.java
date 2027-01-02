package com.fadcam.ui.faditor.undo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.fx.ClipGrade;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

/**
 * Everything done to a project that can be taken back, each with what it was and what it became. They work on the project
 * itself; the editor shows the result afterwards. Their words stand in the history and in the note after an undo.
 */
public final class EditActions {

    private EditActions() {}

    /** One thing that had one value and got another. */
    private abstract static class Change<T> implements EditAction {
        private final T was, now;
        private final String words;

        Change(T was, T now, String words) {
            this.was = was;
            this.now = now;
            this.words = words;
        }

        abstract void put(T value);

        @Override public final void execute() { put(now); }
        @Override public final void undo() { put(was); }
        @NonNull @Override public final String getDescription() { return words; }
    }

    // ── a clip ──

    /** Trim change (in-point and/or out-point). */
    public static final class TrimAction implements EditAction {
        private final Clip clip;
        private final long oldIn, oldOut, newIn, newOut;
        /**
         * The timeline this clip lives on, so undo/redo can RIPPLE its riders.
         *
         * <p>Changing a clip's length moves the start of every clip after it, and anything
         * anchored to those clips has to move with them or it desynchronises from the words and
         * pictures it was placed against. Every interactive structural edit already brackets
         * itself with {@code beginStructuralEdit}/{@code endStructuralEdit} to do exactly that —
         * but the UNDO of a trim did not, because this action only ever held the Clip and had no
         * way to reach the timeline. So a trim moved the riders and undoing it left them where
         * the trim had put them, which is worse than never moving them: the project silently
         * drifts further out of sync with every undo.</p>
         *
         * <p>Nullable so older call sites keep compiling and simply behave as before.</p>
         */
        @Nullable private final Timeline timeline;

        public TrimAction(@NonNull Clip clip,
                          long oldIn, long oldOut,
                          long newIn, long newOut) {
            this(null, clip, oldIn, oldOut, newIn, newOut);
        }

        public TrimAction(@Nullable Timeline timeline, @NonNull Clip clip,
                          long oldIn, long oldOut,
                          long newIn, long newOut) {
            this.timeline = timeline;
            this.clip = clip;
            this.oldIn = oldIn;
            this.oldOut = oldOut;
            this.newIn = newIn;
            this.newOut = newOut;
            // The drag has written its new ends by now, but not touched the keys: they are still counted from the old start.
            this.keysBefore = com.fadcam.ui.faditor.model.ClipKeys.of(clip, oldIn, oldOut, clip.getSpeedMultiplier());
        }

        /** The clip's keys before the trim: they keep their place on the footage, and Undo gives them back exactly. */
        private final com.fadcam.ui.faditor.model.ClipKeys keysBefore;

        /** The trim itself is on the clip already (a drag writes it live): move its keys to match. */
        public void followKeys() { keysBefore.follow(clip); }

        /** Apply a bounds change and carry the riders with it, as the live edit paths do. */
        private void retrim(long in, long out) {
            if (timeline == null) {
                clip.setInPointMs(in);
                clip.setOutPointMs(out);
                return;
            }
            // beginStructural, not captureClipStarts: the editor already brackets undo and redo
            // wholesale, and two brackets each applying the same delta move a rider TWICE — as far
            // wrong as never moving it. The depth count makes this inner pair a no-op when nested,
            // while keeping the action correct when the AI or a script runs it with no editor.
            java.util.Map<String, Long> before = timeline.beginStructural();
            clip.setInPointMs(in);
            clip.setOutPointMs(out);
            timeline.endStructural(before);
        }

        @Override public void execute() { retrim(newIn, newOut); keysBefore.follow(clip); }
        @Override public void undo() { retrim(oldIn, oldOut); keysBefore.restore(clip); }
        /**
         * Shown to the user now (the undo toast and the history popup), so it reads in clock time
         * rather than raw milliseconds. Says which EDGE moved and by how much, because that is what
         * someone scanning their history is actually trying to recognise.
         */
        @NonNull @Override public String getDescription() {
            boolean inMoved = oldIn != newIn, outMoved = oldOut != newOut;
            if (inMoved && !outMoved) {
                return "Trim start " + com.fadcam.ui.faditor.util.TimeFormatter.formatAuto(oldIn)
                        + " → " + com.fadcam.ui.faditor.util.TimeFormatter.formatAuto(newIn);
            }
            if (outMoved && !inMoved) {
                return "Trim end " + com.fadcam.ui.faditor.util.TimeFormatter.formatAuto(oldOut)
                        + " → " + com.fadcam.ui.faditor.util.TimeFormatter.formatAuto(newOut);
            }
            return "Trim " + com.fadcam.ui.faditor.util.TimeFormatter.formatAuto(newIn) + "–"
                    + com.fadcam.ui.faditor.util.TimeFormatter.formatAuto(newOut);
        }
    }

    public static final class VolumeAction extends Change<Float> {
        private final Clip clip;

        public VolumeAction(@NonNull Clip clip, float was, float now) {
            super(was, now, "Volume " + was + " → " + now);
            this.clip = clip;
        }

        @Override void put(Float level) { clip.setVolumeLevel(level); }
    }

    /** Speed multiplier change. */
    public static final class SpeedAction implements EditAction {
        private final Clip clip;
        private final float oldSpeed, newSpeed;
        /** The timeline this clip lives on, so undo/redo can RIPPLE its riders. See TrimAction. */
        @Nullable private final Timeline timeline;

        public SpeedAction(@NonNull Clip clip, float oldSpeed, float newSpeed) {
            this(null, clip, oldSpeed, newSpeed);
        }

        public SpeedAction(@Nullable Timeline timeline, @NonNull Clip clip,
                           float oldSpeed, float newSpeed) {
            this.timeline = timeline;
            this.clip = clip;
            this.oldSpeed = oldSpeed;
            this.newSpeed = newSpeed;
            this.keysBefore = com.fadcam.ui.faditor.model.ClipKeys.of(clip, clip.getInPointMs(), clip.getOutPointMs(), oldSpeed);
        }

        private final com.fadcam.ui.faditor.model.ClipKeys keysBefore;

        /** Apply a speed change and carry the riders with it, as the live edit paths do. */
        private void apply(float speed) {
            if (timeline == null) {
                clip.setSpeedMultiplier(speed);
                return;
            }
            java.util.Map<String, Long> before = timeline.beginStructural();
            clip.setSpeedMultiplier(speed);
            timeline.endStructural(before);
        }

        @Override public void execute() { apply(newSpeed); keysBefore.follow(clip); }
        @Override public void undo() { apply(oldSpeed); keysBefore.restore(clip); }
        @NonNull @Override public String getDescription() {
            return "Speed " + oldSpeed + "x → " + newSpeed + "x";
        }
    }

    /** A sound clip's own speed (STU-8p): one undo step; its length follows (span / speed). */
    public static final class AudioSpeedAction implements EditAction {
        private final AudioClip clip;
        private final float oldSpeed, newSpeed;

        private final com.fadcam.ui.faditor.model.ItemOpsBind.SoundState keysBefore;

        public AudioSpeedAction(@NonNull AudioClip clip, float oldSpeed, float newSpeed) {
            this(clip, oldSpeed, newSpeed, com.fadcam.ui.faditor.model.ItemOpsBind.state(clip));
        }

        /** @param keysBefore the sound as it was at {@code oldSpeed}: its keys stay on the sound they were put on */
        public AudioSpeedAction(@NonNull AudioClip clip, float oldSpeed, float newSpeed,
                                @NonNull com.fadcam.ui.faditor.model.ItemOpsBind.SoundState keysBefore) {
            this.keysBefore = keysBefore;
            this.clip = clip;
            this.oldSpeed = oldSpeed;
            this.newSpeed = newSpeed;
        }

        @Override public void execute() {
            clip.setSpeed(newSpeed);
            com.fadcam.ui.faditor.model.ItemOpsBind.followSpeed(clip, keysBefore, oldSpeed);
        }
        @Override public void undo() {
            clip.setSpeed(oldSpeed);
            com.fadcam.ui.faditor.model.ItemOpsBind.restoreKeys(clip, keysBefore);
        }
        @NonNull @Override public String getDescription() {
            return "Sound speed " + oldSpeed + "x → " + newSpeed + "x";
        }
    }

    /** A turn, made before the clip is turned. */
    public static final class RotateAction extends Change<Integer> {
        private final Clip clip;
        private final int was;
        private final String crop;
        private final float[] sides;

        public RotateAction(@NonNull Clip clip, int was, int now) {
            super(was, now, "Rotate " + was + "° → " + now + "°");
            this.clip = clip;
            this.was = was;
            crop = clip.getCropPreset();
            sides = new float[]{clip.getCropLeft(), clip.getCropTop(), clip.getCropRight(), clip.getCropBottom()};
        }

        @Override void put(Integer degrees) {
            clip.turnTo(degrees);
            if (degrees != was) return;
            clip.setCustomCropBounds(sides[0], sides[1], sides[2], sides[3]);   // to the last digit as it was
            clip.setCropPreset(crop);
        }
    }

    /**
     * Generic before/after action driven by two {@link Runnable}s. Lets callers
     * wire undo for property changes that span multiple model types (e.g. a caption
     * change that may target a Clip OR an AudioClip) without a bespoke class each.
     * The runnables must ONLY restore model data — the editor refreshes the UI after
     * undo/redo via refreshEditorAfterUndoRedo().
     */
    public static final class LambdaAction implements EditAction {
        private final String description;
        private final Runnable redo, undo;

        public LambdaAction(@NonNull String description,
                            @NonNull Runnable redo, @NonNull Runnable undo) {
            this.description = description;
            this.redo = redo;
            this.undo = undo;
        }

        @Override public void execute() { redo.run(); }
        @Override public void undo() { undo.run(); }
        @NonNull @Override public String getDescription() { return description; }
    }

    /** Color-grade / filter change: the clip's colours before → after, in both places they can be ({@link ClipGrade}). */
    public static final class EffectStackAction implements EditAction {
        private final Clip clip;
        private final ClipGrade.State before, after;
        private final java.util.function.BiConsumer<Clip, ClipGrade.State> putBack;

        public EffectStackAction(@NonNull Clip clip, @NonNull ClipGrade.State before, @NonNull ClipGrade.State after,
                                 @NonNull java.util.function.BiConsumer<Clip, ClipGrade.State> putBack) {
            this.clip = clip;
            this.before = before;
            this.after = after;
            this.putBack = putBack;
        }

        @Override public void execute() { putBack.accept(clip, after); }
        @Override public void undo() { putBack.accept(clip, before); }
        @NonNull @Override public String getDescription() { return "Filter / color"; }
    }

    /** Opacity-keyframe change (whole keyframe list before → after). */
    public static final class OpacityKeyframesAction implements EditAction {
        private final Clip clip;
        private final java.util.List<Clip.OpacityKeyframe> before, after;

        public OpacityKeyframesAction(@NonNull Clip clip,
                                      @NonNull java.util.List<Clip.OpacityKeyframe> before,
                                      @NonNull java.util.List<Clip.OpacityKeyframe> after) {
            this.clip = clip;
            this.before = copy(before);
            this.after = copy(after);
        }

        private static java.util.List<Clip.OpacityKeyframe> copy(
                java.util.List<Clip.OpacityKeyframe> src) {
            java.util.List<Clip.OpacityKeyframe> out = new java.util.ArrayList<>();
            for (Clip.OpacityKeyframe kf : src) {
                out.add(new Clip.OpacityKeyframe(kf.timeMs, kf.opacity));
            }
            return out;
        }

        @Override public void execute() { clip.setOpacityKeyframes(after); }
        @Override public void undo() { clip.setOpacityKeyframes(before); }
        @NonNull @Override public String getDescription() { return "Opacity keyframes"; }
    }

    /** Caption-style-keyframe change (whole keyframe list before → after). */
    public static final class CaptionStyleKeyframesAction implements EditAction {
        private final Clip clip;
        private final java.util.List<Clip.CaptionStyleKeyframe> before, after;

        public CaptionStyleKeyframesAction(@NonNull Clip clip,
                                           @NonNull java.util.List<Clip.CaptionStyleKeyframe> before,
                                           @NonNull java.util.List<Clip.CaptionStyleKeyframe> after) {
            this.clip = clip;
            this.before = copy(before);
            this.after = copy(after);
        }

        private static java.util.List<Clip.CaptionStyleKeyframe> copy(
                java.util.List<Clip.CaptionStyleKeyframe> src) {
            java.util.List<Clip.CaptionStyleKeyframe> out = new java.util.ArrayList<>();
            for (Clip.CaptionStyleKeyframe kf : src) {
                out.add(new Clip.CaptionStyleKeyframe(kf.timeMs, kf.styleId));
            }
            return out;
        }

        @Override public void execute() { clip.setCaptionStyleKeyframes(after); }
        @Override public void undo() { clip.setCaptionStyleKeyframes(before); }
        @NonNull @Override public String getDescription() { return "Caption style keyframes"; }
    }

    /** The crop: its named shape and its four sides. */
    public static final class CropAction implements EditAction {
        private final Clip clip;
        private final String was, now;
        private final float[] wasAt, nowAt;

        public CropAction(@NonNull Clip clip, @NonNull String was, float wasL, float wasT, float wasR, float wasB,
                          @NonNull String now, float nowL, float nowT, float nowR, float nowB) {
            this.clip = clip;
            this.was = was;
            this.now = now;
            wasAt = new float[]{wasL, wasT, wasR, wasB};
            nowAt = new float[]{nowL, nowT, nowR, nowB};
        }

        private void put(String shape, float[] at) {
            clip.setCustomCropBounds(at[0], at[1], at[2], at[3]);
            clip.setCropPreset(shape);   // last: setting the sides calls any crop "custom"
        }

        @Override public void execute() { put(now, nowAt); }
        @Override public void undo() { put(was, wasAt); }
        @NonNull @Override public String getDescription() { return "Crop " + was + " → " + now; }
    }

    /** The shape of the whole film. */
    public static final class CanvasPresetAction extends Change<String> {
        private final FaditorProject project;

        public CanvasPresetAction(@NonNull FaditorProject project, @NonNull String was, @NonNull String now) {
            super(was, now, "Canvas " + was + " → " + now);
            this.project = project;
        }

        @Override void put(String shape) { project.setCanvasPreset(shape); }
    }

    /**
     * Text/image overlay transform change from a drag/pinch gesture, a timeline
     * time-range edge drag, or a timeline keyframe move — restores the overlay's
     * full transform/time/keyframe snapshot (before ↔ after).
     */
    public static final class OverlayTransformAction implements EditAction {
        private final TextOverlayItem item;
        private final TextOverlayItem.TransformSnapshot before, after;
        private final String description;

        public OverlayTransformAction(@NonNull TextOverlayItem item,
                                      @NonNull TextOverlayItem.TransformSnapshot before,
                                      @NonNull TextOverlayItem.TransformSnapshot after,
                                      @NonNull String description) {
            this.item = item;
            this.before = before;
            this.after = after;
            this.description = description;
        }

        @Override public void execute() { item.restoreTransform(after); }
        @Override public void undo() { item.restoreTransform(before); }
        @NonNull @Override public String getDescription() { return description; }
    }

    // ── a sound ──

    /** A sound put on the timeline; when it was taken out of a video clip, that clip is silenced with it. */
    public static final class AddAudioClipAction implements EditAction {
        private final Timeline timeline;
        private final AudioClip sound;
        @Nullable private final Clip from;
        private final boolean fromMuted;
        private final float fromVolume;

        public AddAudioClipAction(@NonNull Timeline timeline, @NonNull AudioClip sound, @Nullable Clip from,
                                  boolean fromMuted, float fromVolume) {
            this.timeline = timeline;
            this.sound = sound;
            this.from = from;
            this.fromMuted = fromMuted;
            this.fromVolume = fromVolume;
        }

        private void hear(boolean muted, float volume) {
            if (from == null) return;
            from.setAudioMuted(muted);
            from.setVolumeLevel(volume);
        }

        @Override public void execute() {
            timeline.addAudioClip(sound, false);
            hear(true, 0f);
        }
        @Override public void undo() {
            timeline.removeAudioClip(sound);
            hear(fromMuted, fromVolume);
        }
        @NonNull @Override public String getDescription() { return "Add audio: " + sound.getLabel(); }
    }

    // ── what stands where on the timeline ──

    /** One clip cut in two. */
    public static final class SplitClipAction implements EditAction {
        private final Timeline timeline;
        private final int originalIndex;
        private final Clip originalClip;
        private final Clip clipA;
        private final Clip clipB;

        /**
         * Transitions as they were BEFORE the split. A split runs
         * {@code shiftTransitionsAfterSplit}, which increments every {@code clipIndex} at or
         * after the split IN PLACE; re-joining the two halves does not decrement them back, so
         * a split+undo used to leave every later transition one seam too far right — the
         * transition still plays, just at a cut the user never chose. Split is the most-used
         * structural edit in the app, so this was the most-hit instance of that bug.
         * Captured at construction, which the call site does after splitting but the list is
         * only read on undo, so the pre-split state must be captured by the CALLER order —
         * see the note in {@code splitAtPlayhead}: the snapshot is taken before the shift.
         */
        private final java.util.List<com.fadcam.ui.faditor.model.Transition> transitionsBefore;

        /**
         * The original's trim range AS IT WAS at split time.
         *
         * <p>{@code originalClip} is a live object that is no longer on the timeline, and nothing
         * stops another code path writing to it in the meantime — which is exactly what happened:
         * the player's {@code updateTrimEndOnly} wrote clip A's out-point through to it, so undo
         * restored a clip truncated to clip A's range and the project came back shorter than it
         * went in. That write is gone, but an undo record that depends on nobody else touching a
         * detached object is a trap left in the road; two longs make it independent of them.</p>
         */
        private final long originalIn;
        private final long originalOut;

        public SplitClipAction(@NonNull Timeline timeline, int originalIndex,
                               @NonNull Clip originalClip,
                               @NonNull Clip clipA, @NonNull Clip clipB,
                               @NonNull java.util.List<com.fadcam.ui.faditor.model.Transition>
                                       transitionsBefore) {
            this.timeline = timeline;
            this.originalIndex = originalIndex;
            this.originalClip = originalClip;
            this.clipA = clipA;
            this.clipB = clipB;
            this.transitionsBefore = transitionsBefore;
            this.originalIn = originalClip.getInPointMs();
            this.originalOut = originalClip.getOutPointMs();
        }

        @Override public void execute() {
            // BY IDENTITY, not by index — see undo() for why.
            int at = timeline.indexOfClip(originalClip);
            if (at < 0) return;
            timeline.removeClip(originalClip);
            timeline.addClip(at, clipB);
            timeline.addClip(at, clipA);
            // REDO must reproduce the index shift too — undo() restored the pre-split list.
            timeline.shiftTransitionsAfterSplit(at);
            // …and re-home the riders, which undo() put back on the original. splitAt does this
            // for the FIRST split; this path rebuilds the halves by hand and so must do it itself,
            // or one undo+redo round trip leaves every rider anchored to a clip that is gone.
            timeline.reanchorAfterManualSplit(originalClip.getId(), at);
            // Both halves in its groups, as after the cut itself: the group may have been undone and redone in between.
            timeline.carryLinks(originalClip.getId(), clipA.getId(), clipB.getId());
        }
        @Override public void undo() {
            // BY IDENTITY. This removed clips at originalIndex and originalIndex+1 on trust:
            // two removals and one insertion, so if those slots did NOT hold this split's two
            // halves it destroyed two unrelated clips and left the timeline one clip shorter.
            // Indices are not stable — any edit before this point in the list shifts them, and
            // undo runs arbitrarily long after the split was recorded. A clip vanished from a
            // real 43-minute project this way (JoyRaptor, 2026-08-12), and the loss is silent
            // because autosave writes it out immediately.
            //
            // Refusing to act when the halves are not both present is deliberate: an undo that
            // cannot find what it created has already lost track of the document, and guessing
            // at indices is precisely how it deletes someone's footage.
            int ia = timeline.indexOfClip(clipA);
            int ib = timeline.indexOfClip(clipB);
            if (ia < 0 || ib < 0) return;
            int at = Math.min(ia, ib);
            timeline.removeClip(clipA);
            timeline.removeClip(clipB);
            // Re-apply the range captured at split time, in case anything wrote to this detached
            // object while it was off the timeline. See originalIn/originalOut.
            originalClip.setInPointMs(originalIn);
            originalClip.setOutPointMs(originalOut);
            timeline.addClip(Math.min(at, timeline.getClipCount()), originalClip);
            timeline.restoreTransitions(transitionsBefore);
            // The halves are gone; anything anchored to them would dangle, and a dangling host is
            // reported as an orphan and never ripples again — a silent, permanent desync that
            // survives every later edit. The join is unambiguous, so it is repaired rather than
            // asked about (unlike a delete, where §4A must ask).
            timeline.reanchorAfterJoin(originalClip.getId(), clipA.getId(), clipB.getId());
        }
        @NonNull @Override public String getDescription() { return "Split clip"; }
    }

    /** One sound cut in two. */
    public static final class SplitAudioClipAction implements EditAction {
        private final Timeline timeline;
        private final AudioClip whole, left, right;

        /** Made once the cut is done; both halves join the groups the whole one was in. */
        public SplitAudioClipAction(@NonNull Timeline timeline, @NonNull AudioClip whole, @NonNull AudioClip left, @NonNull AudioClip right) {
            this.timeline = timeline;
            this.whole = whole;
            this.left = left;
            this.right = right;
            timeline.carryLinks(whole.getId(), left.getId(), right.getId());
        }

        @Override public void execute() {
            timeline.removeAudioClip(whole);
            timeline.addAudioClip(left, false);
            timeline.addAudioClip(right, false);
        }
        @Override public void undo() {
            timeline.removeAudioClip(right);
            timeline.removeAudioClip(left);
            timeline.addAudioClip(whole, false);
        }
        @NonNull @Override public String getDescription() { return "Split audio clip"; }
    }

    /** A clip taken off the timeline. Made BEFORE it goes. */
    public static final class DeleteClipAction implements EditAction {
        private final Timeline timeline;
        private final Clip clip;
        private final int index;
        /**
         * Every transition as it was. Deleting drops the ones that touch the clip and renumbers all later ones in place, and
         * putting the clip back mends neither: they came back one cut off, and those beside it not at all.
         */
        private final java.util.List<com.fadcam.ui.faditor.model.Transition> transitionsBefore;

        public DeleteClipAction(@NonNull Timeline timeline, @NonNull Clip clip, int index) {
            this.timeline = timeline;
            this.clip = clip;
            this.index = index;
            this.transitionsBefore = timeline.snapshotTransitions();
        }

        @Override public void execute() {
            timeline.removeClip(clip);
            timeline.removeTransitionsForDeletedClip(index);   // undo brought them back
        }
        @Override public void undo() {
            boolean stillThere = index >= 0 && index <= timeline.getClipCount();
            timeline.addClip(stillThere ? index : timeline.getClipCount(), clip);
            timeline.restoreTransitions(transitionsBefore);
        }
        @NonNull @Override public String getDescription() { return "Delete clip"; }
    }

    /** Add a non-destructive removed span to a video clip. */
    public static final class AddRemovedSpanAction implements EditAction {
        private final Clip clip;
        private final long startMs;
        private final long endMs;

        public AddRemovedSpanAction(@NonNull Clip clip, long startMs, long endMs) {
            this.clip = clip;
            this.startMs = startMs;
            this.endMs = endMs;
        }

        @Override public void execute() {
            clip.getRemovedSpans().add(new long[]{startMs, endMs});
        }
        @Override public void undo() {
            java.util.Iterator<long[]> it = clip.getRemovedSpans().iterator();
            while (it.hasNext()) {
                long[] span = it.next();
                if (span.length == 2 && span[0] == startMs && span[1] == endMs) {
                    it.remove();
                    return;
                }
            }
        }
        @NonNull @Override public String getDescription() { return "Heal gap"; }
    }

    /**
     * Replace one clip with a sequence of clips at the same position
     * (used by silence removal, which turns one clip into several jump-cuts).
     */
    public static final class ReplaceClipsAction implements EditAction {
        private final Timeline timeline;
        private final int index;
        private final Clip original;
        private final java.util.List<Clip> replacements;
        /** The floating videos before, the webcam filmed with the clip among them: closing the edit may cut it along, and Undo puts it back. */
        private final java.util.List<Clip> floating;
        private final java.util.List<com.fadcam.ui.faditor.model.WaveformOverlayInstance> riding = new java.util.ArrayList<>();

        public ReplaceClipsAction(@NonNull Timeline timeline, int index,
                                  @NonNull Clip original,
                                  @NonNull java.util.List<Clip> replacements) {
            this.timeline = timeline;
            this.index = index;
            this.original = original;
            // Defensive copy: the silence-removal pass reuses/mutates its list after
            // recordAction, and redo must replay what was recorded, not what it became.
            this.replacements = new java.util.ArrayList<>(replacements);
            floating = new java.util.ArrayList<>(timeline.getOverlayClips());
            for (com.fadcam.ui.faditor.model.WaveformOverlayInstance w : timeline.getWaveformOverlays()) {
                if (original.getId().equals(w.getAttachedClipId())) riding.add(w);
            }
        }

        @Override public void execute() {
            timeline.removeClip(index);
            for (int i = replacements.size() - 1; i >= 0; i--) {
                timeline.addClip(index, replacements.get(i));
                if (i > 0) timeline.shiftTransitionsAfterSplit(index);
            }
        }
        @Override public void undo() {
            for (int i = 0; i < replacements.size(); i++) {
                timeline.removeClip(index);
                if (i > 0) timeline.unshiftTransitionsAfterInsert(index);
            }
            timeline.addClip(index, original);
            if (!timeline.getOverlayClips().containsAll(floating)) timeline.setOverlayClips(floating);
            for (com.fadcam.ui.faditor.model.WaveformOverlayInstance w : riding) w.setAttachedClipId(original.getId());
        }
        @NonNull @Override public String getDescription() { return "Remove silence"; }

        /** The pieces of {@code original} that are kept: everything it has, each on its own stretch of the footage. */
        @NonNull
        public static java.util.List<Clip> pieces(@NonNull Clip original, @NonNull java.util.List<long[]> keepRanges) {
            java.util.List<Clip> out = new java.util.ArrayList<>();
            for (long[] range : keepRanges) {
                Clip c = new Clip(original); // copies all effects, fresh id
                c.setInPointMs(range[0]);
                c.setOutPointMs(range[1]);
                if (range != keepRanges.get(0)) c.setLoopBeforeMs(0);     // what repeats before and after does so once
                if (range != keepRanges.get(keepRanges.size() - 1)) c.setLoopAfterMs(0);
                com.fadcam.ui.faditor.model.ClipKeys.piece(original, c);
                out.add(c);
            }
            return out;
        }
    }

    /** A sound taken off the timeline. */
    public static final class DeleteAudioClipAction implements EditAction {
        private final Timeline timeline;
        private final AudioClip sound;

        public DeleteAudioClipAction(@NonNull Timeline timeline, @NonNull AudioClip sound) {
            this.timeline = timeline;
            this.sound = sound;
        }

        @Override public void execute() { timeline.removeAudioClip(sound); }
        @Override public void undo() { timeline.addAudioClip(sound, false); }
        @NonNull @Override public String getDescription() { return "Delete audio clip"; }
    }

    /**
     * A clip put in among the others. That renumbers every later transition in place, and taking the clip out again does not
     * put them back; nothing was dropped, so counting them down again is exact.
     */
    private static class PutIn implements EditAction {
        private final Timeline timeline;
        private final Clip clip;
        private final int index;
        private final String words;

        PutIn(Timeline timeline, Clip clip, int index, String words) {
            this.timeline = timeline;
            this.clip = clip;
            this.index = index;
            this.words = words;
        }

        @Override public void execute() {
            timeline.addClip(index, clip);
            timeline.shiftTransitionsAfterInsert(index);
        }
        @Override public void undo() {
            timeline.removeClip(clip);
            timeline.unshiftTransitionsAfterInsert(index);
        }
        @NonNull @Override public String getDescription() { return words; }
    }

    public static final class DuplicateClipAction extends PutIn {
        public DuplicateClipAction(@NonNull Timeline timeline, @NonNull Clip copy, int index) {
            super(timeline, copy, index, "Duplicate clip");
        }
    }

    /** A film or a picture. */
    public static final class AddClipAction extends PutIn {
        public AddClipAction(@NonNull Timeline timeline, @NonNull Clip clip, int index) {
            super(timeline, clip, index, "Add clip");
        }
    }

    /** A clip carried to another place in the film. */
    public static final class ReorderClipAction implements EditAction {
        private final Timeline timeline;
        private final int from, to;
        /** The transitions as they were before the move: a clip that moves takes its own along, and Undo gives all back. */
        private final java.util.List<com.fadcam.ui.faditor.model.Transition> transitions;

        /** Made BEFORE the clip is moved. */
        public ReorderClipAction(@NonNull Timeline timeline, int from, int to) {
            this.timeline = timeline;
            this.from = from;
            this.to = to;
            this.transitions = timeline.snapshotTransitions();
        }

        @Override public void execute() { timeline.moveClip(from, to); }
        @Override public void undo() {
            timeline.moveClip(to, from);
            timeline.restoreTransitions(transitions);
        }
        @NonNull @Override public String getDescription() { return "Reorder clip " + from + " → " + to; }
    }

    /** Replace a clip's source URI while keeping all edits (relink/replace media). */
    public static final class ReplaceClipSourceAction implements EditAction {
        @NonNull private final Timeline timeline;
        private final int index;
        @NonNull private final Clip oldClip;
        @NonNull private final Clip newClip;

        public ReplaceClipSourceAction(@NonNull Timeline timeline, int index,
                                       @NonNull Clip oldClip, @NonNull Clip newClip) {
            this.timeline = timeline;
            this.index = index;
            this.oldClip = oldClip;
            this.newClip = newClip;
        }

        @Override public void execute() {
            timeline.removeClip(index);
            timeline.addClip(index, newClip);
        }
        @Override public void undo() {
            timeline.removeClip(index);
            timeline.addClip(index, oldClip);
        }
        @NonNull @Override public String getDescription() { return "Replace media"; }
    }

    /** Loop mode + extension change. */
    public static final class LoopAction implements EditAction {
        private final Clip clip;
        private final int oldMode, newMode;
        private final long oldBefore, oldAfter, newBefore, newAfter;
        /** The timeline this clip lives on, so undo/redo can RIPPLE its riders. See TrimAction. */
        @Nullable private final Timeline timeline;

        public LoopAction(@NonNull Clip clip,
                          int oldMode, long oldBefore, long oldAfter,
                          int newMode, long newBefore, long newAfter) {
            this(null, clip, oldMode, oldBefore, oldAfter, newMode, newBefore, newAfter);
        }

        public LoopAction(@Nullable Timeline timeline,
                          @NonNull Clip clip,
                          int oldMode, long oldBefore, long oldAfter,
                          int newMode, long newBefore, long newAfter) {
            this.timeline = timeline;
            this.clip = clip;
            this.oldMode = oldMode;
            this.oldBefore = oldBefore;
            this.oldAfter = oldAfter;
            this.newMode = newMode;
            this.newBefore = newBefore;
            this.newAfter = newAfter;
        }

        /** Apply a loop change and carry the riders with it, as the live edit paths do. */
        private void apply(int mode, long beforeMs, long afterMs) {
            if (timeline == null) {
                clip.setLoopMode(mode);
                clip.setLoopBeforeMs(beforeMs);
                clip.setLoopAfterMs(afterMs);
                return;
            }
            java.util.Map<String, Long> before = timeline.beginStructural();
            clip.setLoopMode(mode);
            clip.setLoopBeforeMs(beforeMs);
            clip.setLoopAfterMs(afterMs);
            timeline.endStructural(before);
        }

        @Override public void execute() { apply(newMode, newBefore, newAfter); }
        @Override public void undo() { apply(oldMode, oldBefore, oldAfter); }
        @NonNull @Override public String getDescription() {
            return "Loop " + oldMode + " → " + newMode + " [" + oldBefore + "+" + oldAfter + "] → [" + newBefore + "+" + newAfter + "]";
        }
    }

    /** Word timing — one gesture = one undo step, however many words RIPPLE/STRETCH moved. SPEC_20260830_WORD_SYNC_V2 §6a */
    public static final class WordTimingAction implements EditAction {
        @NonNull private final com.fadcam.ui.faditor.transcript.Transcript transcript;
        @NonNull private final long[] beforeStarts;
        @NonNull private final long[] afterStarts;

        public WordTimingAction(@NonNull com.fadcam.ui.faditor.transcript.Transcript transcript,
                                @NonNull long[] beforeStarts, @NonNull long[] afterStarts) {
            this.transcript = transcript;
            this.beforeStarts = beforeStarts.clone();
            this.afterStarts = afterStarts.clone();
        }

        private void apply(@NonNull long[] starts) {
            int n = Math.min(starts.length, transcript.words.size());
            for (int i = 0; i < n; i++) {
                com.fadcam.ui.faditor.transcript.TranscriptWord w = transcript.words.get(i);
                long dur = Math.max(0, w.endMs - w.startMs);
                long ns = Math.max(0, starts[i]);
                transcript.words.set(i, new com.fadcam.ui.faditor.transcript.TranscriptWord(w.text, ns, ns + dur, w.struck, w.forceLineBreakAfter, w.bold));
            }
        }

        @Override public void execute() { apply(afterStarts); }
        @Override public void undo() { apply(beforeStarts); }
        @NonNull @Override public String getDescription() {
            int changed = 0;
            int m = Math.min(beforeStarts.length, afterStarts.length);
            for (int i = 0; i < m; i++) if (beforeStarts[i] != afterStarts[i]) changed++;
            return "Word timing (" + changed + " word" + (changed == 1 ? "" : "s") + ")";
        }
    }

    /**
     * Transcript word-strikes (S6): one button press = one undo step, however many words. A struck word is out of the film, so the
     * step keeps the cuts of its own clip or sound beside the strikes and puts both back, whatever is chosen or open by then
     * (STU-strikeundo: with another clip chosen, Undo put the words back on the page and left them cut out of the film).
     */
    public static final class TranscriptStrikesAction implements EditAction {
        @NonNull private final com.fadcam.ui.faditor.transcript.Transcript transcript;
        @NonNull private final java.util.List<Boolean> beforeStrikes, afterStrikes;
        @NonNull private final Timeline timeline;
        /** The film clip or the sound that says these words. */
        @Nullable private final String ownerId;
        @NonNull private final java.util.List<long[]> beforeCuts, afterCuts;

        /** To be made right after the strike: the cuts as they are now are what Redo puts back. */
        public TranscriptStrikesAction(@NonNull com.fadcam.ui.faditor.transcript.Transcript transcript,
                                       @NonNull java.util.List<Boolean> before,
                                       @NonNull java.util.List<Boolean> after,
                                       @NonNull Timeline timeline, @Nullable String ownerId,
                                       @NonNull java.util.List<long[]> cutsBefore) {
            this.transcript = transcript;
            // Defensive copy: see S2; the caller reuses/mutates its list after recordAction
            this.beforeStrikes = new java.util.ArrayList<>(before);
            this.afterStrikes = new java.util.ArrayList<>(after);
            this.timeline = timeline;
            this.ownerId = ownerId;
            this.beforeCuts = copy(cutsBefore);
            this.afterCuts = cutsOf(timeline, ownerId);
        }

        /** What is cut out of that clip or sound now; empty when it is not there. */
        @NonNull
        public static java.util.List<long[]> cutsOf(@NonNull Timeline tl, @Nullable String ownerId) {
            for (int i = 0; i < tl.getClipCount(); i++) if (tl.getClip(i).getId().equals(ownerId)) return copy(tl.getClip(i).getRemovedSpans());
            for (AudioClip a : tl.getAudioClips()) if (a.getId().equals(ownerId)) return copy(a.getRemovedSpans());
            return new java.util.ArrayList<>();
        }

        @NonNull
        private static java.util.List<long[]> copy(@NonNull java.util.List<long[]> of) {
            java.util.List<long[]> out = new java.util.ArrayList<>();
            for (long[] s : of) out.add(s.clone());
            return out;
        }

        private void apply(@NonNull java.util.List<Boolean> strikes, @NonNull java.util.List<long[]> cuts) {
            int n = Math.min(strikes.size(), transcript.words.size());
            for (int i = 0; i < n; i++) transcript.words.get(i).struck = strikes.get(i);
            for (int i = 0; i < timeline.getClipCount(); i++) if (timeline.getClip(i).getId().equals(ownerId)) timeline.getClip(i).setRemovedSpans(copy(cuts));
            for (AudioClip a : timeline.getAudioClips()) if (a.getId().equals(ownerId)) a.setRemovedSpans(copy(cuts));
        }

        @Override public void execute() { apply(afterStrikes, afterCuts); }
        @Override public void undo() { apply(beforeStrikes, beforeCuts); }
        @NonNull @Override public String getDescription() {
            int changed = 0;
            int m = Math.min(beforeStrikes.size(), afterStrikes.size());
            for (int i = 0; i < m; i++) if (!beforeStrikes.get(i).equals(afterStrikes.get(i))) changed++;
            return "Transcript strikes (" + changed + " words)";
        }
    }
}
