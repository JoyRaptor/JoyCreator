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
     * The rest of the same overwrite after a pause: punches in like {@link #overwriteFrom} but
     * joins the last undo step instead of adding one, so one Undo after Stop brings back all the
     * old sound the whole overwrite replaced. With nothing to join it is a plain overwrite.
     */
    public boolean overwriteJoined(long atMs, String file, long lengthMs) {
        if (undo.isEmpty()) return overwriteFrom(atMs, file, lengthMs);
        if (lengthMs <= 0) return false;
        long at = Math.max(0, Math.min(atMs, lengthMs()));
        VoiceTake t = state.take.overwriteFrom(at, file, lengthMs);
        VoiceState next = new VoiceState(t, state.bookmarks.markNewAudio(at, at + lengthMs));
        if (next.equals(state)) return false;
        state = next;
        return true;
    }

    /**
     * Where a guard decision records from: the armed bookmark's place, or the armed place on the
     * play line (clamped to the take), or -1 to append (a plain press, or the bookmark is gone).
     */
    public long overwritePoint(OverwriteGuard.Decision d) {
        if (!d.overwrite) return -1;
        if (d.bookmarkId >= 0) {
            VoiceBookmark from = state.bookmarks.byId(d.bookmarkId);
            return from == null ? -1 : from.atMs;
        }
        return d.atMs < 0 ? -1 : Math.min(d.atMs, lengthMs());
    }

    /**
     * A finished take, placed by the guard's decision: overwrite from the armed bookmark or place,
     * else append. If that bookmark is gone, it appends.
     */
    public boolean record(OverwriteGuard.Decision d, String file, long lengthMs) {
        long at = overwritePoint(d);
        return at < 0 ? append(file, lengthMs) : overwriteFrom(at, file, lengthMs);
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
