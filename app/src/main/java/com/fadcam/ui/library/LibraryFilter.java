package com.fadcam.ui.library;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the Library is showing right now, and the pure logic that decides it. No Android, so every
 * rule here is tested on a plain JVM ({@code tools/library-tests}).
 *
 * <ul>
 *   <li><b>Kind</b>: one kind, or null for All. All never includes a {@link LibraryKind#hiddenByDefault}
 *       kind; those are reached only through their own chip.</li>
 *   <li><b>Shared in</b>: any, only, or hide (owner ruling b, both directions).</li>
 *   <li><b>Search</b>: every word typed must be found ({@link Find} reads them): in the name, its other name, its
 *       project's, its tags or its file's name; as its kind ("drawings"); as when it was last changed ("last week");
 *       or among the words in its titles or spoken in it. Case and accents do not matter, so "cafe" finds "Café".
 *       Only when nothing at all matches are a slip of the finger and half a kind's word let through.</li>
 *   <li><b>Sort</b>: newest first, or by name with numbers in number order ("Take 2" before
 *       "Take 10").</li>
 * </ul>
 */
public final class LibraryFilter {

    public enum Shared {
        ANY, ONLY, HIDE;

        /** One button cycles the three: any, only, hide, any. */
        public Shared next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** SIZE (P083 "free up space", 12-09): biggest first, so what to clear out is at the top of the list. */
    public enum Sort {
        // OLDEST (REB-REC 12-09, the classic Records sort). Names are saved in settings: only ever append.
        NEWEST, NAME, SIZE, OLDEST;

        /** The header button cycles newest, name, biggest, oldest, newest. */
        public Sort next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private LibraryKind kind;
    private Shared shared = Shared.ANY;
    private Sort sort = Sort.NEWEST;
    private java.util.function.Predicate<LibraryItem> narrowing;
    private String query = "";
    private Find.Query asked = Find.Query.NONE;
    private Map<LibraryKind, List<String>> kindWords = java.util.Collections.emptyMap();
    /** Nothing matches what was typed, so slips are let through ({@link #look}). */
    private boolean loose;
    private List<LibraryItem> looked;
    /** Every search asked has a number of its own, so a card remembers its answer while the counts and lists are made. */
    private static final java.util.concurrent.atomic.AtomicLong ASKED = new java.util.concurrent.atomic.AtomicLong();
    private long asking = ASKED.incrementAndGet();

    public LibraryKind kind() { return kind; }
    public Shared shared() { return shared; }
    public Sort sort() { return sort; }
    public String query() { return query; }

    public void setKind(LibraryKind k) {
        if (k != kind) narrowing = null;   // a sub-filter belongs to the chip that offered it
        kind = k;
    }

    /** A further test for the chosen kind alone (the Recordings sub-filter); null for none. */
    public void setNarrowing(java.util.function.Predicate<LibraryItem> p) { narrowing = p; }
    public boolean hasNarrowing() { return narrowing != null; }
    public void setShared(Shared s) { shared = s == null ? Shared.ANY : s; looked = null; }
    public void setSort(Sort s) { sort = s == null ? Sort.NEWEST : s; }

    /** The words the phone calls each kind by, folded ("drawings", "drawing", "sketch"); without them no search is by kind. */
    public void setKindWords(Map<LibraryKind, List<String>> words) {
        kindWords = words;
        looked = null;
        asking = ASKED.incrementAndGet();
    }

    public void setQuery(String q) {
        setQuery(q, Find.read(q, System.currentTimeMillis(), java.util.TimeZone.getDefault(), Locale.getDefault(), null));
    }

    /** The search with its words already read (in the phone's language, against one clock). */
    public void setQuery(String q, Find.Query read) {
        query = q == null ? "" : q.trim();
        asked = read;
        looked = null;
        asking = ASKED.incrementAndGet();
    }

    /**
     * Look over everything once for the words typed: whether anything matches them exactly. The lists and counts below do
     * it themselves; a caller that only asks {@link #passesSharedAndSearch} does it first.
     */
    public void look(List<LibraryItem> all) {
        if (looked == all) return;
        looked = all;
        if (loose) asking = ASKED.incrementAndGet();
        loose = false;
        if (asked.isEmpty()) return;
        for (LibraryItem it : all) if (passesSharedAndSearch(it)) return;
        loose = true;
        asking = ASKED.incrementAndGet();
    }

    /** True when anything narrows the list beyond the chosen kind (search or the shared chip). */
    public boolean narrowed() {
        return !asked.isEmpty() || shared != Shared.ANY;
    }

    // ── matching ────────────────────────────────────────────────────────────────

    /** Shared-in and search only: what the per-kind counts are made of. */
    public boolean passesSharedAndSearch(LibraryItem it) {
        if (shared == Shared.ONLY && !it.sharedIn) return false;
        if (shared == Shared.HIDE && it.sharedIn) return false;
        return asked.isEmpty() || found(it);
    }

    /** Every part of the search is found in this item. */
    public boolean found(LibraryItem it) {
        LibraryItem.Folded f = it.folded();
        int known = f.answer(asking);
        if (known >= 0) return known == 1;
        boolean found = read(it, f);
        f.answer(asking, found);
        return found;
    }

    private boolean read(LibraryItem it, LibraryItem.Folded f) {
        String h = f.all;   // its names, its file's and its tags: "holiday" finds the projects tagged so
        for (Find.Part p : asked.parts) {
            // The app's own looks carry the day the app was installed: not a day the person did anything.
            if (!it.builtIn && p.holds(it.modified)) continue;
            for (String w : p.words) if (!h.contains(w) && !otherwise(it, w)) return false;
        }
        return true;
    }

    private boolean otherwise(LibraryItem it, String w) {
        if (it.written != null && it.written.has(w) || it.spoken != null && it.spoken.has(w)) return true;
        List<String> kinds = kindWords.get(it.kind);
        if (kinds != null && !it.builtIn) {
            if (kinds.contains(w) || kinds.contains(single(w))) return true;
            if (loose && (Find.near(w, kinds) || w.length() > 2 && starts(kinds, w))) return true;
        }
        return loose && (Find.near(w, it.folded().nameWords()) || Find.near(w, it.folded().parentWords()));
    }

    /** "drawings" is "drawing"; the word itself when it does not end so. */
    private static String single(String w) {
        return w.length() > 3 && w.endsWith("s") ? w.substring(0, w.length() - 1) : w;
    }

    private static boolean starts(List<String> among, String w) {
        for (String t : among) if (t.startsWith(w)) return true;
        return false;
    }

    // ── why ─────────────────────────────────────────────────────────────────────

    /** Where a search found something its card does not say by itself. */
    public enum Where { SPOKEN, WRITTEN, TAG, OTHER_NAME, FILE, DAY }

    /** The reason, and the words to show for it ("" for {@link Where#DAY}: the card says the date its own way). */
    public static final class Why {
        public final Where where;
        public final String words;

        Why(Where where, String words) {
            this.where = where;
            this.words = words;
        }
    }

    /** Why this item was found, or null when its name, its project's or its kind already say so. */
    public Why why(LibraryItem it) {
        LibraryItem.Folded f = it.folded();
        String shown = f.name + ' ' + f.parent;
        List<String> kinds = kindWords.get(it.kind);
        Why day = null;
        for (Find.Part p : asked.parts) {
            if (!it.builtIn && p.holds(it.modified)) {
                boolean named = true;
                for (String w : p.words) named &= shown.contains(w);
                if (!named) day = new Why(Where.DAY, "");
                continue;
            }
            for (String w : p.words) {
                if (shown.contains(w)) continue;
                if (kinds != null && (kinds.contains(w) || kinds.contains(single(w)))) continue;
                for (int k = 0; k < f.tags.size(); k++) if (f.tags.get(k).contains(w)) return new Why(Where.TAG, it.tags.get(k));
                if (it.written != null && it.written.has(w)) return new Why(Where.WRITTEN, it.written.around(w));
                if (it.spoken != null && it.spoken.has(w)) return new Why(Where.SPOKEN, it.spoken.around(w));
                if (f.alias.contains(w)) return new Why(Where.OTHER_NAME, it.searchAlias);
                if (f.file.contains(w)) return new Why(Where.FILE, it.fileName);
            }
        }
        return day;
    }

    // ── tags (W1-P082) ──────────────────────────────────────────────────────────

    /** True when the item carries {@code tag}; case and accents do not matter. */
    public static boolean hasTag(LibraryItem it, String tag) {
        if (tag == null) return true;
        return !it.tags.isEmpty() && it.folded().tags.contains(fold(tag));
    }

    /**
     * The tag row's chips: every tag on a project that passes shared-in and search, with how many such
     * projects carry it, in reading order. A tag nobody carries any more drops out of the row.
     */
    public java.util.LinkedHashMap<String, Integer> tagCounts(List<LibraryItem> all) {
        look(all);
        Map<String, String> spelling = new java.util.HashMap<>();
        Map<String, Integer> n = new java.util.HashMap<>();
        for (LibraryItem it : all) {
            if (it.kind != LibraryKind.PROJECTS || !passesSharedAndSearch(it)) continue;
            for (int k = 0; k < it.tags.size(); k++) {
                String f = it.folded().tags.get(k);
                spelling.putIfAbsent(f, it.tags.get(k));
                n.merge(f, 1, Integer::sum);
            }
        }
        List<String> keys = new ArrayList<>(spelling.keySet());
        keys.sort((a, b) -> naturalCompare(spelling.get(a), spelling.get(b)));
        java.util.LinkedHashMap<String, Integer> out = new java.util.LinkedHashMap<>();
        for (String k : keys) out.put(spelling.get(k), n.get(k));
        return out;
    }

    public boolean matches(LibraryItem it) {
        if (kind == null) {
            if (!inAll(it)) return false;
        } else if (it.kind != kind) {
            return false;
        } else if (narrowing != null && !narrowing.test(it)) {
            return false;
        }
        return passesSharedAndSearch(it);
    }

    /**
     * What All is made of: the person's things. Project media waits under its own chip, and so do the
     * app's own built-in presets, until something is searched for ("Outrun" is then found).
     */
    private boolean inAll(LibraryItem it) {
        return !it.kind.hiddenByDefault() && !(it.builtIn && asked.isEmpty());
    }

    /** The All chip's count: exactly the items All shows under the current search and shared-in settings. */
    public int allCount(List<LibraryItem> all) {
        look(all);
        int n = 0;
        for (LibraryItem it : all) if (inAll(it) && passesSharedAndSearch(it)) n++;
        return n;
    }

    /** The items to show, filtered and sorted. Never modifies {@code all}. */
    public List<LibraryItem> apply(List<LibraryItem> all) {
        look(all);
        List<LibraryItem> out = new ArrayList<>();
        for (LibraryItem it : all) if (matches(it)) out.add(it);
        Collections.sort(out, comparator(sort));
        return out;
    }

    /** How many each chip would show under the current shared-in and search settings. */
    public Map<LibraryKind, Integer> counts(List<LibraryItem> all) {
        look(all);
        Map<LibraryKind, Integer> out = new EnumMap<>(LibraryKind.class);
        for (LibraryKind k : LibraryKind.values()) out.put(k, 0);
        for (LibraryItem it : all) {
            if (passesSharedAndSearch(it)) out.put(it.kind, out.get(it.kind) + 1);
        }
        return out;
    }

    // ── ordering ────────────────────────────────────────────────────────────────

    public static Comparator<LibraryItem> comparator(Sort sort) {
        if (sort == Sort.OLDEST) {
            return (a, b) -> {
                int c = Long.compare(a.modified, b.modified);
                return c != 0 ? c : compareFolded(a.folded().name, b.folded().name);
            };
        }
        if (sort == Sort.SIZE) {
            // Biggest first; anything whose size is not known yet (-1) goes last, newest first among equals.
            return (a, b) -> {
                int c = Long.compare(b.size, a.size);
                return c != 0 ? c : Long.compare(b.modified, a.modified);
            };
        }
        if (sort == Sort.NAME) {
            return (a, b) -> {
                int c = compareFolded(a.folded().name, b.folded().name);
                return c != 0 ? c : Long.compare(b.modified, a.modified);
            };
        }
        return (a, b) -> {
            int c = Long.compare(b.modified, a.modified);
            return c != 0 ? c : compareFolded(a.folded().name, b.folded().name);
        };
    }

    /** Case- and accent-blind, and digits compare as numbers: "Take 2" &lt; "Take 10". */
    public static int naturalCompare(String a, String b) {
        return compareFolded(fold(a), fold(b));
    }

    /** {@link #naturalCompare} for two names already folded. */
    static int compareFolded(String x, String y) {
        int i = 0, j = 0;
        while (i < x.length() && j < y.length()) {
            char cx = x.charAt(i), cy = y.charAt(j);
            if (Character.isDigit(cx) && Character.isDigit(cy)) {
                int si = i, sj = j;
                while (i < x.length() && Character.isDigit(x.charAt(i))) i++;
                while (j < y.length() && Character.isDigit(y.charAt(j))) j++;
                String nx = stripZeros(x.substring(si, i)), ny = stripZeros(y.substring(sj, j));
                if (nx.length() != ny.length()) return nx.length() - ny.length();
                int c = nx.compareTo(ny);
                if (c != 0) return c;
            } else {
                if (cx != cy) return cx - cy;
                i++;
                j++;
            }
        }
        return (x.length() - i) - (y.length() - j);
    }

    private static String stripZeros(String digits) {
        int k = 0;
        while (k < digits.length() - 1 && digits.charAt(k) == '0') k++;
        return digits.substring(k);
    }

    /** Lower case, accents removed: what search and name order both compare. */
    public static String fold(String s) {
        return Find.fold(s);
    }
}
