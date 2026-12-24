package com.fadcam.ui.library;

import java.text.DateFormatSymbols;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * How a search is read, the same in the Library and the lobby's search palette: words compared without case, accents,
 * vowel points or odd marks, one slip of the finger forgiven, and "last week", "yesterday", "October", "13 Oct" or
 * "3 days ago" understood as when. Pure Java, tested on a plain JVM ({@code tools/library-tests}).
 */
public final class Find {

    private Find() {}

    // ── letters ─────────────────────────────────────────────────────────────

    /**
     * Lower case, accents removed, so "Café" and "cafe" are one word. For Hebrew and Arabic it also drops vowel points,
     * the marks that only set the reading direction, and the stretching line, and takes the letters people swap when
     * typing (alef with or without its sign, final yeh, teh marbuta) as one. Digits of any script count as 0 to 9.
     */
    public static String fold(String s) {
        if (s == null || s.isEmpty()) return "";
        String d = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(d.length());
        for (int k = 0; k < d.length(); k++) {
            char c = d.charAt(k);
            int type = Character.getType(c);
            if (type == Character.NON_SPACING_MARK || type == Character.FORMAT || c == 0x0640) continue;
            if (c == 0x0649) c = 0x064A;
            else if (c == 0x0629) c = 0x0647;
            else if (c == 0x0671) c = 0x0627;
            else if (type == Character.DECIMAL_DIGIT_NUMBER && c > '9') c = (char) ('0' + Character.digit(c, 10));
            out.append(c);
        }
        return out.toString().toLowerCase(Locale.ROOT);
    }

    /** Split on anything that is not a letter or a digit ("Wi-Fi" is "wi" and "fi"). */
    public static List<String> words(String folded) {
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

    /** True when {@code a} and {@code b} differ by exactly one letter changed, added, dropped or swapped. */
    public static boolean oneSlip(String a, String b) {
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

    /** One slip away from one of {@code among}, or from the start of it as far as the typing has got. Four letters at least. */
    public static boolean near(String w, List<String> among) {
        if (w.length() < 4) return false;
        for (String t : among) {
            if (oneSlip(w, t)) return true;
            for (int len = w.length() - 1; len <= w.length() + 1; len++) {
                if (len > 0 && len < t.length() && oneSlip(w, t.substring(0, len))) return true;
            }
        }
        return false;
    }

    // ── words that are not in the name: spoken, or written on the picture ────────

    /** A stretch of words with its folded twin, folded once where it is read, so typing only compares. */
    public static final class Words {
        public final String text;
        private final String folded;

        public Words(String text) {
            this.text = text == null ? "" : text.trim().replaceAll("\\s+", " ");
            StringBuilder b = new StringBuilder(" ");
            for (String w : words(fold(this.text))) b.append(w).append(' ');
            folded = b.toString();
        }

        /** A word starting with {@code w}; inside a word too in scripts that write "the" and "in" on its front. */
        public boolean has(String w) {
            return folded.contains(joins(w) ? w : " " + w);
        }

        /** "…at the beach house we found…": the word looked for with a few around it, or "" when it is not here. */
        public String around(String w) {
            String[] all = text.split(" ");
            for (int i = 0; i < all.length; i++) {
                boolean hit = false;
                for (String p : words(fold(all[i]))) if (joins(w) ? p.contains(w) : p.startsWith(w)) hit = true;
                if (!hit) continue;
                int from = Math.max(0, i - 2), to = Math.min(all.length, i + 4);
                StringBuilder b = new StringBuilder(from > 0 ? "…" : "");
                for (int k = from; k < to; k++) b.append(k > from ? " " : "").append(all[k]);
                return b.append(to < all.length ? "…" : "").toString();
            }
            return "";
        }

        private static boolean joins(String w) {
            char c = w.charAt(0);   // Hebrew and Arabic; Chinese and Japanese, which have no spaces
            return c >= 0x0590 && c <= 0x08FF || c >= 0x3040 && c <= 0x9FFF;
        }
    }

    // ── the question ────────────────────────────────────────────────────────

    /** One part of a search: a word, or a date in words. */
    public static final class Part {
        /** The words as typed, folded: one, or a whole date phrase, which a name may also simply contain. */
        public final List<String> words;
        /** From (included) to (left out), in milliseconds; both 0 when this part is not a date. */
        public final long from, to;

        Part(List<String> words, long from, long to) {
            this.words = words;
            this.from = from;
            this.to = to;
        }

        public boolean isDate() { return to > from; }

        public boolean holds(long when) { return isDate() && when >= from && when < to; }
    }

    /** What was typed. Every part must match. */
    public static final class Query {
        public static final Query NONE = new Query(Collections.<Part>emptyList());
        public final List<Part> parts;

        Query(List<Part> parts) { this.parts = parts; }

        public boolean isEmpty() { return parts.isEmpty(); }
    }

    /** The days people search by; the phone's own words for them are given in this order. */
    public enum Day { TODAY, YESTERDAY, THIS_WEEK, LAST_WEEK, THIS_MONTH, LAST_MONTH, THIS_YEAR, LAST_YEAR }

    private static final String[] ENGLISH = {"today", "yesterday", "this week", "last week", "this month", "last month",
            "this year", "last year"};

    /** Small words that say nothing by themselves: left out when something else was asked too. */
    private static final Set<String> SMALL = new HashSet<>(Arrays.asList("a", "an", "the", "my", "from", "of", "in", "on",
            "with", "and", "for", "about"));

    /**
     * Read a search.
     *
     * @param days the phone's own words for {@link Day}, in that order; null for English alone (always understood)
     */
    public static Query read(String typed, long now, TimeZone zone, Locale locale, String[] days) {
        List<String> w = words(fold(typed));
        if (w.isEmpty()) return Query.NONE;
        Dates dates = new Dates(now, zone, locale, days);
        List<Part> out = new ArrayList<>();
        for (int i = 0; i < w.size(); ) {
            Part p = dates.at(w, i);
            if (p == null) p = new Part(Collections.singletonList(w.get(i)), 0, 0);
            out.add(p);
            i += p.words.size();
        }
        if (out.size() > 1) {
            List<Part> said = new ArrayList<>();
            for (Part p : out) if (p.isDate() || !SMALL.contains(p.words.get(0))) said.add(p);
            if (!said.isEmpty()) out = said;
        }
        return new Query(out);
    }

    /** Dates in words, against one clock. */
    private static final class Dates {
        private final long now;
        private final TimeZone zone;
        private final Locale locale;
        private final List<List<String>> phrases = new ArrayList<>();
        private final List<Day> means = new ArrayList<>();
        private final List<String[]> months = new ArrayList<>(), weekdays = new ArrayList<>();

        Dates(long now, TimeZone zone, Locale locale, String[] days) {
            this.now = now;
            this.zone = zone;
            this.locale = locale;
            for (String[] set : new String[][]{ENGLISH, days}) {
                for (int i = 0; set != null && i < set.length && i < Day.values().length; i++) {
                    List<String> p = words(fold(set[i]));
                    if (!p.isEmpty() && !phrases.contains(p)) {
                        phrases.add(p);
                        means.add(Day.values()[i]);
                    }
                }
            }
            for (Locale l : new Locale[]{Locale.ENGLISH, locale}) {
                DateFormatSymbols s = DateFormatSymbols.getInstance(l);
                months.add(s.getMonths());
                months.add(s.getShortMonths());
                weekdays.add(s.getWeekdays());
                weekdays.add(s.getShortWeekdays());
            }
        }

        private Calendar today() {
            Calendar c = new GregorianCalendar(zone, locale);
            c.setTimeInMillis(now);
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            return c;
        }

        private static Part span(List<String> w, int at, int n, Calendar from, int field, int by) {
            Calendar to = (Calendar) from.clone();
            to.add(field, by);
            return new Part(new ArrayList<>(w.subList(at, at + n)), from.getTimeInMillis(), to.getTimeInMillis());
        }

        private static String get(List<String> w, int i) { return i < w.size() ? w.get(i) : ""; }

        /** The date phrase that starts at {@code i}, the longest there is, or null. */
        Part at(List<String> w, int i) {
            Part best = null;
            for (int k = 0; k < phrases.size(); k++) {
                List<String> p = phrases.get(k);
                if (says(w, i, p) && (best == null || p.size() > best.words.size())) best = day(w, i, p.size(), means.get(k));
            }
            if (best != null) return best;
            String a = w.get(i), b = get(w, i + 1), c = get(w, i + 2);
            Calendar t = today();
            // 2026-12-17
            int year = year(a);
            if (year > 0 && number(b) >= 1 && number(b) <= 12 && number(c) >= 1 && number(c) <= 31) {
                t.set(year, number(b) - 1, number(c));
                return span(w, i, 3, t, Calendar.DATE, 1);
            }
            // 3 days ago, a week ago
            int n = a.equals("a") || a.equals("one") ? 1 : number(a);
            if (n > 0 && c.equals("ago")) {
                if (b.startsWith("day")) { t.add(Calendar.DATE, -n); return span(w, i, 3, t, Calendar.DATE, 1); }
                if (b.startsWith("week")) { week(t); t.add(Calendar.DATE, -7 * n); return span(w, i, 3, t, Calendar.DATE, 7); }
                if (b.startsWith("month")) {
                    t.set(Calendar.DATE, 1);
                    t.add(Calendar.MONTH, -n);
                    return span(w, i, 3, t, Calendar.MONTH, 1);
                }
            }
            // 17 December, December 17, December, December 2025, last December
            boolean last = a.equals("last");
            int m = month(last ? b : a), d = 0, used = last ? 2 : 1;
            if (m < 0 && !last && dayNumber(a) > 0 && month(b) >= 0) {
                m = month(b);
                d = dayNumber(a);
                used = 2;
            } else if (m >= 0 && dayNumber(get(w, i + used)) > 0) {
                d = dayNumber(get(w, i + used));
                used++;
            }
            if (m >= 0) {
                int y = year(get(w, i + used));
                Calendar f = today();
                f.set(y > 0 ? y : t.get(Calendar.YEAR), m, d > 0 ? d : 1);
                if (y > 0) used++;
                else if (f.getTimeInMillis() > now || last && m == t.get(Calendar.MONTH)) f.add(Calendar.YEAR, -1);
                return span(w, i, used, f, d > 0 ? Calendar.DATE : Calendar.MONTH, 1);
            }
            // Monday, last Monday: the one just gone; "Monday" on a Monday is today
            int wd = weekday(last ? b : a);
            if (wd > 0) {
                int back = (t.get(Calendar.DAY_OF_WEEK) - wd + 7) % 7;
                t.add(Calendar.DATE, -(back == 0 && last ? 7 : back));
                return span(w, i, last ? 2 : 1, t, Calendar.DATE, 1);
            }
            if (year > 0) {
                t.set(year, Calendar.JANUARY, 1);
                return span(w, i, 1, t, Calendar.YEAR, 1);
            }
            return null;
        }

        /** The phrase, word for word; its last word may still be on its way ("last we"). */
        private static boolean says(List<String> w, int i, List<String> p) {
            if (i + p.size() > w.size()) return false;
            for (int k = 0; k < p.size(); k++) {
                String x = w.get(i + k);
                boolean typing = k > 0 && k == p.size() - 1 && i + k == w.size() - 1;
                if (!(typing ? p.get(k).startsWith(x) : p.get(k).equals(x))) return false;
            }
            return true;
        }

        private static void week(Calendar c) {
            while (c.get(Calendar.DAY_OF_WEEK) != c.getFirstDayOfWeek()) c.add(Calendar.DATE, -1);
        }

        private Part day(List<String> w, int i, int n, Day d) {
            Calendar t = today();
            switch (d) {
                case TODAY:
                    return span(w, i, n, t, Calendar.DATE, 1);
                case YESTERDAY:
                    t.add(Calendar.DATE, -1);
                    return span(w, i, n, t, Calendar.DATE, 1);
                case THIS_WEEK:
                    week(t);
                    return span(w, i, n, t, Calendar.DATE, 7);
                case LAST_WEEK:
                    week(t);
                    t.add(Calendar.DATE, -7);
                    return span(w, i, n, t, Calendar.DATE, 7);
                case THIS_MONTH:
                    t.set(Calendar.DATE, 1);
                    return span(w, i, n, t, Calendar.MONTH, 1);
                case LAST_MONTH:
                    t.set(Calendar.DATE, 1);
                    t.add(Calendar.MONTH, -1);
                    return span(w, i, n, t, Calendar.MONTH, 1);
                case THIS_YEAR:
                    t.set(t.get(Calendar.YEAR), Calendar.JANUARY, 1);
                    return span(w, i, n, t, Calendar.YEAR, 1);
                default:
                    t.set(t.get(Calendar.YEAR) - 1, Calendar.JANUARY, 1);
                    return span(w, i, n, t, Calendar.YEAR, 1);
            }
        }

        private int month(String s) { return named(s, months, 0); }

        /** Calendar.SUNDAY and on, or -1. */
        private int weekday(String s) { return named(s, weekdays, 1); }

        private static int named(String s, List<String[]> sets, int from) {
            if (s.length() < 3 && !(!s.isEmpty() && s.charAt(0) > 0x3000)) return -1;
            for (String[] names : sets) {
                for (int k = from; k < names.length; k++) {
                    if (fold(names[k]).replace(".", "").equals(s)) return k;
                }
            }
            return -1;
        }

        private static int number(String s) {
            if (s.isEmpty() || s.length() > 4) return -1;
            for (int k = 0; k < s.length(); k++) if (s.charAt(k) < '0' || s.charAt(k) > '9') return -1;
            return Integer.parseInt(s);
        }

        /** 17, 17th, 1st: a day of the month, or -1. */
        private static int dayNumber(String s) {
            int n = number(s.replaceFirst("(?<=[0-9])(st|nd|rd|th)$", ""));
            return n >= 1 && n <= 31 ? n : -1;
        }

        private int year(String s) {
            int n = s.length() == 4 ? number(s) : -1;
            return n >= 2000 && n <= today().get(Calendar.YEAR) ? n : -1;
        }
    }
}
