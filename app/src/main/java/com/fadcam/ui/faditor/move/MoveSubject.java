package com.fadcam.ui.faditor.move;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ItemOps;
import com.fadcam.ui.faditor.model.ItemOpsBind;
import com.fadcam.ui.faditor.model.MovePlan;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

/**
 * STU-8v: the Move tab's hands on one object's time. {@link MovePlan} decides; this writes the answer with each
 * family's own rule and hands back the exact undo:
 * <ul>
 *   <li>{@link #stretch}: an edge moves and the object's keys stay on the project clock (the trim rule every handle
 *       uses: {@code setTrimmedTimeRange} for a title, picture or sprite; {@link ItemOps} for a clip or sound).</li>
 *   <li>{@link #moveTo}: the whole object moves, same length, its keys riding with it (the drag's rule).</li>
 *   <li>{@link #window}: a video or sound clip gets a new footage window (Full length), its volume and pan curves
 *       following as a trim handle's do ({@link ItemOpsBind#trim}).</li>
 * </ul>
 * An object that runs on to the end of the project stays open-ended when its end is not what changed.
 */
public abstract class MoveSubject {

    /** One applied change: put it back, or apply it again. */
    public interface Step {
        void redo();
        void undo();
    }

    /** The Move tab's hands for {@code it}, or null for something that does not move by these rules. */
    @Nullable
    public static MoveSubject of(@NonNull TimedItem it) {
        if (it.getTextOverlay() != null) return new Text(it.getTextOverlay());
        if (it.getSprite() != null) return new Sprite(it.getSprite());
        if (it.getAudioClip() != null) return new Sound(it.getAudioClip());
        if (it.getClip() != null && it.getClip().isOverlayClip()) return new Pip(it.getClip());
        if (it.getWaveform() != null) return new Visualizer(it.getWaveform());
        if (it.getAdjustment() != null) return new Adjustment(it.getAdjustment());
        return null;
    }

    public abstract long startMs();

    /** Its end on the timeline; an open end is read as the project's end ({@code totalMs}). */
    public abstract long endMs(long totalMs);

    /** A video or sound clip: its length is its footage, so the flags slide it ({@link MovePlan#hasFixedLength}). */
    public abstract boolean slides();

    public boolean isSound() { return false; }

    public boolean isText() { return false; }

    public boolean isSprite() { return false; }

    public boolean isVisualizer() { return false; }

    /** Its footage window (a clip or sound); null for the rest. */
    @Nullable
    public ItemOps.Window window() { return null; }

    /** Send its edges to {@code start..end} (trim rule) and apply it now. */
    @NonNull
    public abstract Step stretch(long start, long end, long totalMs);

    /** Move it so it starts at {@code start}, same length, and apply it now. */
    @NonNull
    public abstract Step moveTo(long start, long totalMs);

    /** A clip or sound: write a new footage window and apply it now. Others: a stretch to the window's span. */
    @NonNull
    public Step window(@NonNull ItemOps.Window w, long totalMs) {
        return stretch(w.startMs, w.endMs(), totalMs);
    }

    // ── a title, sticker, picture, document, proxy ──────────────────────────────────────────────

    private static final class Text extends MoveSubject {
        private final TextOverlayItem o;

        Text(TextOverlayItem o) { this.o = o; }

        private boolean open() { return o.getEndMs() == Long.MAX_VALUE || o.getEndMs() <= o.getStartMs(); }

        @Override public long startMs() { return o.getStartMs(); }

        @Override public long endMs(long totalMs) {
            return open() ? Math.max(o.getStartMs(), totalMs) : o.getEndMs();
        }

        @Override public boolean slides() { return false; }

        @Override public boolean isText() { return true; }

        @NonNull @Override public Step stretch(long start, long end, long totalMs) {
            final long s0 = o.getStartMs(), e0 = o.getEndMs();
            final long e1 = open() && end == endMs(totalMs) ? e0 : end;   // still runs to the end
            final Step step = new Step() {
                @Override public void redo() { o.setTrimmedTimeRange(start, e1, totalMs); }
                @Override public void undo() { o.setTrimmedTimeRange(s0, e0, totalMs); }
            };
            step.redo();
            return step;
        }

        @NonNull @Override public Step moveTo(long start, long totalMs) {
            final long s0 = o.getStartMs(), e0 = o.getEndMs();
            final long e1 = open() ? Long.MAX_VALUE : start + (e0 - s0);
            final Step step = new Step() {
                @Override public void redo() { o.setTimeRange(start, e1); }
                @Override public void undo() { o.setTimeRange(s0, e0); }
            };
            step.redo();
            return step;
        }
    }

    // ── a sprite ────────────────────────────────────────────────────────────────────────────────

    private static final class Sprite extends MoveSubject {
        private final SpriteOverlayItem s;

        Sprite(SpriteOverlayItem s) { this.s = s; }

        private boolean open() { return s.getEndMs() == Long.MAX_VALUE || s.getEndMs() <= s.getStartMs(); }

        @Override public long startMs() { return s.getStartMs(); }

        @Override public long endMs(long totalMs) {
            return open() ? Math.max(s.getStartMs(), totalMs) : s.getEndMs();
        }

        @Override public boolean slides() { return false; }

        @Override public boolean isSprite() { return true; }

        @NonNull @Override public Step stretch(long start, long end, long totalMs) {
            final long s0 = s.getStartMs(), e0 = s.getEndMs();
            final boolean continues0 = s.isContinuesUntilBlocked(), clipped0 = s.isClippedByNeighbour();
            final long e1 = open() && end == endMs(totalMs) ? e0 : end;
            // Stating a length clears "continues until blocked" and "clipped by a neighbour", as a handle drag does
            // (LayerGestureController.applySequenceTrim); one undo step holds them with the range.
            final boolean continues1 = continues0 && e1 == e0, clipped1 = clipped0 && e1 == e0;
            final Step step = new Step() {
                @Override public void redo() {
                    s.setContinuesUntilBlocked(continues1);
                    s.setClippedByNeighbour(clipped1);
                    s.setTrimmedTimeRange(start, e1);
                }
                @Override public void undo() {
                    s.setTrimmedTimeRange(s0, e0);
                    s.setClippedByNeighbour(clipped0);
                    s.setContinuesUntilBlocked(continues0);
                }
            };
            step.redo();
            return step;
        }

        @NonNull @Override public Step moveTo(long start, long totalMs) {
            final long s0 = s.getStartMs(), e0 = s.getEndMs();
            final long e1 = open() ? Long.MAX_VALUE : start + (e0 - s0);
            final Step step = new Step() {
                @Override public void redo() { s.setTimeRange(start, e1); }
                @Override public void undo() { s.setTimeRange(s0, e0); }
            };
            step.redo();
            return step;
        }
    }

    // ── a picture-in-picture (video, or a still picture placed as a clip) ──────────────────────

    private static final class Pip extends MoveSubject {
        private final Clip c;

        Pip(Clip c) { this.c = c; }

        @Override public long startMs() { return c.getOverlayStartMs(); }

        @Override public long endMs(long totalMs) {
            return c.getOverlayStartMs() + (c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs());
        }

        @Override public boolean slides() { return MovePlan.hasFixedLength("clip", c.isImageClip()); }

        @Nullable @Override public ItemOps.Window window() { return ItemOpsBind.of(c); }

        @NonNull @Override public Step stretch(long start, long end, long totalMs) {
            ItemOps.Window w = ItemOpsBind.of(c);
            if (start != w.startMs) w = ItemOps.trimLeftTo(w, start, start, 1L);
            if (end != w.endMs()) w = ItemOps.trimRightTo(w, end, end, 1L);
            return window(w, totalMs);
        }

        @NonNull @Override public Step window(@NonNull ItemOps.Window w, long totalMs) {
            final ItemOpsBind.PipState before = ItemOpsBind.state(c);
            ItemOpsBind.trim(c, before, w);
            return states(ItemOpsBind.state(c), before);
        }

        @NonNull @Override public Step moveTo(long start, long totalMs) {
            final long s0 = c.getOverlayStartMs();
            final Step step = new Step() {   // a move: every key comes along
                @Override public void redo() { c.moveOverlayTo(start); }
                @Override public void undo() { c.moveOverlayTo(s0); }
            };
            step.redo();
            return step;
        }

        private Step states(ItemOpsBind.PipState after, ItemOpsBind.PipState before) {
            return new Step() {
                @Override public void redo() { ItemOpsBind.restore(c, after); }
                @Override public void undo() { ItemOpsBind.restore(c, before); }
            };
        }
    }

    // ── a sound clip ────────────────────────────────────────────────────────────────────────────

    private static final class Sound extends MoveSubject {
        private final AudioClip a;

        Sound(AudioClip a) { this.a = a; }

        @Override public long startMs() { return a.getOffsetMs(); }

        @Override public long endMs(long totalMs) { return a.getOffsetMs() + a.getTrimmedDurationMs(); }

        @Override public boolean slides() { return true; }

        @Override public boolean isSound() { return true; }

        @Nullable @Override public ItemOps.Window window() { return ItemOpsBind.of(a); }

        @NonNull @Override public Step stretch(long start, long end, long totalMs) {
            ItemOps.Window w = ItemOpsBind.of(a);
            if (start != w.startMs) w = ItemOps.trimLeftTo(w, start, start, 1L);
            if (end != w.endMs()) w = ItemOps.trimRightTo(w, end, end, 1L);
            return window(w, totalMs);
        }

        @NonNull @Override public Step window(@NonNull ItemOps.Window w, long totalMs) {
            final ItemOpsBind.SoundState before = ItemOpsBind.state(a);
            ItemOpsBind.trim(a, before, w);
            return states(ItemOpsBind.state(a), before);
        }

        @NonNull @Override public Step moveTo(long start, long totalMs) {
            final ItemOpsBind.SoundState before = ItemOpsBind.state(a);
            a.setOffsetMs(start);
            return states(ItemOpsBind.state(a), before);
        }

        private Step states(ItemOpsBind.SoundState after, ItemOpsBind.SoundState before) {
            return new Step() {
                @Override public void redo() { ItemOpsBind.restore(a, after); }
                @Override public void undo() { ItemOpsBind.restore(a, before); }
            };
        }
    }

    // ── a visualiser (a row of its own, so it has time and line-up but no lane to hop) ─────────

    private static final class Visualizer extends MoveSubject {
        private final WaveformOverlayInstance w;

        Visualizer(WaveformOverlayInstance w) { this.w = w; }

        private boolean open() { return w.getEndMs() == Long.MAX_VALUE; }

        @Override public long startMs() { return w.getStartMs(); }

        @Override public long endMs(long totalMs) {
            return open() ? Math.max(w.getStartMs(), totalMs) : w.getEndMs();
        }

        @Override public boolean slides() { return false; }

        @Override public boolean isVisualizer() { return true; }

        /** setTimeRange is the trim rule: it keeps the keys on the project clock. */
        @NonNull @Override public Step stretch(long start, long end, long totalMs) {
            final long s0 = w.getStartMs(), e0 = w.getEndMs();
            final long e1 = open() && end == endMs(totalMs) ? e0 : end;
            final Step step = new Step() {
                @Override public void redo() { w.setTimeRange(start, e1); }
                @Override public void undo() { w.setTimeRange(s0, e0); }
            };
            step.redo();
            return step;
        }

        @NonNull @Override public Step moveTo(long start, long totalMs) {
            final long s0 = w.getStartMs(), e0 = w.getEndMs();
            final long e1 = open() ? Long.MAX_VALUE : start + (e0 - s0);
            final Step step = new Step() {
                @Override public void redo() { ride(start, e1); }
                @Override public void undo() { ride(s0, e0); }
            };
            step.redo();
            return step;
        }

        /** A move carries the keys along, so the trim rule's shift is taken back. */
        private void ride(long start, long end) {
            w.moveTimeRange(start, end);
        }
    }

    // ── an adjustment layer (a length of 0 runs to the end of the project) ─────────────────────

    private static final class Adjustment extends MoveSubject {
        private final AdjustmentLayer a;

        Adjustment(AdjustmentLayer a) { this.a = a; }

        private boolean open() { return a.getDurationMs() <= 0L; }

        @Override public long startMs() { return a.getStartMs(); }

        @Override public long endMs(long totalMs) {
            return open() ? Math.max(a.getStartMs(), totalMs) : a.getEndMs();
        }

        @Override public boolean slides() { return false; }

        @NonNull @Override public Step stretch(long start, long end, long totalMs) {
            final long s0 = a.getStartMs(), d0 = a.getDurationMs(), keysFrom = a.soundKeysFromMs();
            final long dur = open() && end == endMs(totalMs) ? 0L : Math.max(1L, end - start);
            final Step step = new Step() {   // a trim: no key moves
                @Override public void redo() { a.trimStartMs(start); a.setDurationMs(dur); }
                @Override public void undo() { a.restoreStartMs(s0, keysFrom); a.setDurationMs(d0); }
            };
            step.redo();
            return step;
        }

        @NonNull @Override public Step moveTo(long start, long totalMs) { return write(start, a.getDurationMs()); }

        private Step write(long start, long dur) {
            final long s0 = a.getStartMs(), d0 = a.getDurationMs();
            final Step step = new Step() {
                @Override public void redo() { a.setStartMs(start); a.setDurationMs(dur); }
                @Override public void undo() { a.setStartMs(s0); a.setDurationMs(d0); }
            };
            step.redo();
            return step;
        }
    }
}
