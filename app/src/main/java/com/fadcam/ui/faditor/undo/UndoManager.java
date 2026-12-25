package com.fadcam.ui.faditor.undo;

import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * What was done to a project, so it can be taken back and done again: in this visit step by step ({@link EditAction}),
 * and after a restart by putting a saved copy of the whole project back.
 *
 * <p>Every step therefore carries two ways home. The action is exact and cheap but dies with the objects it points at; the
 * copy (project JSON) lives on disk and does not care which objects are there. Whenever the project object is replaced,
 * the actions are let go and the copies carry on.</p>
 */
public class UndoManager {

    private static final String TAG = "UndoManager";
    private static final int MOST_STEPS = 50;
    /**
     * Copies kept, in letters, for each direction. A big project (many transcripts) is several MB a copy, so 50 of them
     * was hundreds of MB and the app ran out of memory while saving its history.
     */
    private static final long MOST_LETTERS = 24_000_000L;
    /**
     * Copies are made on the UI thread, so they are spaced ten times what the last one cost, and never more than this: at
     * most a tenth of the thread. A usual project takes 1 to 31 ms (Note 9, 2026-10-23) and gets a copy for every edit;
     * only on a very large one does a burst of edits come back from a restart as one step.
     */
    private static final long WIDEST_SPACING_MS = 1500, SPACING_PER_COST = 10;

    /** One step. In this visit it has an action; from disk only words and copies. */
    public static class HistoryEntry {
        @Nullable EditAction action;
        @NonNull String description;
        /** The project before the step. */
        @Nullable String snapshotBefore;
        /** The project after it, kept when the step is undone, for a redo that cannot use the action. */
        @Nullable String snapshotAfter;
        /**
         * Where every layer stood in time before and after (this visit only; the editor's {@link PositionKeeper} makes and
         * reads them). Owner, 12-13: "undo didn't bring them back to the place they were originally at".
         */
        @Nullable Object positionsBefore, positionsAfter;
        /** Joybot did it, so the history can colour it differently. */
        final boolean aiOrigin;

        HistoryEntry(@Nullable EditAction action, @NonNull String description, @Nullable String before, boolean ai) {
            this.action = action;
            this.description = description;
            snapshotBefore = before;
            aiOrigin = ai;
        }

        public @NonNull String getDescription() { return description; }
        public @Nullable String getSnapshotBefore() { return snapshotBefore; }
        /** What Redo puts back; null when it can only redo by action. */
        public @Nullable String getSnapshotAfter() { return snapshotAfter; }
        public boolean isAiOrigin() { return aiOrigin; }
    }

    public interface OnStateChangedListener {
        void onUndoRedoStateChanged(boolean canUndo, boolean canRedo);
    }

    /** The editor's side of the copies. */
    public interface SnapshotRestorer {
        /** The project now, as JSON; null when it cannot be had. */
        @Nullable
        String captureSnapshot();

        /** Puts that project in the present one's place and shows it. */
        void restoreFromSnapshot(@NonNull String projectJson);

        /**
         * Runs {@code r} once the edit now being handled is quite finished: posted to the main looper. With a delay, no
         * sooner than that and never while a finger is down on the editor, or a half-dragged state would become the
         * "before" of the drag's own step.
         */
        void scheduleBaselineRefresh(@NonNull Runnable r, long delayMs);
    }

    /** Where every layer sits in time: cheap, so it is noted after every edit (see {@code model.RiderPositions}). */
    public interface PositionKeeper {
        @Nullable Object capturePositions();
        void restorePositions(@NonNull Object positions);
    }

    /** Adds to a step's "before" what only the editor knows (see {@link #completeTopAiBefore}). */
    public interface BeforeCompleter {
        /** @return the completed copy, or the same words when nothing is missing. */
        @NonNull String complete(@NonNull String snapshotBefore);
    }

    /** Newest first, both of them: what Undo takes next, and what Redo takes next. */
    private final ArrayDeque<HistoryEntry> undone = new ArrayDeque<>(), done = new ArrayDeque<>();
    private final int most;
    @Nullable private OnStateChangedListener listener;
    @Nullable private SnapshotRestorer restorer;
    @Nullable private PositionKeeper keeper;
    private boolean changedSinceOpen, mergeNextIntoTop;
    private int version;

    /**
     * The project as the last edit left it, which is the next edit's "before". It cannot be taken when a step is recorded:
     * most callers have changed the project by then, and some actions read the timeline as they are made. So it is taken on
     * the tick after each edit, whichever way round that edit did it (audit 1.6).
     */
    @Nullable private String baseline;
    /** The same for the layers' places. */
    @Nullable private Object positions;
    /** Set by an undo or redo, used by the editor once its own ripple has run. */
    @Nullable private Object positionsOwed;
    private boolean refreshPosted, refreshForced;
    /** The number of the refresh that counts; one posted earlier finds it changed and does nothing. */
    private int refreshNumber;
    private long lastCopyAt = -WIDEST_SPACING_MS, lastCopyCost;

    public UndoManager() {
        this(MOST_STEPS);
    }

    public UndoManager(int maxHistory) {
        most = maxHistory;
    }

    public void setOnStateChangedListener(@Nullable OnStateChangedListener l) { listener = l; }

    public void setSnapshotRestorer(@Nullable SnapshotRestorer r) { restorer = r; }

    public void setPositionKeeper(@Nullable PositionKeeper k) { keeper = k; }

    // ── recording ──

    /** Something was just done to the project, and this is how to take it back. What was undone before can no longer be redone. */
    public void recordAction(@NonNull EditAction action) {
        boolean merge = mergeNextIntoTop;
        mergeNextIntoTop = false;
        if (merge && amendTopAction(action)) return;
        if (baseline == null && restorer != null) {
            // Nobody called resetBaseline (the first edit of a brand-new project). This copy may already hold the edit, and
            // then this one step cannot be undone after a restart; every step after it can.
            long t0 = now();
            baseline = restorer.captureSnapshot();
            lastCopyAt = now();
            lastCopyCost = lastCopyAt - t0;
        }
        HistoryEntry e = new HistoryEntry(action, action.getDescription(), baseline, false);
        e.positionsBefore = positions;
        add(e);
        refreshSoon(false);
        FLog.d(TAG, "Recorded: " + e.description + counts());
        changed();
    }

    /** A new step on top: the redo side ends here, and the oldest steps and copies make room. */
    private void add(HistoryEntry e) {
        done.push(e);
        undone.clear();
        changedSinceOpen = true;
        while (done.size() > most) done.removeLast();
        thin(done);
    }

    /**
     * Folds {@code extra} into the newest step, so one gesture stays one press of Undo even when part of it was settled
     * later: a clip is deleted, and a moment after the person says what becomes of the titles that hung on it. Redo does the
     * first and then the extra; Undo the other way round.
     *
     * @return false when there is no step with an action to fold into: none at all, or one from disk, from Joybot or from
     *         before a copy was put back. Then it has to be a step of its own.
     */
    public boolean amendTopAction(@NonNull EditAction extra) {
        HistoryEntry top = done.peek();
        if (top == null || top.action == null) return false;
        EditAction first = top.action;
        HistoryEntry both = new HistoryEntry(new EditAction() {
            @Override public void execute() { first.execute(); extra.execute(); }
            @Override public void undo() { extra.undo(); first.undo(); }
            @NonNull @Override public String getDescription() { return first.getDescription(); }
        }, top.description, top.snapshotBefore, top.aiOrigin);
        // Without them Undo left the layers wherever the ripple had put them: a title and the sound kept with it stood 3 s
        // off after a clip lifted to a layer came back (12-23).
        both.positionsBefore = top.positionsBefore;
        done.pop();
        done.push(both);
        changedSinceOpen = true;
        refreshSoon(false);   // the next step starts from what this change left
        changed();
        return true;
    }

    /** {@link #amendTopAction}, or a step of its own when there is nothing to fold it into. */
    public void amendOrRecord(@NonNull EditAction extra) {
        if (!amendTopAction(extra)) recordAction(extra);
    }

    /**
     * The next step recorded belongs to the one on top. For a clip pulled off the film and dropped on a layer in one drag:
     * two changes to the project, one gesture, and only its start knows that. Used up by the next step; the end of the drag
     * calls {@link #clearMergeNextIntoTop} whatever happened, so it cannot catch a later, unrelated edit.
     */
    public void mergeNextIntoTop() { mergeNextIntoTop = true; }

    public void clearMergeNextIntoTop() { mergeNextIntoTop = false; }

    /**
     * What Joybot is about to do, as one step that puts the project of this very moment back. So it is called BEFORE the
     * editor takes in the project Joybot changed: Joybot works on the copy on disk, and no action could describe that
     * against the objects here.
     *
     * @return false when the project could not be copied; then no step is offered that could not be kept
     */
    public boolean recordAiCheckpoint(@NonNull String description) {
        if (restorer == null) return false;
        String before;
        try {
            before = restorer.captureSnapshot();
        } catch (Exception e) {
            FLog.e(TAG, "AI checkpoint: snapshot capture failed", e);
            return false;
        }
        return recordAiCheckpoint(description, before);
    }

    /** The same with a "before" the caller already holds: the second and later requests of one chat, each its own step. */
    public boolean recordAiCheckpoint(@NonNull String description, @Nullable String before) {
        return recordCopy(description, before, true);
    }

    /** A person's edit that rebuilds too much to describe as an action (a paragraph dragged elsewhere splits and moves clips). */
    public boolean recordSnapshotStep(@NonNull String description, @Nullable String before) {
        return recordCopy(description, before, false);
    }

    private boolean recordCopy(String description, @Nullable String before, boolean ai) {
        if (before == null) return false;
        add(new HistoryEntry(null, description, before, ai));
        // Joybot's step is followed by a new project, which starts the baseline again by itself.
        if (!ai) refreshSoon(false);
        FLog.i(TAG, (ai ? "Recorded AI checkpoint: " : "Recorded snapshot step: ") + description + counts());
        changed();
        return true;
    }

    /** Joybot's step on top has grown ("Joybot's transcript" is now "Joybot's 14 cuts and the transcript"): its name follows. */
    public void renameTopAi(@NonNull String description) {
        HistoryEntry top = done.peek();
        if (top == null || !top.aiOrigin || top.description.equals(description)) return;
        top.description = description;
        changed();
    }

    /**
     * Lets the editor finish the "before" of Joybot's step on top. The chat keeps project.json alone, but marks live beside
     * that file: a mark Joybot added stayed after Undo (Note 9, 10-28). The editor still has the marks as they were.
     *
     * @return true when there was such a step
     */
    public boolean completeTopAiBefore(@NonNull BeforeCompleter completer) {
        HistoryEntry top = done.peek();
        if (top == null || !top.aiOrigin || top.snapshotBefore == null) return false;
        top.snapshotBefore = completer.complete(top.snapshotBefore);
        return true;
    }

    // ── the next step's "before" ──

    /**
     * Starts the baseline from the project as it is now. The editor calls it when a project is loaded and shown, and again
     * whenever another project object takes its place.
     *
     * <p>At once, not posted: an edit made in between would be recorded against nothing, or against the project from before
     * Joybot's change, and undoing it after a restart would quietly throw that change away.</p>
     */
    public void resetBaseline() {
        notePositions();
        if (restorer == null) return;
        long t0 = now();
        String copy = restorer.captureSnapshot();
        lastCopyCost = now() - t0;
        FLog.d(TAG, "BASELINE reset: " + lastCopyCost + "ms, " + (copy == null ? -1 : copy.length()) + " chars");
        if (copy != null) {
            baseline = copy;
            lastCopyAt = now() - WIDEST_SPACING_MS;   // so the first edit's own copy is not made to wait for this one
        }
        refreshNumber++;
        refreshPosted = refreshForced = false;
    }

    /** After an edit, once however many come together. Forced after undo and redo: the next edit counts on it, so no waiting. */
    private void refreshSoon(boolean force) {
        if (restorer == null) return;
        if (force) refreshForced = true;
        if (!refreshPosted || force) post(0);
    }

    private void post(long delay) {
        refreshPosted = true;
        int mine = ++refreshNumber;
        restorer.scheduleBaselineRefresh(() -> {
            if (mine == refreshNumber) refresh();
        }, delay);
    }

    private void refresh() {
        refreshPosted = false;
        notePositions();   // cheap, so never put off: every step has its own exact places
        boolean force = refreshForced;
        refreshForced = false;
        if (restorer == null) return;
        long now = now(), wait = Math.min(WIDEST_SPACING_MS, SPACING_PER_COST * lastCopyCost) - (now - lastCopyAt);
        if (!force && wait > 0) {
            // Put off, never dropped. Dropped, the next edit, however much later, got this edit's "before", and after a
            // restart one press took both back.
            FLog.d(TAG, "BASELINE refresh deferred " + wait + "ms");
            post(wait);
            return;
        }
        String copy = restorer.captureSnapshot();
        lastCopyCost = now() - now;
        FLog.d(TAG, "BASELINE refresh: " + lastCopyCost + "ms, " + (copy == null ? -1 : copy.length()) + " chars, force=" + force);
        if (copy == null) return;
        baseline = copy;
        lastCopyAt = now;
    }

    private void notePositions() {
        if (keeper != null) positions = keeper.capturePositions();
    }

    private static long now() {
        return SystemClock.elapsedRealtime();
    }

    /**
     * Keeps the newest copies up to {@link #MOST_LETTERS}. Beyond that a step with an action loses its copies and still works
     * in this visit; one that has only its copy goes. Steps made in one spacing share one copy, counted once.
     */
    private static void thin(ArrayDeque<HistoryEntry> steps) {
        long total = 0;
        Set<String> counted = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Iterator<HistoryEntry> it = steps.iterator(); it.hasNext(); ) {
            HistoryEntry e = it.next();
            long more = letters(e.snapshotBefore, counted) + letters(e.snapshotAfter, counted);
            if (more == 0) continue;
            if (total > 0 && total + more > MOST_LETTERS) {
                if (e.action == null) it.remove();
                else e.snapshotBefore = e.snapshotAfter = null;
                continue;
            }
            total += more;
            if (e.snapshotBefore != null) counted.add(e.snapshotBefore);
            if (e.snapshotAfter != null) counted.add(e.snapshotAfter);
        }
    }

    private static long letters(@Nullable String copy, Set<String> counted) {
        return copy == null || counted.contains(copy) ? 0 : copy.length();
    }

    // ── undo and redo ──

    /** Takes the newest step back. @return false when there is none, or it had no way back left (then it is gone) */
    public boolean undo() {
        HistoryEntry e = done.peek();
        if (e == null) return false;
        changedSinceOpen = true;
        if (e.action != null) {
            // The project as it is now, for a redo that has to work without the action: after a restart (STU-UNDO-a), or
            // when an older step from disk below this one puts a copy back and every action is let go (device 10-14).
            if (e.snapshotAfter == null && restorer != null && (e.snapshotBefore != null || copyOnlyBelowTop())) {
                e.snapshotAfter = restorer.captureSnapshot();
            }
            if (e.positionsAfter == null && keeper != null) e.positionsAfter = keeper.capturePositions();
            e.action.undo();
            positionsOwed = e.positionsBefore;
        } else if (e.snapshotBefore != null && restorer != null) {
            e.snapshotAfter = restorer.captureSnapshot();
            putBack(e.snapshotBefore);
        } else {
            return dead(done, "Undo");
        }
        done.pop();
        undone.push(e);
        thin(undone);
        return moved("Undone: ", e);
    }

    /** Does the last step taken back again. @return as {@link #undo} */
    public boolean redo() {
        HistoryEntry e = undone.peek();
        if (e == null) return false;
        changedSinceOpen = true;
        if (e.action != null) {
            e.action.execute();
            positionsOwed = e.positionsAfter;
        } else if (e.snapshotAfter != null && restorer != null) {
            putBack(e.snapshotAfter);
        } else {
            return dead(undone, "Redo");
        }
        undone.pop();
        done.push(e);
        return moved("Redone: ", e);
    }

    /**
     * Another project object takes over, equal to that copy. Every action still points at the old one, and would change it
     * unseen and say it had worked: they are let go on both sides, and the copies do the rest.
     */
    private void putBack(String copy) {
        restorer.restoreFromSnapshot(copy);
        positionsOwed = null;   // the copy has them exactly
        forgetActions();
        baseline = copy;
    }

    private void forgetActions() {
        for (HistoryEntry e : done) e.action = null;
        for (HistoryEntry e : undone) e.action = null;
    }

    private boolean moved(String how, HistoryEntry e) {
        refreshSoon(true);
        FLog.d(TAG, how + e.description + counts());
        changed();
        return true;
    }

    /** Never says it worked when it could not. */
    private boolean dead(ArrayDeque<HistoryEntry> from, String what) {
        FLog.w(TAG, what + " skipped an unrestorable entry: " + from.pop().description);
        changed();
        return false;
    }

    private boolean copyOnlyBelowTop() {
        HistoryEntry top = done.peek();
        for (HistoryEntry e : done) {
            if (e != top && e.action == null && e.snapshotBefore != null) return true;
        }
        return false;
    }

    /**
     * Puts the layers where the step just undone or redone had them. Called by the editor AFTER its structural bracket has
     * closed; inside undo() that ripple would move them a second time. @return whether there was anything to put back
     */
    public boolean applyPendingPositionRestore() {
        Object owed = positionsOwed;
        positionsOwed = null;
        if (owed == null || keeper == null) return false;
        keeper.restorePositions(owed);
        notePositions();
        return true;
    }

    /**
     * The editor is about to put another project object in place (Joybot's change came in): only steps with a copy stay, and
     * they stay by copy. A step without one is taken off rather than left as a row that does nothing.
     *
     * @return how many went
     */
    public int invalidateActionsForProjectSwap() {
        int before = done.size() + undone.size();
        done.removeIf(e -> e.snapshotBefore == null);
        undone.removeIf(e -> e.snapshotBefore == null);
        forgetActions();
        int gone = before - done.size() - undone.size();
        FLog.i(TAG, "Project swapped: " + gone + " steps without a copy dropped" + counts());
        changed();
        return gone;
    }

    // ── what the editor shows ──

    public boolean canUndo() { return !done.isEmpty(); }

    public boolean canRedo() { return !undone.isEmpty(); }

    public int getUndoCount() { return done.size(); }

    public int getRedoCount() { return undone.size(); }

    /** What Undo would take back, or null. */
    @Nullable
    public String peekUndoDescription() { return done.isEmpty() ? null : done.peek().description; }

    @Nullable
    public String peekRedoDescription() { return undone.isEmpty() ? null : undone.peek().description; }

    /** Oldest first, as it is saved. */
    @NonNull
    public List<HistoryEntry> getUndoHistory() {
        List<HistoryEntry> out = new ArrayList<>(done);
        Collections.reverse(out);
        return out;
    }

    /** The next redo first, as the history shows it. */
    @NonNull
    public List<HistoryEntry> getRedoHistory() { return new ArrayList<>(undone); }

    /**
     * Whether anything was done, undone or redone in this visit; loading the saved history does not count. Tells the editor
     * when an EMPTY history has to be saved: after every step was undone the file must be cleared, or they come back on the
     * next visit. Before any change, empty only means "not loaded yet", and saving that would wipe the file.
     */
    public boolean hasChangedSinceOpen() { return changedSinceOpen; }

    /** One more with every change, so the editor knows when the history on disk is behind. */
    public int getHistoryVersion() { return version; }

    // ── to disk and back ──

    /**
     * The undo steps to save, oldest first: those with a copy. Neighbours that share one copy (made in one spacing) are saved
     * as the newest of them, because after a restart the first press would take them all back and the others do nothing.
     */
    @NonNull
    public List<HistoryEntry> getUndoHistoryForPersist() {
        List<HistoryEntry> out = new ArrayList<>();
        for (HistoryEntry e : getUndoHistory()) {
            if (e.snapshotBefore == null) continue;
            int last = out.size() - 1;
            if (last >= 0 && out.get(last).snapshotBefore == e.snapshotBefore) out.set(last, e);
            else out.add(e);
        }
        return out;
    }

    /**
     * The redo steps to save, the next one first, up to the first that has no copies: a saved redo puts a whole project
     * back, so the step after a gap would bring the missing one with it.
     */
    @NonNull
    public List<HistoryEntry> getRedoHistoryForPersist() {
        List<HistoryEntry> out = new ArrayList<>();
        for (HistoryEntry e : undone) {
            if (e.snapshotBefore == null || e.snapshotAfter == null) break;
            out.add(e);
        }
        return out;
    }

    /** Saved undo steps, oldest first. */
    public void loadHistory(@NonNull List<String> descriptions, @NonNull List<String> snapshots) {
        loadHistory(descriptions, snapshots, Collections.emptyList());
    }

    /** @param aiFlags whose step each was; one that is missing (older files) was a person's */
    public void loadHistory(@NonNull List<String> descriptions, @NonNull List<String> snapshots, @NonNull List<Boolean> aiFlags) {
        done.clear();
        undone.clear();
        int n = Math.min(descriptions.size(), snapshots.size());
        for (int i = 0; i < n; i++) {   // the newest is pushed last and so stands on top
            done.push(new HistoryEntry(null, descriptions.get(i), snapshots.get(i), yes(aiFlags, i)));
        }
        FLog.d(TAG, "Loaded from disk" + counts());
        changed();
    }

    /** The same, and the saved redo steps, the next one first. */
    public void loadHistory(@NonNull List<String> descriptions, @NonNull List<String> snapshots, @NonNull List<Boolean> aiFlags,
                            @NonNull List<String> redoDescriptions, @NonNull List<String> redoBefore,
                            @NonNull List<String> redoAfter, @NonNull List<Boolean> redoAiFlags) {
        loadHistory(descriptions, snapshots, aiFlags);
        int n = Math.min(redoDescriptions.size(), Math.min(redoBefore.size(), redoAfter.size()));
        for (int i = n - 1; i >= 0; i--) {
            if (redoBefore.get(i) == null || redoAfter.get(i) == null) continue;
            HistoryEntry e = new HistoryEntry(null, redoDescriptions.get(i), redoBefore.get(i), yes(redoAiFlags, i));
            e.snapshotAfter = redoAfter.get(i);
            undone.push(e);
        }
        if (n > 0) changed();
    }

    private static boolean yes(List<Boolean> flags, int i) {
        return i < flags.size() && Boolean.TRUE.equals(flags.get(i));
    }

    private String counts() {
        return " (undo=" + done.size() + ", redo=" + undone.size() + ")";
    }

    private void changed() {
        version++;
        if (listener != null) listener.onUndoRedoStateChanged(canUndo(), canRedo());
    }
}
