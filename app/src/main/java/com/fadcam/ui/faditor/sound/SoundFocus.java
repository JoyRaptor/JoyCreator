package com.fadcam.ui.faditor.sound;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What is picked in the sound, once, for everything that shows it (W1-P014): the close-up, the transcript and the
 * timeline draw the same stretch and the same marks because they read them here. Times are the timeline's.
 */
public final class SoundFocus {

    public interface Listener { void soundFocusChanged(); }

    /** The shortest stretch there is. */
    public static final long LEAST_MS = 50;

    private final List<Listener> listeners = new ArrayList<>();
    private long from = -1, to = -1, mark = -1;
    private int firstWord = -1, lastWord = -1;

    @NonNull private List<SoundMarks.Mark> marks = new ArrayList<>();
    private final Set<SoundMarks.Mark> kept = new HashSet<>();
    private final EnumSet<SoundMarks.Kind> kinds = EnumSet.of(SoundMarks.Kind.GAP, SoundMarks.Kind.UM);
    private boolean finding;

    public void addListener(@NonNull Listener l) { listeners.add(l); }

    private void changed() { for (Listener l : new ArrayList<>(listeners)) l.soundFocusChanged(); }

    // ── the picked stretch ──

    public boolean picked() { return from >= 0; }
    public long from() { return from; }
    public long to() { return to; }

    /** Picks a stretch; a second end before the first is turned round. */
    public void pick(long a, long b) { pickWords(a, b, -1, -1); }

    /** Picks a stretch that is these words, first to last. */
    public void pickWords(long a, long b, int first, int last) {
        from = Math.max(0, Math.min(a, b));
        to = Math.max(from + LEAST_MS, Math.max(a, b));
        firstWord = first;
        lastWord = last;
        mark = -1;
        finding = false;
        changed();
    }

    /** The one word that is picked, or -1. */
    public int oneWord() { return picked() && firstWord == lastWord ? firstWord : -1; }

    public void dropPick() {
        if (from < 0 && mark < 0) return;
        from = to = mark = -1;
        firstWord = lastWord = -1;
        changed();
    }

    // ── the mark button: where a stretch starts ──

    public long markedAt() { return mark; }

    public void markStart(long ms) {
        from = to = -1;
        finding = false;
        mark = ms;
        changed();
    }

    // ── ums and gaps ──

    public boolean finding() { return finding; }

    /** Shows these finds; ones kept before and found again stay kept. */
    public void find(@NonNull List<SoundMarks.Mark> found) {
        Set<SoundMarks.Mark> keep = new HashSet<>();
        for (SoundMarks.Mark m : found) for (SoundMarks.Mark k : kept) if (finding && k.same(m)) keep.add(m);
        kept.clear();
        kept.addAll(keep);
        marks = new ArrayList<>(found);
        finding = true;
        from = to = mark = -1;
        changed();
    }

    public void stopFinding() {
        if (!finding) return;
        finding = false;
        marks = new ArrayList<>();
        kept.clear();
        changed();
    }

    public boolean shows(@NonNull SoundMarks.Kind k) { return kinds.contains(k); }

    public void show(@NonNull SoundMarks.Kind k, boolean on) {
        if (on ? kinds.add(k) : kinds.remove(k)) changed();
    }

    public int count(@NonNull SoundMarks.Kind k) {
        int n = 0;
        for (SoundMarks.Mark m : marks) if (m.kind == k) n++;
        return n;
    }

    /** The finds on show; none unless {@link #finding}. */
    @NonNull
    public List<SoundMarks.Mark> marks() {
        List<SoundMarks.Mark> out = new ArrayList<>();
        if (finding) for (SoundMarks.Mark m : marks) if (kinds.contains(m.kind)) out.add(m);
        return out;
    }

    public boolean keeps(@NonNull SoundMarks.Mark m) { return kept.contains(m); }

    public void toggleKeep(@NonNull SoundMarks.Mark m) {
        if (!kept.remove(m)) kept.add(m);
        changed();
    }

    /** What the Cut button would take out: the finds on show that are not kept. */
    @NonNull
    public List<long[]> going() {
        List<long[]> out = new ArrayList<>();
        for (SoundMarks.Mark m : marks()) if (!kept.contains(m)) out.add(new long[]{m.from, m.to});
        return out;
    }

    /** The find at {@code ms}, or within {@code reachMs} of it; null when there is none. */
    @Nullable
    public SoundMarks.Mark markAt(long ms, long reachMs) {
        SoundMarks.Mark best = null;
        long d = reachMs + 1;
        for (SoundMarks.Mark m : marks()) {
            long off = ms < m.from ? m.from - ms : ms > m.to ? ms - m.to : 0;
            if (off < d) { d = off; best = m; }
        }
        return best;
    }

    /** The sound changed under what is picked: nothing is picked any more. */
    public void clear() {
        boolean was = picked() || mark >= 0 || finding;
        from = to = mark = -1;
        firstWord = lastWord = -1;
        finding = false;
        marks = new ArrayList<>();
        kept.clear();
        if (was) changed();
    }
}
