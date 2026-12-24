package com.fadcam.ui.faditor.undo;

import com.fadcam.Log;
import com.fadcam.FLog;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * Manages undo/redo history for the Faditor editor.
 *
 * <p>Maintains two stacks: undo and redo. When a new action is performed,
 * it is pushed onto the undo stack and the redo stack is cleared (any
 * previously undone branch is discarded).</p>
 *
 * <p>Supports both action-based undo/redo (in-session, precise) and
 * snapshot-based undo/redo (persistent across sessions). When a project is
 * saved, snapshots of the project state are stored alongside each action
 * description. On reload, snapshot-only entries enable undo/redo without
 * the original {@link EditAction} objects.</p>
 *
 * <p>The history has a configurable maximum size to bound memory usage.</p>
 */
public class UndoManager {

    private static final String TAG = "UndoManager";
    // Each persistent snapshot is a FULL project-JSON string. For a large project
    // (many transcripts) that is multiple MB *each*; keeping 200 of them in memory
    // was hundreds of MB of heap → GC thrashing/OOM. In-session undo uses precise
    // per-action undo (cheap), so this cap only limits how far back undo reaches.
    private static final int DEFAULT_MAX_HISTORY = 50;
    // Spacing between full-project snapshot captures. In-session undo never needs the
    // snapshot (it replays the action); the snapshot only powers cross-session undo.
    // Capturing one on EVERY edit serialized multi-MB JSON on the UI thread per
    // trim/transition/move — the dominant per-edit stall on a large project. So the spacing
    // is CAPTURE_SPACING_FACTOR × what the last capture cost, capped at this: captures never
    // take more than about a tenth of the UI thread. A typical project serializes in a few
    // ms, so every edit gets its own capture, and its own step after a restart, even when
    // edits come fast (Note 9, 2026-10-23: 1-31 ms). Only a very large project still spaces
    // captures out, and there a burst of edits inside one spacing saves as one step.
    private static final long SNAPSHOT_MIN_INTERVAL_MS = 1500;
    private static final long CAPTURE_SPACING_FACTOR = 10;
    private long lastCaptureCostMs;

    // ── Deferred rolling baseline (audit 1.6) ────────────────────────
    // Cross-session undo restores a per-entry snapshot. That snapshot must be the state
    // BEFORE the edit. It cannot be captured inside recordAction: most call sites mutate the
    // model BEFORE recording (so a capture there is an AFTER state — the audit-1.6 bug), and
    // some structural actions even snapshot live timeline state in their own constructor, so
    // "just capture before recording" would corrupt them. Instead we keep a rolling baseline
    // — the project state as of the LAST edit — and hand it to each new entry as its
    // snapshotBefore. The baseline is (re)captured on the looper tick AFTER an edit handler
    // fully completes (via SnapshotRestorer.scheduleBaselineRefresh), so it reflects the final
    // post-edit state no matter whether the site recorded before or after mutating.
    @Nullable
    private String baselineSnapshot;
    private boolean baselineRefreshScheduled;
    private boolean baselineRefreshForce;
    // Bumped by every post. A posted refresh whose number is no longer current was superseded
    // (by a forced one after undo/redo, or by resetBaseline) and does nothing when it runs.
    private int baselineRefreshSeq;
    private long lastBaselineCaptureMs = -SNAPSHOT_MIN_INTERVAL_MS;
    // Total chars of retained project-JSON snapshots across the undo stack.
    // maxHistory alone is not enough of a cap: a large project serializes to
    // multiple MB per snapshot, so 50 snapshots is hundreds of MB of heap and
    // the app OOMs when the history is persisted. Entries past this budget keep
    // their in-session undo (action replay) but lose the snapshot; snapshot-only
    // entries past it are evicted entirely.
    private static final long MAX_SNAPSHOT_CHARS = 24_000_000L;

    @NonNull
    private final Deque<HistoryEntry> undoStack;

    @NonNull
    private final Deque<HistoryEntry> redoStack;

    private final int maxHistory;

    /** See {@link #hasChangedSinceOpen()}. */
    private boolean changedSinceOpen;

    /** Listener for undo/redo state changes (stack empty/non-empty). */
    @Nullable
    private OnStateChangedListener listener;

    /** Provider for capturing & restoring project snapshots (set by editor). */
    @Nullable
    private SnapshotRestorer snapshotRestorer;

    // ── Inner types ──────────────────────────────────────────────────

    /**
     * A single entry in the undo/redo history.
     *
     * <p>In-session entries have both {@code action} and {@code snapshotBefore}.
     * Entries loaded from disk have only {@code description} and {@code snapshotBefore}
     * (action is null). {@code snapshotAfter} is populated lazily during undo
     * to enable redo for snapshot-only entries.</p>
     */
    public static class HistoryEntry {
        /** The reversible action (null for entries loaded from disk). */
        @Nullable
        EditAction action;

        /** Human-readable description (e.g. "Rotated 90°"). */
        @NonNull
        String description;

        /** Project JSON snapshot captured BEFORE this action was applied. */
        @Nullable
        String snapshotBefore;

        /**
         * Project JSON snapshot captured AFTER this action was applied.
         * Set lazily during undo (captures current state before reverting).
         */
        @Nullable
        String snapshotAfter;

        /**
         * Where every layer object sat in time before / after this step (in session only, never
         * saved). Opaque to the manager: the editor's {@link PositionKeeper} makes and reads them.
         * Restored after an in-session undo or redo so layers land exactly where they were
         * (owner, 12-13: "undo didn't bring them back to the place they were originally at").
         */
        @Nullable
        Object positionsBefore;
        @Nullable
        Object positionsAfter;

        /**
         * True when this step was made by the AI assistant rather than by the user,
         * so the history list can colour it differently — "I did that, the AI did the
         * other thing" is the thing you want to see while scanning.
         */
        final boolean aiOrigin;

        HistoryEntry(@Nullable EditAction action,
                     @NonNull String description,
                     @Nullable String snapshotBefore) {
            this(action, description, snapshotBefore, false);
        }

        HistoryEntry(@Nullable EditAction action,
                     @NonNull String description,
                     @Nullable String snapshotBefore,
                     boolean aiOrigin) {
            this.action = action;
            this.description = description;
            this.snapshotBefore = snapshotBefore;
            this.aiOrigin = aiOrigin;
        }

        public @NonNull String getDescription() { return description; }
        public @Nullable String getSnapshotBefore() { return snapshotBefore; }
        /** What Redo restores for this step; null when it redoes by action only. */
        public @Nullable String getSnapshotAfter() { return snapshotAfter; }
        public boolean isAiOrigin() { return aiOrigin; }
    }

    /**
     * Callback to notify when undo/redo availability changes.
     */
    public interface OnStateChangedListener {
        /**
         * Called whenever the undo or redo stack changes.
         *
         * @param canUndo whether there are actions to undo
         * @param canRedo whether there are actions to redo
         */
        void onUndoRedoStateChanged(boolean canUndo, boolean canRedo);
    }

    /**
     * Interface for capturing and restoring project state snapshots.
     * Implemented by the editor activity.
     */
    public interface SnapshotRestorer {
        /**
         * Capture the current project state as a JSON string.
         *
         * @return project JSON, or null if capture is unavailable
         */
        @Nullable
        String captureSnapshot();

        /**
         * Restore the project from a JSON snapshot.
         * Must replace the project object and refresh all UI.
         *
         * @param projectJson the JSON string to restore from
         */
        void restoreFromSnapshot(@NonNull String projectJson);

        /**
         * Run {@code r} AFTER the current edit handler has fully completed — i.e. post it to
         * the main looper. The manager uses this to capture the rolling baseline for the NEXT
         * edit's before-state. Deferring it one tick is what makes the baseline correct
         * regardless of whether the call site recorded before or after mutating the model
         * (audit 1.6). The implementation may run {@code r} on the main thread.
         *
         * <p>{@code delayMs > 0} is the throttle's trailing edge: run {@code r} no sooner than
         * that, and never while a finger is down on the editor. A capture taken mid-drag would
         * hand the drag's own entry a half-dragged before-state; held until the finger lifts,
         * the drag records first and the capture sees its finished result.</p>
         */
        void scheduleBaselineRefresh(@NonNull Runnable r, long delayMs);
    }

    /**
     * Cheap record of where every layer object sits in time, taken after every edit (unlike the
     * throttled full snapshot). See {@code model.RiderPositions}.
     */
    public interface PositionKeeper {
        @Nullable Object capturePositions();
        void restorePositions(@NonNull Object positions);
    }

    @Nullable private PositionKeeper positionKeeper;
    /** Layer positions as of the last edit, the next recorded step's before-state. */
    @Nullable private Object positionBaseline;
    /** Set by an in-session undo/redo; applied by the editor once its own ripple pass has run. */
    @Nullable private Object pendingPositionRestore;

    public void setPositionKeeper(@Nullable PositionKeeper keeper) { this.positionKeeper = keeper; }

    /**
     * Put layers back where the last undo/redo step recorded them. The editor calls this AFTER its
     * structural (ripple) bracket closes: restoring inside undo() would have that ripple shift them
     * a second time. Returns true when a restore ran.
     */
    public boolean applyPendingPositionRestore() {
        Object p = pendingPositionRestore;
        pendingPositionRestore = null;
        if (p == null || positionKeeper == null) return false;
        positionKeeper.restorePositions(p);
        positionBaseline = positionKeeper.capturePositions();
        return true;
    }

    private void refreshPositionBaseline() {
        if (positionKeeper != null) positionBaseline = positionKeeper.capturePositions();
    }

    // ── Construction ─────────────────────────────────────────────────

    public UndoManager() {
        this(DEFAULT_MAX_HISTORY);
    }

    public UndoManager(int maxHistory) {
        this.maxHistory = maxHistory;
        this.undoStack = new ArrayDeque<>();
        this.redoStack = new ArrayDeque<>();
    }

    // ── Configuration ────────────────────────────────────────────────

    /**
     * Set the listener for state changes.
     */
    public void setOnStateChangedListener(@Nullable OnStateChangedListener listener) {
        this.listener = listener;
    }

    /**
     * Set the snapshot restorer (provided by the editor).
     * Must be set before any undo/redo operations involving snapshots.
     */
    public void setSnapshotRestorer(@Nullable SnapshotRestorer restorer) {
        this.snapshotRestorer = restorer;
    }

    // ── Recording ────────────────────────────────────────────────────

    /**
     * Record a new action. The action should already have been applied
     * to the model; this method just records it for undo.
     *
     * <p>Automatically captures a project snapshot (if a restorer is set)
     * to enable persistent undo across sessions.</p>
     *
     * <p>Clears the redo stack (new action forks a new branch).</p>
     *
     * @param action the action that was just performed
     */
    /**
     * Fold {@code extra} into the action already on top of the stack, so ONE user gesture stays
     * ONE undo press.
     *
     * <p>Needed when part of a gesture's consequence is decided ASYNCHRONOUSLY — the clip delete
     * records immediately, but what happens to the layer objects anchored to that clip is a
     * question the user answers in a dialog a moment later. Recording that answer as its own entry
     * made a single delete cost two undo presses, with the first one restoring objects that are
     * invisible because their clip is still gone.</p>
     *
     * <p>Order matters and is the obvious one: redo applies the original then the extra, undo
     * reverses the extra then the original. Keeps the top entry's cross-session snapshot, which is
     * still the correct pre-state for the whole gesture.</p>
     *
     * @return false if there is nothing on the stack to amend (caller should record normally).
     */
    public boolean amendTopAction(@NonNull EditAction extra) {
        HistoryEntry top = undoStack.peek();
        if (top == null) return false;
        // A step loaded from disk, an AI step, or any step after a snapshot restore has no action:
        // it restores by snapshot. Wrapping it called original.execute() on null the first time
        // the merged step was undone or redone, and turned a snapshot step into an action step
        // that could not restore anything (code review 2026-11-11). Nothing to merge into: the
        // caller records the change as a step of its own.
        if (top.action == null) return false;
        final EditAction original = top.action;
        EditAction combined = new EditAction() {
            @Override public void execute() { original.execute(); extra.execute(); }
            @Override public void undo() { extra.undo(); original.undo(); }
            @NonNull @Override public String getDescription() { return original.getDescription(); }
        };
        undoStack.pop();
        HistoryEntry merged = new HistoryEntry(combined, top.description, top.snapshotBefore, top.aiOrigin);
        // Without it the merged step forgot where the layers had stood, and Undo left them wherever the ripple put them
        // (a title and the sound kept with it stood 3 s off after a clip lifted to a layer came back, 12-23).
        merged.positionsBefore = top.positionsBefore;
        undoStack.push(merged);
        changedSinceOpen = true;
        scheduleBaselineRefresh(false);   // the next step starts from what this change left
        notifyListener();
        return true;
    }

    /** {@link #amendTopAction}, or a step of its own when there is nothing it can be merged into. */
    public void amendOrRecord(@NonNull EditAction extra) {
        if (!amendTopAction(extra)) recordAction(extra);
    }

    /**
     * One-shot: fold the NEXT {@link #recordAction} into the entry already on top instead of
     * pushing a new one, so a single physical gesture costs a single undo press.
     *
     * <p>The dislodge is the case this exists for. Pulling a clip off the spine and dragging it
     * somewhere is ONE gesture to the user, but two mutations to the model — the demote records
     * an action, then the drop records another — so it cost TWO undo presses, and the first press
     * left the clip on a layer at a position the user never chose. Worse than either end state.</p>
     *
     * <p>Set at the point of adoption rather than at the drop, because only the gesture's START
     * knows the two mutations belong together. Consumed by the next record; cleared unconditionally
     * when the drag ends, so a drop that records NOTHING cannot leave it armed for an unrelated
     * later edit.</p>
     */
    public void mergeNextIntoTop() { mergeNextIntoTop = true; }

    /** Disarm {@link #mergeNextIntoTop} — always called when the drag ends, commit or cancel. */
    public void clearMergeNextIntoTop() { mergeNextIntoTop = false; }

    private boolean mergeNextIntoTop;

    public void recordAction(@NonNull EditAction action) {
        if (mergeNextIntoTop) {
            mergeNextIntoTop = false;
            // amendTopAction returns false only if the stack is EMPTY, in which case there is
            // nothing to merge into and a normal push is exactly right — fall through.
            if (amendTopAction(action)) return;
        }
        // The snapshot for cross-session undo is the state BEFORE this edit. We do NOT capture
        // it here — the model is usually already mutated by now (audit 1.6). Instead we hand
        // this entry the rolling baseline (the state captured on the tick after the PREVIOUS
        // edit) and schedule the next baseline capture for the tick after THIS edit completes.
        String before = baselineSnapshot;
        if (before == null && snapshotRestorer != null) {
            // No baseline yet — the editor did not call resetBaseline (e.g. the very first
            // edit of a brand-new project). Best-effort seed. If this call site mutated before
            // recording, this is an after-state, so this ONE entry won't undo across a restart;
            // but it seeds the baseline so every subsequent entry is a true pre-state.
            long t0 = clockNow();
            before = snapshotRestorer.captureSnapshot();
            baselineSnapshot = before;
            lastBaselineCaptureMs = clockNow();
            lastCaptureCostMs = lastBaselineCaptureMs - t0;
        }

        HistoryEntry entry = new HistoryEntry(action, action.getDescription(), before);
        entry.positionsBefore = positionBaseline;
        undoStack.push(entry);
        redoStack.clear();
        changedSinceOpen = true;

        // Trim history if exceeding max
        while (undoStack.size() > maxHistory) {
            ((ArrayDeque<HistoryEntry>) undoStack).removeLast();
        }
        enforceSnapshotBudget();

        // Capture the post-edit state as the baseline for the NEXT edit — but only after the
        // whole handler unwinds (deferred), and throttled so rapid editing doesn't serialize
        // the multi-MB project every step.
        scheduleBaselineRefresh(false);

        FLog.d(TAG, "Recorded: " + action.getDescription()
                + " (undo=" + undoStack.size() + ", redo=0"
                + ", before=" + (before != null) + ")");
        notifyListener();
    }

    /** Wall clock for the baseline throttle (elapsedRealtime; stubbed in the JVM harness). */
    private long clockNow() {
        return android.os.SystemClock.elapsedRealtime();
    }

    /**
     * (Re)establish the rolling baseline from the current project state. The editor MUST call
     * this once the project is loaded and displayed (before the user can edit) and again after
     * any full project swap (e.g. an AI reload) — so the first edit afterwards records a true
     * pre-state. Captures immediately; resets the throttle so the next post-edit refresh fires.
     *
     * <p>Deliberately SYNCHRONOUS. Deferring it would leave a window in which an edit records
     * against a null baseline (new project) or — far worse, after an AI swap — the PREVIOUS
     * project's baseline, so undoing that edit after a restart would silently discard the whole
     * AI step. The cost is one project serialize at load; {@code BASELINE} logs measure it, so
     * the large-project impact is data rather than guesswork.</p>
     */
    public void resetBaseline() {
        refreshPositionBaseline();
        if (snapshotRestorer == null) return;
        long t0 = clockNow();
        String snap = snapshotRestorer.captureSnapshot();
        lastCaptureCostMs = clockNow() - t0;
        FLog.d(TAG, "BASELINE reset: " + lastCaptureCostMs + "ms, "
                + (snap == null ? -1 : snap.length()) + " chars");
        if (snap != null) {
            baselineSnapshot = snap;
            // Let the next post-edit refresh capture even if it lands soon: the just-taken
            // baseline must not throttle-suppress the first edit's after-state.
            lastBaselineCaptureMs = clockNow() - SNAPSHOT_MIN_INTERVAL_MS;
        }
        baselineRefreshSeq++; // a refresh still posted is superseded by this capture
        baselineRefreshScheduled = false;
        baselineRefreshForce = false;
    }

    /**
     * Ask the restorer to run {@link #refreshBaselineNow()} on the tick after the current edit
     * handler completes. Deduped by {@link #baselineRefreshScheduled} so a burst of edits posts
     * at most one refresh (it captures the latest state). {@code force} bypasses the throttle —
     * used after undo/redo, which are discrete and must leave an exact baseline behind — and
     * does not wait behind a deferred refresh: the next edit records against the baseline at once.
     */
    private void scheduleBaselineRefresh(boolean force) {
        if (snapshotRestorer == null) return;
        if (force) baselineRefreshForce = true;
        if (baselineRefreshScheduled && !force) return;
        postBaselineRefresh(0);
    }

    private void postBaselineRefresh(long delayMs) {
        baselineRefreshScheduled = true;
        final int seq = ++baselineRefreshSeq;
        snapshotRestorer.scheduleBaselineRefresh(() -> {
            if (seq == baselineRefreshSeq) refreshBaselineNow();
        }, delayMs);
    }

    /** Deferred: capture the current project state as the baseline for the next edit. */
    private void refreshBaselineNow() {
        baselineRefreshScheduled = false;
        // Layer positions are cheap: never throttled, so every step has its own exact before-state.
        refreshPositionBaseline();
        boolean force = baselineRefreshForce;
        baselineRefreshForce = false;
        if (snapshotRestorer == null) return;
        long now = clockNow();
        long spacing = Math.min(SNAPSHOT_MIN_INTERVAL_MS, CAPTURE_SPACING_FACTOR * lastCaptureCostMs);
        long wait = spacing - (now - lastBaselineCaptureMs);
        if (!force && wait > 0) {
            // Throttled: DEFER the capture to the end of the window, never drop it. Dropped, the
            // baseline stayed at this edit's before-state until some LATER edit refreshed it, so
            // that later edit, however much later, recorded the same before-state: after a
            // restart one undo press reverted both, and this edit's own row was gone.
            FLog.d(TAG, "BASELINE refresh deferred " + wait + "ms");
            postBaselineRefresh(wait);
            return;
        }
        String snap = snapshotRestorer.captureSnapshot();
        lastCaptureCostMs = clockNow() - now;
        FLog.d(TAG, "BASELINE refresh: " + lastCaptureCostMs + "ms, "
                + (snap == null ? -1 : snap.length()) + " chars, force=" + force);
        if (snap != null) {
            baselineSnapshot = snap;
            lastBaselineCaptureMs = now;
        }
    }

    /**
     * Walk the undo stack newest-first and enforce {@link #MAX_SNAPSHOT_CHARS}
     * across retained snapshots. Over-budget in-session entries just drop their
     * snapshot (action replay still undoes them); over-budget snapshot-only
     * entries (loaded from disk) are removed — without a snapshot they are
     * un-undoable dead weight.
     */
    private void enforceSnapshotBudget() {
        long total = 0;
        // Count each distinct snapshot String ONCE. Rolling-baseline entries recorded in the
        // same throttle window share one String object (audit 1.6); per-entry summing would
        // over-count that shared snapshot and evict distinct older ones to fit a phantom total.
        java.util.Set<String> counted =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        // ArrayDeque push() = addFirst(), so iteration order is newest → oldest.
        java.util.Iterator<HistoryEntry> it = undoStack.iterator();
        while (it.hasNext()) {
            HistoryEntry e = it.next();
            long len = 0;
            if (e.snapshotBefore != null && !counted.contains(e.snapshotBefore)) {
                len += e.snapshotBefore.length();
            }
            if (e.snapshotAfter != null && !counted.contains(e.snapshotAfter)) {
                len += e.snapshotAfter.length();
            }
            if (len == 0) continue; // nothing new (no snapshots, or all already counted)
            if (total + len > MAX_SNAPSHOT_CHARS && total > 0) {
                if (e.action != null) {
                    e.snapshotBefore = null;
                    e.snapshotAfter = null;
                } else {
                    it.remove();
                }
            } else {
                total += len;
                if (e.snapshotBefore != null) counted.add(e.snapshotBefore);
                if (e.snapshotAfter != null) counted.add(e.snapshotAfter);
            }
        }
    }

    /**
     * The redo stack's share of {@link #MAX_SNAPSHOT_CHARS}, nearest redo first (STU-UNDO-a: every
     * undo press now keeps an after-state there). Past the budget an in-session step keeps its
     * action and drops its snapshots (it still redoes in this visit but is not saved); a step
     * that can only redo by snapshot is removed, as on the undo side.
     */
    private void enforceRedoSnapshotBudget() {
        long total = 0;
        java.util.Set<String> counted =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        java.util.Iterator<HistoryEntry> it = redoStack.iterator(); // nearest redo first
        while (it.hasNext()) {
            HistoryEntry e = it.next();
            long len = 0;
            if (e.snapshotBefore != null && !counted.contains(e.snapshotBefore)) len += e.snapshotBefore.length();
            if (e.snapshotAfter != null && !counted.contains(e.snapshotAfter)) len += e.snapshotAfter.length();
            if (len == 0) continue;
            if (total + len > MAX_SNAPSHOT_CHARS && total > 0) {
                if (e.action != null) {
                    e.snapshotBefore = null;
                    e.snapshotAfter = null;
                } else {
                    it.remove();
                }
            } else {
                total += len;
                if (e.snapshotBefore != null) counted.add(e.snapshotBefore);
                if (e.snapshotAfter != null) counted.add(e.snapshotAfter);
            }
        }
    }

    // ── Undo / Redo ──────────────────────────────────────────────────

    /**
     * Undo the most recent action.
     *
     * <p>For in-session entries (action != null), calls {@link EditAction#undo()}.
     * For snapshot-only entries (loaded from disk), restores via
     * {@link SnapshotRestorer#restoreFromSnapshot(String)}.</p>
     *
     * @return true if an action was undone, false if nothing to undo
     */
    public boolean undo() {
        if (undoStack.isEmpty()) {
            FLog.d(TAG, "Nothing to undo");
            return false;
        }

        HistoryEntry entry = undoStack.peek();
        boolean applied = false;
        changedSinceOpen = true; // the entry leaves the stack either way

        if (entry.action != null) {
            // In-session: precise action-based undo.
            //
            // If an older, snapshot-only entry sits below this one, a later undo of it restores a
            // snapshot and invalidates every action, this one's included, and then this entry
            // could never be redone (device 2026-10-14: "Redo skipped an unrestorable entry: Add
            // clip" after undoing past the session start). Keep its after-state so redo falls back
            // to the snapshot.
            //
            // STU-UNDO-a: and whenever it has a before-state, because the redo step is now saved
            // with the project and a saved redo step restores by snapshot. Without it, one Undo
            // and then leaving the editor lost the undone step for good (Note 9, 12-10: reopened,
            // Redo 0). One capture per press, the cost an undo of a step from disk always had.
            if (entry.snapshotAfter == null && snapshotRestorer != null
                    && (entry.snapshotBefore != null || hasSnapshotOnlyEntryBelow())) {
                entry.snapshotAfter = snapshotRestorer.captureSnapshot();
            }
            if (entry.positionsAfter == null && positionKeeper != null) {
                entry.positionsAfter = positionKeeper.capturePositions();
            }
            entry.action.undo();
            pendingPositionRestore = entry.positionsBefore;
            applied = true;
            FLog.d(TAG, "Undone (action): " + entry.description);
        } else if (entry.snapshotBefore != null && snapshotRestorer != null) {
            // Loaded from disk / AI checkpoint: snapshot-based undo. Capture the current state
            // as "after" (for redo) BEFORE overwriting it.
            entry.snapshotAfter = snapshotRestorer.captureSnapshot();
            snapshotRestorer.restoreFromSnapshot(entry.snapshotBefore);
            pendingPositionRestore = null;   // the snapshot already holds exact positions
            // The restore swapped in a fresh object graph, so every action still on EITHER
            // stack now closes over orphaned objects — replaying one would silently mutate a
            // detached model and report success. Drop those action refs; the snapshots restore
            // by value and don't care about identity. (The redo side was already handled here;
            // invalidating the UNDO side too is the audit-1.6 alongside-hazard.)
            invalidateActions(redoStack);
            invalidateActions(undoStack);
            // We are now IN entry.snapshotBefore, which is exactly the baseline the next edit
            // should record as its before-state.
            baselineSnapshot = entry.snapshotBefore;
            applied = true;
            FLog.d(TAG, "Undone (snapshot): " + entry.description);
        }

        if (!applied) {
            // Neither an action nor a snapshot to restore (e.g. a budget-evicted snapshot).
            // Drop the dead entry and DON'T report success — undo must not lie or advance redo
            // with an entry it cannot honour.
            undoStack.pop();
            FLog.w(TAG, "Undo skipped an unrestorable entry: " + entry.description);
            notifyListener();
            return false;
        }

        undoStack.pop();
        redoStack.push(entry);
        enforceRedoSnapshotBudget();
        // The project changed; refresh the baseline (forced, since undo is discrete) so the
        // next recorded edit's before-state matches what is now on screen.
        scheduleBaselineRefresh(true);

        FLog.d(TAG, "(undo=" + undoStack.size() + ", redo=" + redoStack.size() + ")");
        notifyListener();
        return true;
    }

    /**
     * Redo the most recently undone action.
     *
     * <p>For in-session entries, calls {@link EditAction#execute()}.
     * For snapshot-only entries, restores the "after" snapshot.</p>
     *
     * @return true if an action was redone, false if nothing to redo
     */
    public boolean redo() {
        if (redoStack.isEmpty()) {
            FLog.d(TAG, "Nothing to redo");
            return false;
        }

        HistoryEntry entry = redoStack.peek();
        boolean applied = false;
        changedSinceOpen = true;

        if (entry.action != null) {
            // In-session: precise action-based redo
            entry.action.execute();
            pendingPositionRestore = entry.positionsAfter;
            applied = true;
            FLog.d(TAG, "Redone (action): " + entry.description);
        } else if (entry.snapshotAfter != null && snapshotRestorer != null) {
            // Loaded from disk: snapshot-based redo. Same orphan hazard as undo — the restore
            // swaps the object graph, so drop stale action refs on both stacks.
            snapshotRestorer.restoreFromSnapshot(entry.snapshotAfter);
            pendingPositionRestore = null;
            invalidateActions(undoStack);
            invalidateActions(redoStack);
            baselineSnapshot = entry.snapshotAfter;
            applied = true;
            FLog.d(TAG, "Redone (snapshot): " + entry.description);
        }

        if (!applied) {
            redoStack.pop();
            FLog.w(TAG, "Redo skipped an unrestorable entry: " + entry.description);
            notifyListener();
            return false;
        }

        redoStack.pop();
        undoStack.push(entry);
        scheduleBaselineRefresh(true);

        FLog.d(TAG, "(undo=" + undoStack.size() + ", redo=" + redoStack.size() + ")");
        notifyListener();
        return true;
    }

    // ── Queries ──────────────────────────────────────────────────────

    /** Whether there are actions to undo. */
    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    /** Whether there are actions to redo. */
    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    /** Number of actions that can be undone. */
    public int getUndoCount() {
        return undoStack.size();
    }

    /** Number of actions that can be redone. */
    public int getRedoCount() {
        return redoStack.size();
    }

    /** Get the description of the action that would be undone. */
    @Nullable
    public String peekUndoDescription() {
        return undoStack.isEmpty() ? null : undoStack.peek().description;
    }

    /** Get the description of the action that would be redone. */
    @Nullable
    public String peekRedoDescription() {
        return redoStack.isEmpty() ? null : redoStack.peek().description;
    }

    /** Clear all history. */
    public void clear() {
        undoStack.clear();
        redoStack.clear();
        FLog.d(TAG, "History cleared");
        notifyListener();
    }

    /** Total number of recorded entries (undo + redo). */
    public int size() {
        return undoStack.size() + redoStack.size();
    }

    /**
     * True once an edit, undo, redo or AI step has changed the stacks in this editor visit.
     * Loading the saved history does not count.
     *
     * <p>Tells the editor when an EMPTY undo history must still be saved: undoing every step
     * has to clear the file, or reopening offers the undone steps again, each one restoring a
     * state from the far side of edits that were already taken back. Before any change an
     * empty list means "not loaded yet", and saving it would wipe the history on disk.</p>
     */
    public boolean hasChangedSinceOpen() {
        return changedSinceOpen;
    }

    /**
     * Goes up by one with every change to the stacks (edit, undo, redo, AI step, load). The
     * editor saves the undo history with each project save whose version differs from the
     * last one it wrote, so the history on disk keeps pace with the project after a crash.
     */
    public int getHistoryVersion() {
        return historyVersion;
    }

    private int historyVersion;

    // ── Persistence ──────────────────────────────────────────────────

    /**
     * Get the undo history as a serializable list (bottom-to-top order).
     * Used by {@code ProjectStorage} to persist undo history alongside
     * the project file.
     *
     * @return list of history entries (oldest first)
     */
    @NonNull
    public List<HistoryEntry> getUndoHistory() {
        // ArrayDeque iteration is top-to-bottom (LIFO); reverse for persistence
        List<HistoryEntry> list = new ArrayList<>(undoStack);
        // Reverse so oldest is first
        java.util.Collections.reverse(list);
        return list;
    }

    /**
     * Persist-ready history: oldest-first, snapshot-bearing only, with throttle-collapsed
     * duplicates removed. When several edits land inside one baseline-throttle window they all
     * receive the SAME {@code snapshotBefore} object (the baseline never refreshed between
     * them). Persisting all of them would, after a restart, make one undo restore the shared
     * pre-state (correct) and the rest silent no-ops. Keeping only the most-recent of each such
     * run collapses a throttle burst into ONE honest undo step — the sub-second granularity was
     * never captured anyway (that is the price of not serializing the project on every edit).
     *
     * <p>Dedup is by reference identity: same-window entries literally share the baseline
     * String, and entries reloaded from disk are already distinct + already deduped.</p>
     */
    @NonNull
    public List<HistoryEntry> getUndoHistoryForPersist() {
        List<HistoryEntry> ordered = getUndoHistory(); // oldest-first
        List<HistoryEntry> out = new ArrayList<>(ordered.size());
        for (HistoryEntry e : ordered) {
            if (e.snapshotBefore == null) continue;
            if (!out.isEmpty() && out.get(out.size() - 1).snapshotBefore == e.snapshotBefore) {
                out.set(out.size() - 1, e); // newest description wins for the shared pre-state
            } else {
                out.add(e);
            }
        }
        return out;
    }

    /**
     * Get the redo history, ordered so that index 0 is the entry that would be
     * redone NEXT (i.e. top of the redo stack), index 1 the one after that, etc.
     * This is the reverse chronological order used by the history popup (nearest
     * redo first), as opposed to {@link #getUndoHistory()} which is oldest-first
     * for persistence.
     *
     * @return list of redo entries, nearest-redo-first
     */
    @NonNull
    public List<HistoryEntry> getRedoHistory() {
        // ArrayDeque iteration is top-to-bottom (LIFO), i.e. the next redo first.
        // That's exactly the order we want here, so no reversal needed.
        return new ArrayList<>(redoStack);
    }

    /**
     * Load undo history from persisted data (oldest first).
     * Creates snapshot-only entries (no {@link EditAction}) that enable
     * undo via snapshot restoration.
     *
     * @param descriptions ordered list of action descriptions (oldest first)
     * @param snapshots    ordered list of project JSON snapshots (oldest first)
     */
    public void loadHistory(@NonNull List<String> descriptions,
                            @NonNull List<String> snapshots) {
        loadHistory(descriptions, snapshots, java.util.Collections.emptyList());
    }

    /**
     * @param aiFlags parallel to the other two (may be shorter/empty — missing entries read
     *                as user-authored, which is what pre-existing sidecars contain)
     */
    public void loadHistory(@NonNull List<String> descriptions,
                            @NonNull List<String> snapshots,
                            @NonNull List<Boolean> aiFlags) {
        loadHistoryUndoSide(descriptions, snapshots, aiFlags);
    }

    /**
     * Persist-ready redo steps, the next redo first (STU-UNDO-a). Only steps that can redo by
     * snapshot, and only up to the first that cannot: a saved redo restores a whole state, so a
     * gap would make the redo after it bring back the skipped step too.
     */
    @NonNull
    public List<HistoryEntry> getRedoHistoryForPersist() {
        List<HistoryEntry> out = new ArrayList<>();
        for (HistoryEntry e : redoStack) { // nearest redo first
            if (e.snapshotBefore == null || e.snapshotAfter == null) break;
            out.add(e);
        }
        return out;
    }

    /**
     * The undo steps as {@link #loadHistory(List, List, List)}, then the saved redo steps
     * (parallel lists, the next redo first), loaded as steps that redo by snapshot.
     */
    public void loadHistory(@NonNull List<String> descriptions,
                            @NonNull List<String> snapshots,
                            @NonNull List<Boolean> aiFlags,
                            @NonNull List<String> redoDescriptions,
                            @NonNull List<String> redoBefore,
                            @NonNull List<String> redoAfter,
                            @NonNull List<Boolean> redoAiFlags) {
        loadHistoryUndoSide(descriptions, snapshots, aiFlags);
        int count = Math.min(redoDescriptions.size(), Math.min(redoBefore.size(), redoAfter.size()));
        // Deepest first, so the next redo ends on top.
        for (int i = count - 1; i >= 0; i--) {
            if (redoBefore.get(i) == null || redoAfter.get(i) == null) continue;
            boolean ai = i < redoAiFlags.size() && Boolean.TRUE.equals(redoAiFlags.get(i));
            HistoryEntry entry = new HistoryEntry(null, redoDescriptions.get(i), redoBefore.get(i), ai);
            entry.snapshotAfter = redoAfter.get(i);
            redoStack.push(entry);
        }
        if (count > 0) {
            FLog.d(TAG, "Loaded " + redoStack.size() + " redo entries from disk");
            notifyListener();
        }
    }

    private void loadHistoryUndoSide(@NonNull List<String> descriptions,
                                     @NonNull List<String> snapshots,
                                     @NonNull List<Boolean> aiFlags) {
        clear();
        int count = Math.min(descriptions.size(), snapshots.size());
        // Oldest first, pushed with push() — i.e. addFirst, the SAME end recordAction uses
        // and the end undo() pops from — so the newest edit ends up on top, which is what
        // this loop always intended.
        //
        // It used to addLast() here, which is the opposite end, so a reloaded history came
        // back INVERTED: after a restart the nearest undo was the OLDEST edit and the
        // history popup listed everything upside down. Measured on the Note 9 — a trim
        // followed by an AI step reloaded as "-1 Trim, -2 AI" when the AI step was the
        // most recent thing that happened.
        for (int i = 0; i < count; i++) {
            boolean ai = i < aiFlags.size() && Boolean.TRUE.equals(aiFlags.get(i));
            HistoryEntry entry = new HistoryEntry(null, descriptions.get(i), snapshots.get(i), ai);
            undoStack.push(entry);
        }
        FLog.d(TAG, "Loaded " + count + " history entries from disk");
        notifyListener();
    }

    /**
     * Record the AI assistant's work as ONE undoable step, captured from the state the
     * project is in RIGHT NOW — so this must be called BEFORE the editor swaps in the
     * reloaded project.
     *
     * <p>Snapshot-based on purpose: the AI edits a separate copy of the project on disk, so
     * there is no {@link EditAction} that could describe the change against the live object
     * graph. Restoring the pre-AI snapshot is the only faithful inverse.</p>
     *
     * @param description what the AI did, for the history row
     * @return true if the step was recorded; false when no snapshot could be taken (in which
     *         case there is nothing honest to offer and no row is added)
     */
    public boolean recordAiCheckpoint(@NonNull String description) {
        if (snapshotRestorer == null) return false;
        String snapshot;
        try {
            snapshot = snapshotRestorer.captureSnapshot();
        } catch (Exception e) {
            FLog.e(TAG, "AI checkpoint: snapshot capture failed", e);
            return false;
        }
        return recordAiCheckpoint(description, snapshot);
    }

    /**
     * Record an AI step whose BEFORE state the caller already holds — the second and later
     * Joybot requests of one chat visit, each captured from disk by the chat before it ran, so
     * every request becomes its own undo step instead of one step for the whole visit.
     */
    public boolean recordAiCheckpoint(@NonNull String description, @Nullable String snapshot) {
        return pushSnapshotStep(description, snapshot, true);
    }

    /**
     * A person's edit that rebuilds too much of the project to describe as an {@link EditAction}
     * (a transcript paragraph dragged to a new place splits and reorders clips): ONE step that
     * restores {@code snapshotBefore} by value. Like an AI step, but not marked as Joybot's.
     */
    public boolean recordSnapshotStep(@NonNull String description, @Nullable String snapshotBefore) {
        return pushSnapshotStep(description, snapshotBefore, false);
    }

    private boolean pushSnapshotStep(@NonNull String description, @Nullable String snapshot, boolean ai) {
        if (snapshot == null) return false;

        undoStack.push(new HistoryEntry(null, description, snapshot, ai));
        redoStack.clear();
        changedSinceOpen = true;
        while (undoStack.size() > maxHistory) {
            ((ArrayDeque<HistoryEntry>) undoStack).removeLast();
        }
        enforceSnapshotBudget();
        // A person's snapshot step happens in this editor, so the next edit's before-state is
        // the state just after it (an AI step is followed by a project swap that resets it).
        if (!ai) scheduleBaselineRefresh(false);
        FLog.i(TAG, (ai ? "Recorded AI checkpoint: " : "Recorded snapshot step: ") + description
                + " (undo=" + undoStack.size() + ", redo=0)");
        notifyListener();
        return true;
    }

    /** Joybot's step on top has grown ("Joybot's transcript" is now "Joybot's 14 cuts and the transcript"): its name follows. */
    public void renameTopAi(@NonNull String description) {
        HistoryEntry top = undoStack.peek();
        if (top == null || !top.aiOrigin || top.description.equals(description)) return;
        top.description = description;
        notifyListener();
    }

    /** Completes a before-state the editor alone can supply (see {@link #completeTopAiBefore}). */
    public interface BeforeCompleter {
        /** @return the completed snapshot, or the same string when nothing is missing. */
        @NonNull String complete(@NonNull String snapshotBefore);
    }

    /**
     * Let the editor finish the BEFORE of the AI step on top of the stack. Joybot's chat parks
     * each request's before as {@code project.json} alone, but timeline marks live beside that
     * file, so undoing such a step restored everything except the marks: a mark Joybot added
     * stayed after Undo (Note 9, 10-28). The editor still holds the marks as they were before it
     * took the change in, and adds them here. Only an AI step is touched, and only by value.
     *
     * @return true when the top entry is an AI step and was offered to {@code completer}.
     */
    public boolean completeTopAiBefore(@NonNull BeforeCompleter completer) {
        HistoryEntry top = undoStack.peek();
        if (top == null || !top.aiOrigin || top.snapshotBefore == null) return false;
        top.snapshotBefore = completer.complete(top.snapshotBefore);
        return true;
    }

    /**
     * The editor is about to replace the whole project object (an AI edit landed on disk).
     * Every {@link EditAction} on both stacks closes over the OUTGOING model objects, so
     * replaying one would mutate an orphan: the undo would report success and change
     * nothing. Drop those references and keep only what can still be honoured — the
     * snapshots, which restore by value and do not care about object identity.
     *
     * <p>Entries with neither an action nor a snapshot are REMOVED rather than kept as dead
     * rows: {@code recordAction} skips the snapshot when one was taken too recently, so such
     * entries exist and would otherwise sit in the history doing nothing when tapped.</p>
     *
     * @return the number of entries dropped as unhonourable
     */
    public int invalidateActionsForProjectSwap() {
        int dropped = replaceWithSnapshotOnly(undoStack) + replaceWithSnapshotOnly(redoStack);
        FLog.i(TAG, "Project swapped under the undo stack: actions invalidated, "
                + dropped + " unrestorable entr(ies) dropped (undo=" + undoStack.size()
                + ", redo=" + redoStack.size() + ")");
        notifyListener();
        return dropped;
    }

    /** Null every action in {@code stack} and drop entries that have no snapshot to fall back on. */
    private int replaceWithSnapshotOnly(@NonNull Deque<HistoryEntry> stack) {
        List<HistoryEntry> kept = new ArrayList<>(stack.size());
        int dropped = 0;
        for (HistoryEntry entry : stack) { // iteration order is top-to-bottom
            if (entry.snapshotBefore == null) {
                dropped++;
                continue;
            }
            entry.action = null;
            kept.add(entry);
        }
        stack.clear();
        // kept is top-to-bottom; addLast preserves that order.
        for (HistoryEntry entry : kept) ((ArrayDeque<HistoryEntry>) stack).addLast(entry);
        return dropped;
    }

    // ── Internal ─────────────────────────────────────────────────────

    /**
     * After a snapshot-based project restore, action references on either stack point to stale
     * model objects (the graph was replaced). Null them out so undo/redo fall back to snapshot
     * restoration, which restores by value and is immune to the swap.
     */
    /** True when the undo stack, under its top entry, holds an entry that can only undo by snapshot. */
    private boolean hasSnapshotOnlyEntryBelow() {
        boolean top = true;
        for (HistoryEntry e : undoStack) {
            if (top) { top = false; continue; }
            if (e.action == null && e.snapshotBefore != null) return true;
        }
        return false;
    }

    private void invalidateActions(@NonNull Deque<HistoryEntry> stack) {
        int n = 0;
        for (HistoryEntry entry : stack) {
            if (entry.action != null) { entry.action = null; n++; }
        }
        if (n > 0) FLog.d(TAG, "Invalidated " + n + " stale action ref(s) after snapshot restore");
    }

    private void notifyListener() {
        historyVersion++; // every change to either stack passes through here
        if (listener != null) {
            listener.onUndoRedoStateChanged(canUndo(), canRedo());
        }
    }
}
