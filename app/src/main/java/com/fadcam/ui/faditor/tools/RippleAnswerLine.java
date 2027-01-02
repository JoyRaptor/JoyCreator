package com.fadcam.ui.faditor.tools;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.model.RippleAnswer;
import com.fadcam.ui.faditor.model.RippleCheck;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.undo.EditActions;
import com.fadcam.ui.faditor.undo.UndoManager;

import java.util.Locale;

/**
 * The ripple check's one line (STU-5, owner ruling 11-27): after an edit changes the clips' length with layers placed
 * after it, say what happened to them ("Moved 3 layers with the clips · 1.0 s shorter") and offer the other answer in
 * one tap ("Leave them" / "Move them"). The tap folds into the edit's own undo step, so one Undo still takes the whole
 * change back.
 *
 * <p>The default is today's behaviour: the project's ripple button decides. A standing answer from Studio settings
 * ("Always move them" / "Always leave them") is applied the same way, as a fold, and the line still offers the other.
 * The owner's picks on {@code tasks/design/STU-5-ripple-check-options.html} (placement, words, default) can replace
 * this line later; it is the "do it, keep the way back" row (A5) placed over the timeline.</p>
 */
public final class RippleAnswerLine {
    private RippleAnswerLine() {}

    /** What the line needs from the editor. */
    public interface Host {
        @Nullable Timeline timeline();
        @NonNull UndoManager undo();
        /** Runs [change] (it moves layers in time) and brings the screen, players and save in line with it. */
        void applyLayerTimes(@NonNull Runnable change);
    }

    /**
     * Called as the edit closes. Waits for the edit's own undo step to be recorded (the same main-thread turn), then
     * applies a standing answer if there is one and shows the line.
     */
    public static void offer(@NonNull Activity a, @NonNull Host h, @NonNull RippleAnswer.Outcome o, long changeMs) {
        RippleCheck.Choice stored = RippleCheck.Choice.of(
                com.fadcam.SharedPreferencesManager.getInstance(a).getStudioRippleCheckChoice());
        final boolean want = stored == RippleCheck.Choice.MOVE || (stored != RippleCheck.Choice.LEAVE && o.moved);
        new Handler(Looper.getMainLooper()).post(() -> {
            if (a.isFinishing()) return;
            Timeline tl = h.timeline();
            // Something else moved a layer in the meantime: offer nothing rather than fold over it.
            if (tl == null || !RippleAnswer.capture(tl).placedAs(o.asDone, o.other)) {
                android.util.Log.i("RippleAnswer", "not offered: a layer moved after the edit");
                return;
            }
            android.util.Log.i("RippleAnswer", "offer: moved=" + o.moved + " want=" + want
                    + " layers=" + o.layersThatDiffer() + " change=" + changeMs);
            if (want != o.moved) fold(a, h, tl, o.other, o.asDone);
            show(a, h, tl, o, want, changeMs);
        });
    }

    private static void show(@NonNull Activity a, @NonNull Host h, @NonNull Timeline tl, @NonNull RippleAnswer.Outcome o,
                             boolean moved, long changeMs) {
        final RippleAnswer.Times shown = moved == o.moved ? o.asDone : o.other;
        final RippleAnswer.Times flip = moved == o.moved ? o.other : o.asDone;
        final int undoCount = h.undo().getUndoCount();
        final String undoTop = h.undo().peekUndoDescription();
        JoyToast.done(a, said(a, tl, shown, words(a, moved, o.layersThatDiffer(), changeMs)), JoyToast.LENGTH_LONG)
                .action(a.getString(moved ? R.string.studio_ripple_leave : R.string.studio_ripple_move), () -> {
                    // Only while nothing has happened since: the same undo step on top, the layers as shown.
                    if (h.timeline() != tl || h.undo().getUndoCount() != undoCount
                            || !java.util.Objects.equals(h.undo().peekUndoDescription(), undoTop)
                            || !RippleAnswer.capture(tl).placedAs(shown, flip)) return;
                    android.util.Log.i("RippleAnswer", "tapped: now moved=" + !moved);
                    fold(a, h, tl, flip, shown);
                    JoyToast.done(a, said(a, tl, flip, words(a, !moved, o.layersThatDiffer(), changeMs)), JoyToast.LENGTH_SHORT).show();
                })
                .show();
        android.util.Log.i("RippleAnswer", "shown: moved=" + moved);
    }

    /** Puts the layers at [to] and folds that into the undo step on top (back to [from] on Undo). */
    private static void fold(@NonNull Activity a, @NonNull Host h, @NonNull Timeline tl,
                             @NonNull RippleAnswer.Times to, @NonNull RippleAnswer.Times from) {
        h.applyLayerTimes(() -> RippleAnswer.place(tl, to));
        h.undo().amendOrRecord(new EditActions.LambdaAction(
                a.getString(R.string.studio_ripple_undo_label),
                // Undo and Redo refresh the editor themselves once the whole step has run: only the times here.
                () -> { RippleAnswer.place(tl, to); tl.resyncAttachedVisualizers(); },
                () -> { RippleAnswer.place(tl, from); tl.resyncAttachedVisualizers(); }));
    }

    /** The line, and the regions that went with their film ({@link RegionsGone}): here, so no second message covers the button. */
    @NonNull
    private static String said(@NonNull Activity a, @NonNull Timeline tl, @NonNull RippleAnswer.Times shown, @NonNull String line) {
        tl.marks().takeGone();
        java.util.List<String> gone = shown.goneRegions();
        return gone.isEmpty() ? line : a.getString(R.string.studio_ripple_line, line, RegionsGone.words(a, gone));
    }

    @NonNull
    static String words(@NonNull Activity a, boolean moved, int layers, long changeMs) {
        String what = a.getResources().getQuantityString(
                moved ? R.plurals.studio_ripple_moved : R.plurals.studio_ripple_left, layers, layers);
        if (Math.abs(changeMs) < 50) return what;            // never "0.0 s longer"
        String secs = String.format(Locale.getDefault(), "%.1f", Math.abs(changeMs) / 1000f);
        String length = a.getString(changeMs < 0 ? R.string.studio_ripple_shorter : R.string.studio_ripple_longer, secs);
        return a.getString(R.string.studio_ripple_line, what, length);
    }
}
