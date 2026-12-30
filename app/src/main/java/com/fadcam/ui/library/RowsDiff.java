package com.fadcam.ui.library;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What changed between two lists of cards, each card known by its own key: which went, which came, which stayed. The
 * same answer DiffUtil gives (the most cards that can stay in place), but in the time it takes to read the lists. DiffUtil's
 * time grows with the square of what changed: 5,000 cards put in another order took 46 million looks, 3.2 seconds on
 * a PC and far longer on a phone, with the screen frozen (12-25).
 *
 * <p>Pure Java, tested in tools/library-tests.</p>
 */
final class RowsDiff {

    /** Told in an order a list view can follow: what went, from the end; what came, from the start; then what stayed (new places). */
    interface Told {
        void went(int at, int count);
        void came(int at, int count);
        /** This card stayed: {@code was} is its old place, {@code is} its new one. */
        void stayed(int was, int is);
    }

    private RowsDiff() {}

    static void tell(List<String> old, List<String> now, Told to) {
        int n = old.size(), m = now.size();
        int[] from = new int[m];         // the old place of each card that stays, -1 for one that came
        Arrays.fill(from, -1);
        // Most changes touch one spot: what is the same at both ends stays, without a look at the rest.
        int head = 0, tail = 0;
        while (head < n && head < m && old.get(head).equals(now.get(head))) { from[head] = head; head++; }
        while (tail < n - head && tail < m - head && old.get(n - 1 - tail).equals(now.get(m - 1 - tail))) {
            from[m - 1 - tail] = n - 1 - tail;
            tail++;
        }
        middle(old, now, head, n - tail, m - tail, from);

        boolean[] kept = new boolean[n];
        for (int f : from) if (f >= 0) kept[f] = true;
        for (int i = n; i > 0; ) {
            if (kept[i - 1]) { i--; continue; }
            int end = i;
            while (i > 0 && !kept[i - 1]) i--;
            to.went(i, end - i);
        }
        for (int i = 0; i < m; ) {
            if (from[i] >= 0) { i++; continue; }
            int start = i;
            while (i < m && from[i] < 0) i++;
            to.came(start, i - start);
        }
        for (int i = 0; i < m; i++) if (from[i] >= 0) to.stayed(from[i], i);
    }

    /** The longest run of cards that are in both lists in the same order (longest rising run of old places). */
    private static void middle(List<String> old, List<String> now, int head, int n, int m, int[] from) {
        if (head >= n || head >= m) return;
        Map<String, Integer> places = new HashMap<>((n - head) * 2);
        for (int i = head; i < n; i++) places.put(old.get(i), i);
        int[] place = new int[m], before = new int[m], best = new int[m - head];   // best[k]: where the lowest run of k + 1 ends
        int longest = 0;
        for (int i = head; i < m; i++) {
            Integer p = places.get(now.get(i));
            if (p == null) continue;
            place[i] = p;
            int lo = 0, hi = longest;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (place[best[mid]] < p) lo = mid + 1; else hi = mid;
            }
            before[i] = lo == 0 ? -1 : best[lo - 1];
            best[lo] = i;
            if (lo == longest) longest++;
        }
        for (int i = longest == 0 ? -1 : best[longest - 1]; i >= 0; i = before[i]) from[i] = place[i];
    }
}
