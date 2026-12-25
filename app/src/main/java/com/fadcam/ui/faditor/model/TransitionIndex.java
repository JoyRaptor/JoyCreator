package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * The transition-index bookkeeping that structural clip edits require, extracted from
 * {@link Timeline} so it can be tested directly.
 *
 * <p>Every method here mutates {@code Transition.clipIndex} IN PLACE, which is what makes this
 * logic worth isolating: re-adding or re-removing a clip does NOT reverse it, so an undo step
 * that restores clips without restoring the transition list leaves transitions attached to the
 * wrong seams — the transition still plays, just at a cut the user never chose. See
 * {@code tasks/AUDIT_TRANSITION_INDEX_UNDO.md}.</p>
 *
 * <p>{@link Timeline} delegates to these; the split exists purely so the rules can be exercised
 * without dragging in {@code Clip} (and therefore {@code android.net.Uri}) — the JVM harness
 * test {@code tools/jvm-harness/TransitionIndexTest.java} compiles this class against nothing
 * but the annotation stubs.</p>
 */
public final class TransitionIndex {

    private TransitionIndex() { }

    /**
     * Clip at {@code clipIndex} was deleted: drop the transitions on the seams either side of
     * it, and renumber everything after it down one.
     */
    public static void removeForDeletedClip(@NonNull List<Transition> transitions, int clipIndex) {
        for (int i = transitions.size() - 1; i >= 0; i--) {
            Transition t = transitions.get(i);
            if (t.clipIndex == clipIndex || t.clipIndex == clipIndex - 1) {
                transitions.remove(i);
            } else if (t.clipIndex > clipIndex) {
                t.clipIndex--;
            }
        }
    }

    /** The clips either side of {@code seam} became one: what joined them is gone, everything after moves down one. */
    public static void closeSeam(@NonNull List<Transition> transitions, int seam) {
        transitions.removeIf(t -> t.clipIndex == seam);
        for (Transition t : transitions) if (t.clipIndex > seam) t.clipIndex--;
    }

    /** The clip at {@code from} went to {@code to}: a transition stays between its two clips, and goes when they part. */
    public static void afterMove(@NonNull List<Transition> transitions, int from, int to) {
        for (int i = transitions.size() - 1; i >= 0; i--) {
            Transition t = transitions.get(i);
            int left = moved(t.clipIndex, from, to);
            if (moved(t.clipIndex + 1, from, to) != left + 1) transitions.remove(i);
            else t.clipIndex = left;
        }
    }

    private static int moved(int index, int from, int to) {
        if (index == from) return to;
        if (from < index && index <= to) return index - 1;
        if (to <= index && index < from) return index + 1;
        return index;
    }

    /** A clip was inserted at {@code insertIndex}: renumber everything from there up one. */
    public static void shiftAfterInsert(@NonNull List<Transition> transitions, int insertIndex) {
        for (Transition t : transitions) {
            if (t.clipIndex >= insertIndex) t.clipIndex++;
        }
    }

    /** A clip at {@code splitIndex} became two: renumber everything from there up one. */
    public static void shiftAfterSplit(@NonNull List<Transition> transitions, int splitIndex) {
        for (Transition t : transitions) {
            if (t.clipIndex >= splitIndex) t.clipIndex++;
        }
    }

    /**
     * EXACT inverse of {@link #shiftAfterInsert} (and of {@link #shiftAfterSplit}, which is the
     * same renumbering): decrement everything that the shift pushed up.
     *
     * <p>Unlike a delete, an insert DROPS nothing — it only increments — so the arithmetic
     * inverse is complete and no snapshot is needed. The bound is {@code insertIndex + 1}, not
     * {@code insertIndex}: after the shift, every transition the shift touched sits at
     * {@code >= insertIndex + 1}, while one that was originally at {@code insertIndex - 1} was
     * never touched and must stay put.</p>
     */
    public static void unshiftAfterInsert(@NonNull List<Transition> transitions, int insertIndex) {
        for (Transition t : transitions) {
            if (t.clipIndex >= insertIndex + 1) t.clipIndex--;
        }
    }

    /**
     * DEEP snapshot for an undo step. Deep because {@code clipIndex} is mutated in place — a
     * shallow list copy would alias the exact field the snapshot exists to preserve.
     */
    @NonNull
    public static List<Transition> snapshot(@NonNull List<Transition> transitions) {
        List<Transition> copy = new ArrayList<>(transitions.size());
        for (Transition t : transitions) {
            Transition c = t.copy();
            c.of = t;
            copy.add(c);
        }
        return copy;
    }

    /**
     * The transitions of {@code snapshot} back in {@code target}, with the values they had. The SAME transitions, not copies
     * of them: the older undo steps (a transition added, removed, made longer) hold the one they changed, and after a cut
     * was undone with copies they no longer found it, so Undo said it had and left the transition as it was (12-24).
     */
    public static void restore(@NonNull List<Transition> target,
                               @NonNull List<Transition> snapshot) {
        target.clear();
        for (Transition t : snapshot) {
            Transition live = t.of != null ? t.of : t.copy();
            if (t.of != null) live.take(t);
            target.add(live);
        }
    }
}
