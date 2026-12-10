package com.fadcam.ui.faditor.ai.joybot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * P108 FIND MY WORK BY DESCRIBING IT. Joybot reads "the 50-minute video about security from a while back" or "my last
 * five projects" as words to look for, a length, a time and a count, and ranks the person's Library by them: words in
 * the name count most, words said in a project's transcript next, then a matching length, time and kind.
 *
 * <p>Pure (no Android): {@code tools/jvm-harness/run-worksearch.sh}.</p>
 */
public final class WorkSearch {

    private WorkSearch() {}

    /** One thing in the Library, as the search sees it. */
    public static final class Doc {
        public final String key;
        public final String name;
        /** The Library kind's name (PROJECTS, RECORDINGS...). */
        public final String kind;
        public final long modified;
        /** Length in ms, or -1 when it has none. */
        public final long durationMs;
        /** Words said in it (a project's transcripts), lower case; "" when none. */
        public final String said;

        public Doc(String key, String name, String kind, long modified, long durationMs, String said) {
            this.key = key;
            this.name = name == null ? "" : name;
            this.kind = kind == null ? "" : kind;
            this.modified = modified;
            this.durationMs = durationMs;
            this.said = said == null ? "" : said.toLowerCase(Locale.ROOT);
        }
    }

    /** What the description asks for. Any part may be missing. */
    public static final class Query {
        public final List<String> terms = new ArrayList<>();
        /** Wanted length in ms, or -1. */
        public long lengthMs = -1;
        /** Only things shorter / longer than this, or -1. */
        public long shorterThan = -1, longerThan = -1;
        /** Time window (ms since 1970), or -1 for open. */
        public long after = -1, before = -1;
        /** "my last five": how many, newest first; 0 when not asked. */
        public int count;
        /** Kinds hinted ("video", "drawing"): kind names. */
        public final Set<String> kinds = new LinkedHashSet<>();

        boolean hasTime() { return after >= 0 || before >= 0; }
    }

    /** A ranked result with the reasons it matched, in plain words. */
    public static final class Hit {
        public final Doc doc;
        public final double score;
        public final String why;

        Hit(Doc doc, double score, String why) {
            this.doc = doc;
            this.score = score;
            this.why = why;
        }
    }

    private static final long MIN = 60_000L, HOUR = 60 * MIN, DAY = 24 * HOUR;

    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "the", "a", "an", "of", "my", "me", "i", "to", "in", "on", "at", "for", "from", "with", "about", "and", "or",
            "that", "this", "it", "its", "is", "was", "were", "one", "ones", "some", "find", "show", "open", "get", "where",
            "what", "which", "did", "made", "make", "thing", "things", "stuff", "back", "while", "ago", "last", "latest",
            "recent", "recently", "new", "newest", "old", "older", "long", "short", "minute", "minutes", "min", "mins",
            "hour", "hours", "second", "seconds", "day", "days", "week", "weeks", "month", "months", "year", "years",
            "today", "yesterday", "can", "you", "please", "joybot", "had", "have", "there", "called", "named", "all",
            "just", "really", "maybe", "think", "like", "lot", "bit", "few", "couple", "half", "ish"));

    /** Kind words and the Library kinds they point at. */
    private static final String[][] KIND_WORDS = {
            {"video", "PROJECTS", "RECORDINGS", "EXPORTS", "CLIPS"}, {"videos", "PROJECTS", "RECORDINGS", "EXPORTS", "CLIPS"},
            {"project", "PROJECTS"}, {"projects", "PROJECTS"}, {"edit", "PROJECTS"}, {"edits", "PROJECTS"},
            {"recording", "RECORDINGS"}, {"recordings", "RECORDINGS"}, {"export", "EXPORTS"}, {"exports", "EXPORTS"},
            {"drawing", "DRAWINGS"}, {"drawings", "DRAWINGS"}, {"painting", "DRAWINGS"}, {"paintings", "DRAWINGS"},
            {"sketch", "DRAWINGS"}, {"sprite", "SPRITE_SHEETS"}, {"sprites", "SPRITE_SHEETS"}, {"sheet", "SPRITE_SHEETS"},
            {"avatar", "AVATARS"}, {"avatars", "AVATARS"}, {"character", "AVATARS"}, {"characters", "AVATARS"},
            {"photo", "PHOTOS", "IMAGES"}, {"photos", "PHOTOS", "IMAGES"}, {"picture", "PHOTOS", "IMAGES"},
            {"pictures", "PHOTOS", "IMAGES"}, {"image", "IMAGES", "PHOTOS"}, {"images", "IMAGES", "PHOTOS"},
            {"audio", "AUDIO"}, {"song", "AUDIO"}, {"songs", "AUDIO"}, {"music", "AUDIO"}, {"sound", "AUDIO"},
            {"document", "DOCUMENTS"}, {"documents", "DOCUMENTS"}, {"doc", "DOCUMENTS"}, {"clip", "CLIPS"}, {"clips", "CLIPS"}};

    private static final String[] NUMBERS = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
            "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty"};
    private static final String[] MONTHS = {"january", "february", "march", "april", "may", "june", "july", "august",
            "september", "october", "november", "december"};

    private static int number(String w) {
        if (w == null) return -1;
        if (w.matches("\\d{1,4}")) return Integer.parseInt(w);
        if (w.equals("a") || w.equals("an")) return 1;
        if (w.equals("thirty")) return 30;
        if (w.equals("forty")) return 40;
        if (w.equals("fifty")) return 50;
        if (w.equals("sixty")) return 60;
        for (int i = 0; i < NUMBERS.length; i++) if (NUMBERS[i].equals(w)) return i;
        return -1;
    }

    private static final String NUM = "(\\d{1,4}|an?|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|"
            + "fifteen|twenty|thirty|forty|fifty|sixty)";
    private static final Pattern LENGTH = Pattern.compile("\\b(half an|" + NUM + ")(?:\\s*|-)(hour|hr|minute|min|second|sec)s?\\b");
    private static final Pattern AGO = Pattern.compile("\\b" + NUM + "\\s+(day|week|month|year)s?\\s+ago\\b");
    private static final Pattern COUNT = Pattern.compile("\\b(?:last|latest|newest|recent)\\s+" + NUM + "\\b");

    /** Read a description. {@code now} and {@code zone} fix "yesterday" and "in March" (tests pass their own). */
    public static Query parse(String text, long now, TimeZone zone) {
        Query q = new Query();
        String s = text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[‘’]", "'");
        Matcher m = COUNT.matcher(s);
        if (m.find()) {
            q.count = Math.max(1, Math.min(50, number(m.group(1))));
            s = s.substring(0, m.start()) + " " + s.substring(m.end());
        }
        m = LENGTH.matcher(s);
        if (m.find()) {
            String n = m.group(1);
            String unit = m.group(3);
            double v = n.equals("half an") ? 0.5 : number(n);
            long per = unit.startsWith("h") ? HOUR : unit.startsWith("m") ? MIN : 1000L;
            q.lengthMs = (long) (v * per);
            s = s.substring(0, m.start()) + " " + s.substring(m.end());
        }
        if (q.lengthMs < 0) {
            if (s.matches(".*\\b(long|lengthy|longer)\\b.*")) q.longerThan = 20 * MIN;
            if (s.matches(".*\\b(short|quick|tiny)\\b.*")) q.shorterThan = 2 * MIN;
        }
        Calendar c = Calendar.getInstance(zone, Locale.US);
        c.setTimeInMillis(now);
        long startOfToday = startOfDay(c);
        m = AGO.matcher(s);
        if (m.find()) {
            int n = Math.max(1, number(m.group(1)));
            String u = m.group(2);
            long unit = u.equals("day") ? DAY : u.equals("week") ? 7 * DAY : u.equals("month") ? 30 * DAY : 365 * DAY;
            long centre = now - n * unit;
            long spread = Math.max(DAY, unit / 2 + (n > 1 ? unit / 2 : 0));
            q.after = centre - spread;
            q.before = centre + spread;
        } else if (s.matches(".*\\btoday\\b.*")) {
            q.after = startOfToday;
        } else if (s.matches(".*\\byesterday\\b.*")) {
            q.after = startOfToday - DAY;
            q.before = startOfToday;
        } else if (s.matches(".*\\bthis week\\b.*")) {
            q.after = now - 7 * DAY;
        } else if (s.matches(".*\\blast week\\b.*")) {
            q.after = now - 14 * DAY;
            q.before = now - 5 * DAY;
        } else if (s.matches(".*\\bthis month\\b.*")) {
            q.after = now - 31 * DAY;
        } else if (s.matches(".*\\blast month\\b.*")) {
            q.after = now - 62 * DAY;
            q.before = now - 25 * DAY;
        } else if (s.matches(".*\\blast year\\b.*")) {
            q.after = now - 2 * 365 * DAY;
            q.before = now - 300 * DAY;
        } else if (s.matches(".*\\b(a while (back|ago)|ages ago|long time ago|way back|some time ago|old)\\b.*")) {
            q.before = now - 14 * DAY;
        } else if (s.matches(".*\\b(recent|recently|new|newest|latest|just made)\\b.*")) {
            q.after = now - 7 * DAY;
        } else {
            for (int i = 0; i < MONTHS.length; i++) {
                if (s.matches(".*\\b(in|from|during|back in)\\s+" + MONTHS[i] + "\\b.*")) {
                    Calendar mc = Calendar.getInstance(zone, Locale.US);
                    mc.setTimeInMillis(now);
                    int year = mc.get(Calendar.YEAR);
                    if (i > mc.get(Calendar.MONTH)) year--;   // a month later than now means last year's
                    mc.clear();
                    mc.set(year, i, 1, 0, 0, 0);
                    q.after = mc.getTimeInMillis();
                    mc.add(Calendar.MONTH, 1);
                    q.before = mc.getTimeInMillis();
                    s = s.replaceAll("\\b" + MONTHS[i] + "\\b", " ");
                    break;
                }
            }
        }
        if (q.count == 0 && s.matches(".*\\b(last|latest|newest)\\s+(project|drawing|recording|video|export|sprite|avatar|photo|picture|song|thing)s?\\b.*")) {
            q.count = 1;
        }
        for (String w : s.split("[^a-z0-9']+")) {
            if (w.isEmpty()) continue;
            boolean kindWord = false;
            for (String[] k : KIND_WORDS) {
                if (k[0].equals(w)) {
                    q.kinds.addAll(Arrays.asList(k).subList(1, k.length));
                    kindWord = true;
                }
            }
            if (kindWord || STOP.contains(w) || number(w) >= 0 || w.length() < 2) continue;
            String t = stem(w.replace("'", ""));
            if (!t.isEmpty() && !q.terms.contains(t)) q.terms.add(t);
        }
        return q;
    }

    private static long startOfDay(Calendar c) {
        Calendar d = (Calendar) c.clone();
        d.set(Calendar.HOUR_OF_DAY, 0);
        d.set(Calendar.MINUTE, 0);
        d.set(Calendar.SECOND, 0);
        d.set(Calendar.MILLISECOND, 0);
        return d.getTimeInMillis();
    }

    /** A light stem: "dinosaurs" and "dinosaur" match, "security" stays itself. */
    static String stem(String w) {
        if (w.length() > 4 && w.endsWith("ies")) return w.substring(0, w.length() - 3) + "y";
        if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is")) {
            return w.substring(0, w.length() - 1);
        }
        return w;
    }

    private static int countIn(String hay, String term) {
        int n = 0;
        Matcher m = Pattern.compile("\\b" + Pattern.quote(term) + "(s|es)?\\b").matcher(hay);
        while (m.find() && n < 999) n++;
        return n;
    }

    /** Rank {@code docs} for {@code q}; at most {@code limit}, best first. */
    public static List<Hit> rank(List<Doc> docs, Query q, int limit) {
        List<Hit> out = new ArrayList<>();
        boolean words = !q.terms.isEmpty();
        for (Doc d : docs) {
            if (!q.kinds.isEmpty() && !q.kinds.contains(d.kind) && (q.count > 0 || !words)) continue;
            if (q.after >= 0 && d.modified < q.after) continue;
            if (q.before >= 0 && d.modified >= q.before) continue;
            if (q.shorterThan >= 0 && (d.durationMs < 0 || d.durationMs >= q.shorterThan)) continue;
            if (q.longerThan >= 0 && (d.durationMs < 0 || d.durationMs <= q.longerThan)) continue;
            double score = 0;
            List<String> why = new ArrayList<>();
            int matched = 0;
            String name = d.name.toLowerCase(Locale.ROOT);
            for (String t : q.terms) {
                boolean hit = false;
                if (countIn(name, t) > 0 || name.contains(t)) {
                    score += 6;
                    why.add("its name has “" + t + "”");
                    hit = true;
                }
                int said = d.said.isEmpty() ? 0 : countIn(d.said, t);
                if (said > 0) {
                    score += 2 + Math.min(3, Math.log(1 + said));
                    why.add("“" + t + "” is said " + said + (said == 1 ? " time" : " times"));
                    hit = true;
                }
                if (hit) matched++;
            }
            if (words && matched == 0) continue;   // asked for words it has none of
            if (words) score += 4.0 * matched / q.terms.size();
            if (!q.kinds.isEmpty() && q.kinds.contains(d.kind)) score += 1.5;
            if (q.lengthMs > 0) {
                if (d.durationMs <= 0) {
                    score -= 1;
                } else {
                    double off = Math.abs(d.durationMs - q.lengthMs) / (double) Math.max(q.lengthMs, MIN);
                    if (off <= 0.25) { score += 3 * (1 - off * 2); why.add("about the length you said"); }
                    else if (off > 1) score -= 2;
                }
            }
            if (q.hasTime()) why.add("from the time you said");
            out.add(new Hit(d, score, String.join(", ", why)));
        }
        if (q.count > 0 || (!words && q.lengthMs < 0)) {
            Collections.sort(out, (a, b) -> Long.compare(b.doc.modified, a.doc.modified));   // "my last five"
        } else {
            Collections.sort(out, (a, b) -> a.score != b.score ? Double.compare(b.score, a.score)
                    : Long.compare(b.doc.modified, a.doc.modified));
        }
        int n = q.count > 0 ? Math.min(q.count, limit) : limit;
        return out.size() > n ? new ArrayList<>(out.subList(0, n)) : out;
    }
}
