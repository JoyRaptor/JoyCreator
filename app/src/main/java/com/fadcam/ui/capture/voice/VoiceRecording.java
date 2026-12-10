package com.fadcam.ui.capture.voice;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * A voice recording being edited: its current state plus an undo list of whole snapshots.
 * Every change (append, overwrite, drop, rename, remove) that actually changes something pushes
 * exactly one snapshot, and one {@link #undo} takes back exactly one change. Changes that change
 * nothing (a zero-length take, a drop that merges, a rename to the same name) add no undo step.
 * Undo history is not saved with the recording.
 */
public final class VoiceRecording {
    private VoiceState state;
    private final Deque<VoiceState> undo = new ArrayDeque<>();

    public VoiceRecording() { this(VoiceState.EMPTY); }

    public VoiceRecording(VoiceState loaded) { this.state = loaded; }

    public VoiceState state() { return state; }

    public VoiceTake take() { return state.take; }

    public VoiceBookmarks bookmarks() { return state.bookmarks; }

    public long lengthMs() { return state.take.lengthMs(); }

    /** Records again at the end (the default). */
    public boolean append(String file, long lengthMs) {
        return commit(new VoiceState(state.take.append(file, lengthMs), state.bookmarks));
    }

    /**
     * Punch-in from {@code atMs} (see {@link VoiceTake#overwriteFrom}). Bookmarks inside the
     * replaced span are kept but marked {@code newAudio}; the bookmark exactly at {@code atMs} is
     * not marked, because it now marks where the new part starts, which is what the person chose.
     * Screens reach this only through {@link #record} with a guard decision.
     */
    public boolean overwriteFrom(long atMs, String file, long lengthMs) {
        if (lengthMs <= 0) return false;
        long at = Math.max(0, Math.min(atMs, lengthMs()));
        VoiceTake t = state.take.overwriteFrom(at, file, lengthMs);
        return commit(new VoiceState(t, state.bookmarks.markNewAudio(at, at + lengthMs)));
    }

    /**
     * A finished take, placed by the guard's decision: overwrite from the armed bookmark, else
     * append. If that bookmark is gone, it appends.
     */
    public boolean record(OverwriteGuard.Decision d, String file, long lengthMs) {
        VoiceBookmark from = d.overwrite ? state.bookmarks.byId(d.bookmarkId) : null;
        return from == null ? append(file, lengthMs) : overwriteFrom(from.atMs, file, lengthMs);
    }

    /** Drops a bookmark; returns its id, or the id of the one it merged into. */
    public long drop(long atMs) {
        VoiceBookmark merged = state.bookmarks.mergeTarget(Math.max(0, atMs));
        if (merged != null) return merged.id;
        long id = state.bookmarks.nextId;
        commit(new VoiceState(state.take, state.bookmarks.drop(Math.max(0, atMs))));
        return id;
    }

    public boolean rename(long id, String name) {
        return commit(new VoiceState(state.take, state.bookmarks.rename(id, name)));
    }

    public boolean remove(long id) {
        return commit(new VoiceState(state.take, state.bookmarks.remove(id)));
    }

    public boolean canUndo() { return !undo.isEmpty(); }

    public int undoDepth() { return undo.size(); }

    /** Takes back exactly one change. */
    public boolean undo() {
        if (undo.isEmpty()) return false;
        state = undo.pop();
        return true;
    }

    private boolean commit(VoiceState next) {
        if (next.equals(state)) return false;
        undo.push(state);
        state = next;
        return true;
    }
}
