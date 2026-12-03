package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The rules of the Library-wide B-roll index (BOT-4 M8): every picture and video in the Library is looked at
 * once by a seeing model, the answer is kept (so nothing is paid for twice), and "find me the beach shots"
 * searches those answers. This class only decides: what is waiting, what is still good, what has gone, what
 * matches a search and how fast to go. The phone-side code (the scan of the Library, the picture grab, the
 * model call, the file on disk) lives in {@code LibraryIndexer}. Pure Java, tested by
 * {@code tools/jvm-harness/run-libindex.sh}.
 */
public final class LibraryTagIndex {
    private LibraryTagIndex() { }

    /** One picture or video that could be tagged. {@code key} is stable across runs (the Library item key). */
    public static final class Candidate {
        @NonNull public final String key;
        @NonNull public final String name;
        public final long size;
        public final long modified;
        public final boolean video;
        public final boolean font;

        public Candidate(@NonNull String key, @NonNull String name, long size, long modified, boolean video) {
            this(key, name, size, modified, video, false);
        }

        public Candidate(@NonNull String key, @NonNull String name, long size, long modified, boolean video,
                         boolean font) {
            this.key = key;
            this.name = name;
            this.size = size;
            this.modified = modified;
            this.video = video;
            this.font = font;
        }
    }

    /** What the model said about one candidate, with the size and time it had then (to spot a replaced file). */
    public static final class Entry {
        @NonNull public final String key;
        public final long size;
        public final long modified;
        @NonNull public final List<String> tags;
        @NonNull public final String description;
        public final long taggedAtMs;

        public Entry(@NonNull String key, long size, long modified, @NonNull List<String> tags,
                     @NonNull String description, long taggedAtMs) {
            this.key = key;
            this.size = size;
            this.modified = modified;
            List<String> t = new ArrayList<>();
            for (String s : tags) {
                String c = s == null ? "" : s.trim().toLowerCase(Locale.US);
                if (!c.isEmpty() && !t.contains(c)) t.add(c);
            }
            this.tags = Collections.unmodifiableList(t);
            this.description = description == null ? "" : description.trim();
            this.taggedAtMs = taggedAtMs;
        }
    }

    public static final class Hit {
        @NonNull public final String key;
        public final int score;

        Hit(@NonNull String key, int score) {
            this.key = key;
            this.score = score;
        }
    }

    public static final class Counts {
        public final int total, tagged, waiting;

        Counts(int total, int tagged) {
            this.total = total;
            this.tagged = tagged;
            this.waiting = total - tagged;
        }
    }

    /** True when {@code e} still describes {@code c}: same size and time, and it said something. */
    public static boolean fresh(@NonNull Candidate c, @Nullable Entry e) {
        if (e == null) return false;
        if (e.size != c.size || e.modified != c.modified) return false;
        return !e.tags.isEmpty() || !e.description.isEmpty();
    }

    /**
     * The next batch to send: things never tagged or replaced since, newest first (what he just made is what
     * he will ask about), at most {@code max}. Fonts are skipped. {@code force} re-tags what is cached too.
     */
    @NonNull
    public static List<Candidate> plan(@NonNull List<Candidate> all, @NonNull Map<String, Entry> index,
                                       int max, boolean force) {
        List<Candidate> out = new ArrayList<>();
        if (max <= 0) return out;
        for (Candidate c : all) {
            if (c.font) continue;
            if (!force && fresh(c, index.get(c.key))) continue;
            out.add(c);
        }
        Collections.sort(out, (x, y) -> Long.compare(y.modified, x.modified));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /** Keys in the index whose file is no longer in the Library: drop them so the index does not grow forever. */
    @NonNull
    public static Set<String> gone(@NonNull List<Candidate> all, @NonNull Map<String, Entry> index) {
        Set<String> live = new HashSet<>();
        for (Candidate c : all) live.add(c.key);
        Set<String> out = new HashSet<>();
        for (String k : index.keySet()) if (!live.contains(k)) out.add(k);
        return out;
    }

    @NonNull
    public static Counts count(@NonNull List<Candidate> all, @NonNull Map<String, Entry> index) {
        int total = 0, tagged = 0;
        for (Candidate c : all) {
            if (c.font) continue;
            total++;
            if (fresh(c, index.get(c.key))) tagged++;
        }
        return new Counts(total, tagged);
    }

    /**
     * Search the tags and sentences. Each query word scores 3 for a whole tag, 2 for part of a tag, 1 for the
     * sentence; items that match no word are left out. Stale entries (the file changed) do not count.
     */
    @NonNull
    public static List<Hit> search(@Nullable String query, @NonNull List<Candidate> all,
                                   @NonNull Map<String, Entry> index, int limit) {
        List<Hit> out = new ArrayList<>();
        if (query == null || limit <= 0) return out;
        String[] words = query.trim().toLowerCase(Locale.US).split("[^\\p{L}\\p{N}]+");
        List<String> ws = new ArrayList<>();
        for (String w : words) if (!w.isEmpty()) ws.add(w);
        if (ws.isEmpty()) return out;
        for (Candidate c : all) {
            Entry e = index.get(c.key);
            if (c.font || !fresh(c, e)) continue;
            String desc = e.description.toLowerCase(Locale.US);
            int score = 0;
            for (String w : ws) {
                int best = 0;
                for (String t : e.tags) {
                    if (t.equals(w)) { best = Math.max(best, 3); }
                    else if (t.contains(w)) { best = Math.max(best, 2); }
                }
                if (best == 0 && desc.contains(w)) best = 1;
                score += best;
            }
            if (score > 0) out.add(new Hit(c.key, score));
        }
        Collections.sort(out, (x, y) -> Integer.compare(y.score, x.score));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    // ── Pace: free models allow a handful of calls a minute ──

    public static int batchSize(boolean freeModel) {
        return freeModel ? 6 : 20;
    }

    public static long gapMs(boolean freeModel) {
        return freeModel ? 3200L : 0L;
    }

    private static final long COOLDOWN_BASE_MS = 60_000L;
    private static final long COOLDOWN_MAX_MS = 30 * 60_000L;

    /** When the next run may start after the service said "slow down" {@code strikes} times in a row (1, 2, ...). */
    public static long cooldownUntil(long nowMs, int strikes) {
        int shift = Math.max(0, Math.min(strikes - 1, 10));
        long wait = Math.min(COOLDOWN_MAX_MS, COOLDOWN_BASE_MS << shift);
        return nowMs + wait;
    }

    public static boolean mayRun(long nowMs, long cooldownUntilMs) {
        return nowMs >= cooldownUntilMs;
    }

    @NonNull
    public static String waitText(long nowMs, long cooldownUntilMs) {
        long left = Math.max(0L, cooldownUntilMs - nowMs);
        long mins = (left + 59_999L) / 60_000L;
        if (mins <= 1) return left <= 1000 ? "a few seconds" : "about a minute";
        return mins + " minutes";
    }
}
