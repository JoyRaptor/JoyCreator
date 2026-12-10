package com.fadcam.ui.faditor.project;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.undo.UndoManager;

import java.util.ArrayList;
import java.util.List;

/**
 * The editor's undo and redo steps to and from the project folder (undo_history.json), in one
 * place the JVM harness drives as the editor does.
 *
 * <p>STU-UNDO-a (Note 9, 12-10): undo steps were saved with the project and redo steps were not.
 * One Undo press, then leaving the editor (or Android closing it), saved the undone state and
 * forgot the step: reopened, Undo 0 and Redo 0, the step gone for good. Redo steps are saved now
 * too, as whole before/after states, so Redo after reopening brings the step back.</p>
 */
public final class UndoHistorySidecar {

    private UndoHistorySidecar() {}

    /**
     * Save the history if there is any, or if the stacks changed in this visit (an emptied history
     * must clear the file, or reopening offers undone steps again). Before any change an empty
     * history can mean "not loaded yet", and writing it would wipe the file.
     *
     * @param sync true on the leave-the-editor paths, where the bytes must be on disk at return
     * @return true when a write was made or queued
     */
    public static boolean save(@NonNull ProjectStorage storage, @NonNull String projectId,
                               @NonNull UndoManager undo, boolean sync) {
        List<UndoManager.HistoryEntry> history = undo.getUndoHistoryForPersist();
        List<UndoManager.HistoryEntry> redoSteps = undo.getRedoHistoryForPersist();
        if (history.isEmpty() && redoSteps.isEmpty() && !undo.hasChangedSinceOpen()) return false;
        List<String> descriptions = new ArrayList<>();
        List<String> snapshots = new ArrayList<>();
        List<Boolean> aiFlags = new ArrayList<>();
        for (UndoManager.HistoryEntry entry : history) {
            descriptions.add(entry.getDescription());
            snapshots.add(entry.getSnapshotBefore());
            aiFlags.add(entry.isAiOrigin());
        }
        List<ProjectStorage.RedoStep> redo = new ArrayList<>();
        for (UndoManager.HistoryEntry entry : redoSteps) {
            redo.add(new ProjectStorage.RedoStep(entry.getDescription(),
                    entry.getSnapshotBefore(), entry.getSnapshotAfter(), entry.isAiOrigin()));
        }
        if (sync) {
            return storage.saveUndoHistory(projectId, descriptions, snapshots, aiFlags, redo);
        }
        storage.saveUndoHistoryAsync(projectId, descriptions, snapshots, aiFlags, redo);
        return true;
    }

    /**
     * Load the saved undo and redo steps into {@code undo} (as steps that restore by snapshot).
     *
     * @return the number of steps loaded, undo plus redo (0 when there is no history)
     */
    public static int load(@NonNull ProjectStorage storage, @NonNull String projectId,
                           @NonNull UndoManager undo) {
        List<String> descriptions = new ArrayList<>();
        List<String> snapshots = new ArrayList<>();
        List<Boolean> aiFlags = new ArrayList<>();
        List<ProjectStorage.RedoStep> redo = new ArrayList<>();
        if (!storage.loadUndoHistory(projectId, descriptions, snapshots, aiFlags, redo)) return 0;
        List<String> redoDescriptions = new ArrayList<>();
        List<String> redoBefore = new ArrayList<>();
        List<String> redoAfter = new ArrayList<>();
        List<Boolean> redoAi = new ArrayList<>();
        for (ProjectStorage.RedoStep r : redo) {
            redoDescriptions.add(r.description);
            redoBefore.add(r.before);
            redoAfter.add(r.after);
            redoAi.add(r.ai);
        }
        undo.loadHistory(descriptions, snapshots, aiFlags, redoDescriptions, redoBefore, redoAfter, redoAi);
        return undo.getUndoCount() + undo.getRedoCount();
    }
}
