package com.fadcam.ui.faditor.pick;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What is picked in Studio: one set, shared by the timeline and the picture, for every kind of object, film clips
 * included (UX-GRP). Ids in the order they were picked. Whoever shows it listens; nobody keeps a copy.
 */
public final class PickedSet {

    public interface Listener { void onPickedChanged(@NonNull PickedSet set); }

    private final LinkedHashSet<String> ids = new LinkedHashSet<>();
    private final List<Listener> listeners = new ArrayList<>();
    private boolean picking;
    private boolean stays;

    /** Whether a tap picks things now. Leaving always empties the set: nothing stays picked out of sight. */
    public boolean isPicking() { return picking; }

    public void setPicking(boolean on) {
        if (picking == on) return;
        picking = on;
        if (!on) ids.clear();
        changed();
    }

    /** Start picking with this object already in the set (a hold on it). */
    public void startWith(@NonNull String id) {
        if (picking && ids.contains(id)) return;
        picking = true;
        ids.add(id);
        changed();
    }

    /** Picking stays on with nothing picked, until Done or Back (how it was before the 12-23 picks). */
    public void setStays(boolean on) { stays = on; }

    /** A tap: take it or let go of it; null = an empty spot. Nothing left means picking is over. */
    public void tap(@Nullable String id) {
        if (!stays && (id == null || (ids.size() == 1 && ids.contains(id)))) setPicking(false);
        else if (id == null) clear();
        else toggle(id);
    }

    /** More, and never fewer: a finger swept over things. */
    public void addAll(@NonNull Collection<String> more) { if (ids.addAll(more)) changed(); }

    public void toggle(@NonNull String id) {
        if (!ids.remove(id)) ids.add(id);
        changed();
    }

    public void replaceAll(@NonNull Collection<String> now) {
        if (ids.size() == now.size() && ids.containsAll(now)) return;
        ids.clear();
        ids.addAll(now);
        changed();
    }

    public void clear() {
        if (ids.isEmpty()) return;
        ids.clear();
        changed();
    }

    /** Drop what no longer exists (an undo, a delete). */
    public void keepOnly(@NonNull Collection<String> alive) {
        if (ids.retainAll(alive)) changed();
    }

    public boolean contains(@NonNull String id) { return ids.contains(id); }
    public int size() { return ids.size(); }
    public boolean isEmpty() { return ids.isEmpty(); }

    /** Read-only, in the order picked. */
    @NonNull public Set<String> ids() { return Collections.unmodifiableSet(ids); }

    public void listen(@NonNull Listener l) { listeners.add(l); }

    private void changed() {
        for (Listener l : new ArrayList<>(listeners)) l.onPickedChanged(this);
    }
}
