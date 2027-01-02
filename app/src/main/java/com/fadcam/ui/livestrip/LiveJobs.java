package com.fadcam.ui.livestrip;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The live strip's brain (SHELL-20): which long-running job the one persistent strip shows.
 *
 * <p>Recording, export, transcribe and AI all run for a while and used to report only inside
 * the screen that started them, so leaving the editor hid them. Whatever hears about a job
 * (a broadcast receiver, a service callback) tells this registry; the strip draws {@link #lead}.
 * Pure Java with no clock of its own, so it is host-tested ({@code run-livejobs.sh}).</p>
 *
 * <p>Rules: one entry per {@link Kind}; the highest-priority live job leads (recording, then
 * export, transcribe, AI); a finished job lingers briefly as DONE; a failure stays until
 * dismissed, because a silent failure is worse than a strip that stays a moment too long.</p>
 */
public final class LiveJobs {

    /** Declaration order is priority order: the first running kind leads the strip. */
    public enum Kind { RECORDING, EXPORT, TRANSCRIBE, AI }

    /** SAVING: it is over and its film is still being closed. The strip shows nothing then. */
    public enum State { RUNNING, PAUSED, SAVING, DONE, FAILED }

    /** How long "done" stays on the strip. */
    public static final long DONE_LINGER_MS = 6000L;

    /** A read-only snapshot of one job. */
    public static final class Job {
        public final Kind kind;
        public final State state;
        /** 0..100, or -1 when the job cannot say. */
        public final int percent;
        /** When the job started, from the caller's clock. */
        public final long sinceMs;
        final long endedMs;

        Job(Kind kind, State state, int percent, long sinceMs, long endedMs) {
            this.kind = kind; this.state = state; this.percent = percent;
            this.sinceMs = sinceMs; this.endedMs = endedMs;
        }
    }

    public interface Listener { void onJobsChanged(); }

    private final EnumMap<Kind, Job> jobs = new EnumMap<>(Kind.class);
    private final List<Listener> listeners = new ArrayList<>();
    /** The films still being closed. */
    private final Set<Object> closing = new HashSet<>();
    /** One of them could not be closed, or nobody knows. */
    private boolean lost;

    /** A job began. Starting one that is already live keeps its original start time. */
    public synchronized void start(@NonNull Kind k, long nowMs) {
        Job old = jobs.get(k);
        if (old != null && (old.state == State.RUNNING || old.state == State.PAUSED)) {
            if (old.state == State.PAUSED) put(k, new Job(k, State.RUNNING, old.percent, old.sinceMs, 0));
            return;
        }
        put(k, new Job(k, State.RUNNING, -1, nowMs, 0));
    }

    /** New progress. Out-of-range clamps to 100; negative means unknown. Ignored if not live. */
    public synchronized void progress(@NonNull Kind k, int percent) {
        Job old = live(k);
        if (old == null) return;
        int p = percent < 0 ? -1 : Math.min(100, percent);
        put(k, new Job(k, old.state, p, old.sinceMs, 0));
    }

    public synchronized void pause(@NonNull Kind k) {
        Job old = live(k);
        if (old == null) return;
        put(k, new Job(k, State.PAUSED, old.percent, old.sinceMs, 0));
    }

    public synchronized void finish(@NonNull Kind k, long nowMs) {
        Job old = live(k);
        if (old == null) return;
        put(k, new Job(k, State.DONE, 100, old.sinceMs, nowMs));
    }

    public synchronized void fail(@NonNull Kind k, long nowMs) {
        Job old = live(k);
        if (old == null) return;
        put(k, new Job(k, State.FAILED, old.percent, old.sinceMs, nowMs));
    }

    /** Stop showing a job without calling it done (cancelled, or a failure the user dismissed). */
    public synchronized void dismiss(@NonNull Kind k) {
        if (jobs.remove(k) != null) fire();
    }

    /** A job ended: done when it {@code kept} something, else it just leaves (a camera that never opened saved nothing). */
    public synchronized void stopped(@NonNull Kind k, boolean kept, long nowMs) {
        if (kept) finish(k, nowMs);
        else if (isLive(k)) dismiss(k);
    }

    /** A job ended and its film is being closed: it is not done before {@link #closed} is told with what this gives. */
    @NonNull
    public synchronized Object saving(@NonNull Kind k) {
        if (closing.isEmpty()) lost = false;
        Object film = new Object();
        closing.add(film);
        Job old = live(k);
        if (old != null) put(k, new Job(k, State.SAVING, -1, old.sinceMs, 0));
        return film;
    }

    /** That film is closed, {@code well} or not. Done once the last one is and all went well; a newer job that runs is left alone. */
    public synchronized void closed(@NonNull Kind k, @NonNull Object film, boolean well, long nowMs) {
        closing.remove(film);
        lost |= !well;
        Job j = jobs.get(k);
        if (!closing.isEmpty() || j == null || j.state != State.SAVING) return;
        if (lost) dismiss(k);
        else put(k, new Job(k, State.DONE, 100, j.sinceMs, nowMs));
    }

    /** A finished job turned out to hold nothing: stop calling it saved. A newer one is left alone. */
    public synchronized void notKept(@NonNull Kind k) {
        Job j = jobs.get(k);
        if (j != null && j.state == State.DONE) dismiss(k);
    }

    /** Whether {@code k} is running or paused right now (STU-1n: the strip's export watch). */
    public synchronized boolean isLive(@NonNull Kind k) {
        return live(k) != null;
    }

    /** How many jobs are running or paused (not finished or failed). */
    public synchronized int runningCount() {
        int n = 0;
        for (Job j : jobs.values()) if (j.state == State.RUNNING || j.state == State.PAUSED) n++;
        return n;
    }

    /** What the strip should show now, or null for nothing. */
    @Nullable
    public synchronized Job lead(long nowMs) { return lead(nowMs, null); }

    /** The same, as if nothing of the kind {@code but} went on. */
    @Nullable
    public synchronized Job lead(long nowMs, @Nullable Kind but) {
        for (Kind k : Kind.values()) {
            Job j = jobs.get(k);
            if (k != but && j != null && (j.state == State.RUNNING || j.state == State.PAUSED)) return j;
        }
        Job best = null;
        for (Job j : jobs.values()) {
            if (j.kind == but) continue;
            boolean show = j.state == State.FAILED
                    || (j.state == State.DONE && nowMs - j.endedMs <= DONE_LINGER_MS);
            if (!show) continue;
            // A failure outranks a done; otherwise the most recent wins.
            if (best == null
                    || (j.state == State.FAILED && best.state != State.FAILED)
                    || (j.state == best.state && j.endedMs > best.endedMs)) best = j;
        }
        return best;
    }

    public synchronized void addListener(@NonNull Listener l) { listeners.add(l); }

    public synchronized void removeListener(@NonNull Listener l) { listeners.remove(l); }

    /**
     * An export's progress extra as a whole percent, or -1 when there is none. ExportService sends a fraction 0..1
     * (a float); it was read as an int, which always gave the default, so the pill never showed a percent and the
     * lobby hairline never moved.
     */
    public static int percentOf(float fraction) {
        if (fraction < 0f || Float.isNaN(fraction)) return -1;
        return Math.min(100, Math.round(fraction * 100f));
    }

    /** "1:05" or "1:02:05". */
    @NonNull
    public static String elapsed(long ms) {
        long s = Math.max(0, ms) / 1000;
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
                     : String.format(Locale.US, "%d:%02d", m, sec);
    }

    @Nullable
    private Job live(Kind k) {
        Job j = jobs.get(k);
        return j != null && (j.state == State.RUNNING || j.state == State.PAUSED) ? j : null;
    }

    private void put(Kind k, Job j) {
        Job old = jobs.put(k, j);
        boolean same = old != null && old.state == j.state && old.percent == j.percent;
        if (!same) fire();
    }

    private void fire() {
        for (Listener l : new ArrayList<>(listeners)) l.onJobsChanged();
    }
}
