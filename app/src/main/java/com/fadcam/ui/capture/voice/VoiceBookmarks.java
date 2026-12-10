package com.fadcam.ui.capture.voice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The bookmarks of one take, sorted by time. Immutable: every change returns a new set.
 * A drop within {@link #MERGE_MS} (300 ms) of an existing bookmark merges into it: the old one
 * keeps its time and name and no new bookmark is made (a double tap is one bookmark).
 */
public final class VoiceBookmarks {
    /** Drops this close (either side, inclusive) to an existing bookmark merge into it. */
    public static final long MERGE_MS = 300;

    public static final VoiceBookmarks EMPTY = new VoiceBookmarks(Collections.<VoiceBookmark>emptyList(), 1);

    private static final Comparator<VoiceBookmark> BY_TIME = (a, b) ->
            a.atMs != b.atMs ? Long.compare(a.atMs, b.atMs) : Long.compare(a.id, b.id);

    private final List<VoiceBookmark> list;
    /** The id the next new bookmark gets. */
    public final long nextId;

    public VoiceBookmarks(List<VoiceBookmark> marks, long nextId) {
        List<VoiceBookmark> sorted = new ArrayList<>(marks);
        sorted.sort(BY_TIME);
        long next = nextId;
        for (VoiceBookmark b : sorted) next = Math.max(next, b.id + 1);
        this.list = Collections.unmodifiableList(sorted);
        this.nextId = next;
    }

    public List<VoiceBookmark> all() { return list; }

    public int size() { return list.size(); }

    public VoiceBookmark byId(long id) {
        for (VoiceBookmark b : list) if (b.id == id) return b;
        return null;
    }

    /** The bookmark a drop at {@code atMs} would merge into, or null. */
    public VoiceBookmark mergeTarget(long atMs) {
        VoiceBookmark n = nearest(atMs);
        return n != null && Math.abs(n.atMs - atMs) <= MERGE_MS ? n : null;
    }

    /** Adds a bookmark at {@code atMs}, unless it merges into an existing one (then returns this). */
    public VoiceBookmarks drop(long atMs) {
        if (mergeTarget(atMs) != null) return this;
        List<VoiceBookmark> out = new ArrayList<>(list);
        out.add(new VoiceBookmark(nextId, atMs, "", false));
        return new VoiceBookmarks(out, nextId + 1);
    }

    public VoiceBookmarks rename(long id, String name) {
        VoiceBookmark b = byId(id);
        if (b == null || b.name.equals(b.named(name).name)) return this;
        return replace(b, b.named(name));
    }

    public VoiceBookmarks remove(long id) {
        VoiceBookmark b = byId(id);
        if (b == null) return this;
        List<VoiceBookmark> out = new ArrayList<>(list);
        out.remove(b);
        return new VoiceBookmarks(out, nextId);
    }

    /** Marks bookmarks strictly between {@code fromMs} and {@code toMs} as pointing at new audio. */
    public VoiceBookmarks markNewAudio(long fromMs, long toMs) {
        List<VoiceBookmark> out = new ArrayList<>();
        boolean changed = false;
        for (VoiceBookmark b : list) {
            if (b.atMs > fromMs && b.atMs < toMs && !b.newAudio) { out.add(b.markedNewAudio()); changed = true; }
            else out.add(b);
        }
        return changed ? new VoiceBookmarks(out, nextId) : this;
    }

    /** The closest bookmark to {@code ms}; on a tie the earlier one. Null when there are none. */
    public VoiceBookmark nearest(long ms) {
        VoiceBookmark best = null;
        for (VoiceBookmark b : list) {
            if (best == null || Math.abs(b.atMs - ms) < Math.abs(best.atMs - ms)) best = b;
        }
        return best;
    }

    /** The first bookmark after {@code ms} (strictly), or null. */
    public VoiceBookmark next(long ms) {
        for (VoiceBookmark b : list) if (b.atMs > ms) return b;
        return null;
    }

    /** The last bookmark before {@code ms} (strictly), or null. */
    public VoiceBookmark previous(long ms) {
        VoiceBookmark p = null;
        for (VoiceBookmark b : list) if (b.atMs < ms) p = b;
        return p;
    }

    private VoiceBookmarks replace(VoiceBookmark old, VoiceBookmark now) {
        List<VoiceBookmark> out = new ArrayList<>(list);
        out.set(out.indexOf(old), now);
        return new VoiceBookmarks(out, nextId);
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof VoiceBookmarks)) return false;
        VoiceBookmarks b = (VoiceBookmarks) o;
        return nextId == b.nextId && list.equals(b.list);
    }

    @Override public int hashCode() { return list.hashCode() * 31 + Long.hashCode(nextId); }

    @Override public String toString() { return list + " next=" + nextId; }
}
