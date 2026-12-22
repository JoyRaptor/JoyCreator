package com.fadcam.ui.faditor.pick;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.Timeline;

/** One finished set move or push: undo and redo put the film and every layer exactly where they were. */
public final class MoveStep {

    private final Timeline tl;
    private final FilmState before, after;
    /** How far the things moved, in ms. */
    public final long movedMs;
    public final int count;
    public final boolean filmChanged, soundMoved;
    /** After a removal: what the film's bracket reported, layers left without their clip among it. */
    @Nullable public Timeline.AnchorShiftResult shift;

    MoveStep(@NonNull Timeline tl, @NonNull FilmState before, long movedMs, int count,
             boolean filmChanged, boolean soundMoved) {
        this.tl = tl;
        this.before = before;
        this.after = FilmState.capture(tl);
        this.movedMs = movedMs;
        this.count = count;
        this.filmChanged = filmChanged;
        this.soundMoved = soundMoved;
    }

    public void undo() { put(before); }

    public void redo() { put(after); }

    private void put(@NonNull FilmState s) {
        s.restoreFilm(tl);
        s.restoreRiders(tl);
        tl.rebaselineLinkOffsets();
    }
}
