package com.fadcam.ui.nav;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The search palette's brain (NAV_SPEC P2): which rows match what was typed, best first, and what
 * shows before anything is typed. Pure Java with no clock of its own, host-tested by
 * {@code tools/jvm-harness/run-palette.sh}.
 *
 * <ul>
 *   <li>Every word typed must be found in the row (its title, its other names, its detail line),
 *       as the Settings hub's own search does; case, accents and a plural s never matter.</li>
 *   <li>Best first: the start of the title, then the start of a title word, then inside the title,
 *       the initials ("jb" for Joy Brush), the other names, the detail line, anywhere, and last one
 *       typing slip in a title word ("tourch" finds Torch).</li>
 *   <li>Recency lifts a row: one you picked from the palette today, this week or ever, and a thing
 *       in the Library changed today or this week. A strong recent row beats a slightly better
 *       match, never a much better one.</li>
 *   <li>Nothing typed: what you picked last, then your newest work, then the rooms.</li>
 * </ul>
 */
public final class PaletteRank {

    /** Lower is better; a word found nowhere rules the row out. */
    static final int TITLE_START = 0, TITLE_WORD = 1, TITLE_INSIDE = 2, INITIALS = 3, NAME_WORD = 3,
            DETAIL_WORD = 4, INSIDE = 5, NEAR = 7, MISS = -1;

    public static final long DAY_MS = 24L * 60 * 60 * 1000;
    public static final long WEEK_MS = 7 * DAY_MS;
    /** How many of the newest things show before anything is typed. */
    public static final int RECENT_WORK = 5;

    private PaletteRank() {}

    /**
     * The rows to show for {@code query}, best first, at most {@code max}.
     *
     * @param picks when each row was last picked from the palette, by {@link PaletteEntry#key}
     * @param nowMs the caller's clock, in the same time base as the picks and modified times
     */
    @NonNull
    public static List<PaletteEntry> rank(@NonNull List<PaletteEntry> all, @Nullable String query,
                                          @NonNull Map<String, Long> picks, long nowMs, int max) {
        List<String> words = words(fold(query));
        if (words.isEmpty()) return idle(all, picks, nowMs, max);
        List<long[]> scored = new ArrayList<>();   // {sort key, kind, index}
        for (int i = 0; i < all.size(); i++) {
            PaletteEntry e = all.get(i);
            int m = match(e, words);
            if (m == MISS) continue;
            long key = 2L * m - recency(e, picks, nowMs);
            scored.add(new long[]{key, e.kind.ordinal(), i});
        }
        Collections.sort(scored, (a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0])
                : a[1] != b[1] ? Long.compare(a[1], b[1]) : Long.compare(a[2], b[2]));
        List<PaletteEntry> out = new ArrayList<>();
        for (long[] s : scored) {
            if (out.size() >= max) break;
            out.add(all.get((int) s[2]));
        }
        return out;
    }

    /** Nothing typed: last picked (newest first), then the newest work, then the rooms in their order. */
    @NonNull
    static List<PaletteEntry> idle(@NonNull List<PaletteEntry> all, @NonNull Map<String, Long> picks,
                                   long nowMs, int max) {
        List<PaletteEntry> picked = new ArrayList<>(), work = new ArrayList<>(), rooms = new ArrayList<>();
        for (PaletteEntry e : all) {
            if (picks.containsKey(e.key)) picked.add(e);
            else if (e.kind == PaletteEntry.Kind.WORK && e.modifiedMs > 0) work.add(e);
            else if (e.kind == PaletteEntry.Kind.ROOM) rooms.add(e);
        }
        Collections.sort(picked, (a, b) -> Long.compare(picks.get(b.key), picks.get(a.key)));
        Collections.sort(work, (a, b) -> Long.compare(b.modifiedMs, a.modifiedMs));
        List<PaletteEntry> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        addAll(out, seen, picked, max);
        addAll(out, seen, work.subList(0, Math.min(RECENT_WORK, work.size())), max);
        addAll(out, seen, rooms, max);
        return out;
    }

    private static void addAll(List<PaletteEntry> out, Set<String> seen, List<PaletteEntry> add, int max) {
        for (PaletteEntry e : add) {
            if (out.size() >= max) return;
            if (seen.add(e.key)) out.add(e);
        }
    }

    /** The row's total over every typed word, or {@link #MISS}. */
    static int match(@NonNull PaletteEntry e, @NonNull List<String> words) {
        int total = 0;
        for (String w : words) {
            int s = best(e, w);
            if (s == MISS) return MISS;
            total += s;
        }
        return total;
    }

    /** The word as typed, or without a plural s, whichever scores better. */
    static int best(@NonNull PaletteEntry e, @NonNull String w) {
        int s = score(e, w);
        if (w.length() > 3 && w.endsWith("s")) {
            int t = score(e, w.substring(0, w.length() - 1));
            if (t != MISS && (s == MISS || t < s)) s = t;
        }
        return s;
    }

    static int score(@NonNull PaletteEntry e, @NonNull String w) {
        if (e.fTitle.startsWith(w)) return TITLE_START;
        if (anyStarts(e.titleWords, w)) return TITLE_WORD;
        if (e.fTitle.contains(w)) return TITLE_INSIDE;
        if (w.length() >= 2 && e.initials.length() >= 2 && e.initials.startsWith(w)) return INITIALS;
        if (anyStarts(e.nameWords, w)) return NAME_WORD;
        if (anyStarts(e.detailWords, w)) return DETAIL_WORD;
        if (e.fNames.contains(w) || e.fDetail.contains(w)) return INSIDE;
        if (w.length() >= 4) {
            // The whole word, or the start of it as far as the typing has got (a letter more or less).
            for (String t : e.titleWords) {
                if (oneSlip(w, t)) return NEAR;
                for (int len = w.length() - 1; len <= w.length() + 1; len++) {
                    if (len > 0 && len < t.length() && oneSlip(w, t.substring(0, len))) return NEAR;
                }
            }
        }
        return MISS;
    }

    /** 0..5: picked from the palette (3 today, 2 this week, 1 ever) plus changed (2 today, 1 this week). */
    static int recency(@NonNull PaletteEntry e, @NonNull Map<String, Long> picks, long nowMs) {
        int r = 0;
        Long p = picks.get(e.key);
        if (p != null) r += nowMs - p <= DAY_MS ? 3 : nowMs - p <= WEEK_MS ? 2 : 1;
        if (e.modifiedMs > 0) {
            long age = nowMs - e.modifiedMs;
            if (age <= DAY_MS) r += 2;
            else if (age <= WEEK_MS) r += 1;
        }
        return r;
    }

    private static boolean anyStarts(List<String> words, String w) {
        for (String x : words) if (x.startsWith(w)) return true;
        return false;
    }

    /** True when {@code a} and {@code b} differ by exactly one letter changed, added, dropped or swapped. */
    static boolean oneSlip(@NonNull String a, @NonNull String b) {
        if (a.equals(b)) return false;
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > 1) return false;
        if (la == lb) {
            int first = -1, diffs = 0;
            for (int i = 0; i < la; i++) {
                if (a.charAt(i) != b.charAt(i)) {
                    if (first < 0) first = i;
                    diffs++;
                }
            }
            if (diffs == 1) return true;
            // two neighbours swapped: "toruch" for "torch" is a drop, "trock" is a swap
            return diffs == 2 && first + 1 < la && a.charAt(first) == b.charAt(first + 1)
                    && a.charAt(first + 1) == b.charAt(first);
        }
        String s = la < lb ? a : b, l = la < lb ? b : a;
        int i = 0, j = 0;
        boolean skipped = false;
        while (i < s.length() && j < l.length()) {
            if (s.charAt(i) == l.charAt(j)) { i++; j++; continue; }
            if (skipped) return false;
            skipped = true;
            j++;
        }
        return true;
    }

    /** Lower case, accents removed: "Café" and "cafe" are one word. */
    @NonNull
    public static String fold(@Nullable String s) {
        if (s == null || s.isEmpty()) return "";
        String d = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(d.length());
        for (int k = 0; k < d.length(); k++) {
            char c = d.charAt(k);
            if (Character.getType(c) != Character.NON_SPACING_MARK) out.append(c);
        }
        return out.toString().toLowerCase(Locale.ROOT);
    }

    /** Split on anything that is not a letter or a digit ("Wi-Fi" is "wi" and "fi"). */
    @NonNull
    static List<String> words(@NonNull String folded) {
        List<String> out = new ArrayList<>();
        int start = -1;
        for (int i = 0; i <= folded.length(); i++) {
            boolean letter = i < folded.length() && Character.isLetterOrDigit(folded.charAt(i));
            if (letter && start < 0) start = i;
            if (!letter && start >= 0) {
                out.add(folded.substring(start, i));
                start = -1;
            }
        }
        return out;
    }
}
