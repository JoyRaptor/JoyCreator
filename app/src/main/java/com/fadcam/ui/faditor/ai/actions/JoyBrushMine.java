package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Whether the newest step of the open drawing is surely Joybot's. JoyBrush's own Undo keeps no names and no maker, so this
 * remembers how the drawing stood right after his last change: while it still stands so, the next Undo is his. Any stroke, guide
 * or paper of the person's since then, or any doubt, reads as "not mine" and is asked about first.
 */
final class JoyBrushMine {

    interface Change<E extends Exception> { String go() throws E; }

    /** The open drawing as it stands: its paint ({@code revision}) and its words (guides, paper, layers); null = none open. */
    interface Drawing {
        @Nullable String revision();
        @Nullable String words();
    }

    private final Drawing drawing;
    @Nullable private String after;
    /** He made a step the drawing's history does not mark as his (guides, a trace), so an unmarked one may be his too. */
    private boolean unmarked;

    JoyBrushMine(@NonNull Drawing drawing) { this.drawing = drawing; }

    /** Paint or lines: his when the paint moved. */
    <E extends Exception> String paint(@NonNull Change<E> c) throws E { return note(c, false, true); }

    /** Layers and frames: his when their list moved (hiding or picking a layer is no step). */
    <E extends Exception> String layers(@NonNull Change<E> c) throws E { return note(c, true, true); }

    /** Guides and paper: his when the words about them moved. */
    <E extends Exception> String setup(@NonNull Change<E> c) throws E { return note(c, false, false); }

    private <E extends Exception> String note(@NonNull Change<E> c, boolean list, boolean paint) throws E {
        String before = paint ? part(list) : now();
        String said = c.go();
        String then = paint ? part(list) : now();
        if (before != null && then != null && !before.equals(then)) after = now();
        return said;
    }

    @Nullable
    private String part(boolean list) {
        String r = drawing.revision();
        if (r == null) return null;
        String[] p = r.split("\n", 3);
        if (p.length < 3) return null;
        // the list of layers and frames alone, without which one is painted on
        return list ? p[2].replaceAll("\\|n.*$", "") : p[1];
    }

    /** How the drawing stands, without the brush in hand and which layer or board is picked: those are no steps. */
    @NonNull
    String now() {
        String r = drawing.revision(), w = drawing.words();
        return (r == null ? "" : r.replaceAll("\\|n[^\n]*$", "")) + "\n"
                + (w == null ? "" : w.replaceAll("(?m)^In hand: .*$", "").replaceAll("★", "").replaceAll("[ \t]+", " "));
    }

    /** The next Undo takes back Joybot's own newest change. */
    boolean newest() { return after != null && after.equals(now()); }

    /** What he just did is a step without his mark. */
    @NonNull
    String unmarked(@NonNull String said) {
        unmarked = true;
        return said;
    }

    /** Whether the next Undo (or Redo) is about a change of his; null = can't tell. {@code marked}: the history says it is. */
    @Nullable
    Boolean whose(boolean redo, boolean marked) {
        if (marked || !redo && newest()) return true;
        return unmarked ? null : false;
    }

    /** Undo would do something. */
    boolean any() {
        String w = drawing.words();
        return w != null && w.contains("Undo available");
    }
}
