package cc.joycreator.log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What may not be in the debug log, taken out before a line is written: people send this file to strangers. The app knows every line
 * it can write ({@code assets/log/lines.txt}, made by {@code tools/make_log_lines.py}): a message keeps the fixed words of the line it
 * was made from, and of what was filled in only what cannot be a person's: numbers, true and false, names of the app's own code,
 * kinds of fault. Anything else shows as "…", also when every word of it is one the app uses. Of a message that is no known line
 * no word is kept. Plain Java, tested by {@code tools/jvm-harness/run-debuglog.sh}.
 */
public final class Scrub {

    private Scrub() { }

    static final String MARK = "…", LINK = "<link>", SECRET = "<secret>", PLACE = "<place>";
    static final int LONGEST = 600;
    private static final char ANY = 1, KIND = 2, NAME = 3;

    /** These speak of where the phone is: none of their numbers is kept. */
    private static final Set<String> PLACES = new HashSet<>(Arrays.asList("GeotagHelper", "LocationHelper", "LocationGeocoder", "SensorDataProvider",
            "PlaceNews", "PlaceWatch"));
    /** Lines that hold the place, in classes whose other numbers are needed. */
    private static final Pattern PLACED = Pattern.compile("(?:Using location for |Location metadata set: |METADATA_CHECK: Found location ).*", Pattern.DOTALL);

    /** For the test that looks for classes that are missing there. */
    static Set<String> places() { return Collections.unmodifiableSet(PLACES); }

    /** One line the app can write: its fixed words, and what stands between each two of them. */
    private static final class Line {
        final String[] fixed;
        final char[] parts;
        final int letters, words;

        Line(String text) {
            List<String> f = new ArrayList<>();
            StringBuilder p = new StringBuilder();
            int from = 0, n = 0, w = 0;
            boolean in = false;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == ANY || c == KIND || c == NAME) {
                    f.add(text.substring(from, i));
                    p.append(c);
                    from = i + 1;
                }
                boolean letter = Character.isLetter(c);
                if (letter) n++;
                if (letter && !in) w++;
                in = letter;
            }
            f.add(text.substring(from));
            fixed = f.toArray(new String[0]);
            parts = p.toString().toCharArray();
            letters = n;
            words = w;
        }

        /** Where each filled-in part begins and ends, or null when the message is not this line. */
        int[] fit(String s) {
            int last = fixed.length - 1;
            if (last == 0) return s.equals(fixed[0]) ? new int[0] : null;
            if (!s.startsWith(fixed[0]) || !s.endsWith(fixed[last])) return null;
            int end = s.length() - fixed[last].length(), at = fixed[0].length();
            if (at > end) return null;
            int[] out = new int[last * 2];
            for (int i = 1; i <= last; i++) {
                int next = i == last ? end : s.indexOf(fixed[i], at);
                if (next < 0 || next + (i == last ? 0 : fixed[i].length()) > end) return null;
                out[i * 2 - 2] = at;
                out[i * 2 - 1] = next;
                at = next + fixed[i].length();
            }
            return out;
        }
    }

    private static final class Known {
        final Map<String, List<Line>> lines = new HashMap<>();
        final Set<String> wordless = new HashSet<>(), names = new HashSet<>();

        List<Line> of(String tag) {
            List<Line> l = lines.get(tag);
            return l == null ? Collections.emptyList() : l;
        }
    }

    private static volatile Known known = new Known();

    /** The lines of the list. Until they are here no message is known, and no word of any is kept. */
    static void lines(Iterable<String> all) {
        Known k = new Known();
        String tag = "*";
        for (String l : all) {
            if (l.startsWith("T\t")) tag = l.substring(2);
            else if (l.startsWith("N\t")) k.names.add(l.substring(2));
            else if (l.equals("O")) k.wordless.add(tag);
            else if (l.startsWith("P\t")) k.lines.computeIfAbsent(tag, t -> new ArrayList<>()).add(new Line(open(l.substring(2))));
        }
        known = k;
    }

    private static String open(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && ++i < s.length()) c = s.charAt(i) == 'n' ? '\n' : s.charAt(i);
            out.append(c);
        }
        return out.toString();
    }

    private static final Pattern KEY = Pattern.compile("(?i)(token|api[ _-]?key|access[ _-]?key|secret|passw\\w*|passcode|credentials?)([\"']?\\s*[:=]\\s*)(?!…)\\S.*");
    private static final Pattern PAIR = Pattern.compile("[-~+]*\\p{Nd}{1,3}[.,٫]\\p{Nd}{2,}(?:\\s*[,;/ ]\\s*[-~+]*|[-+])\\p{Nd}{1,3}[.,٫]\\p{Nd}{2,}");
    private static final Pattern SPOT = Pattern.compile("(?i)\\b(lat|latitude|lon|lng|longitude)\\b([^\\p{L}\\p{Nd}]{0,4})\\p{Nd}+(?:[.,٫]\\p{Nd}+)?");
    private static final Pattern NUMBER = Pattern.compile("[-~+]*\\p{Nd}[\\p{Nd}.,٫]*");
    private static final Pattern IP = Pattern.compile("\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b");

    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{M}\\p{N}_$]+(?:\\.[\\p{L}\\p{M}\\p{N}_$]+)*");
    private static final Pattern FIGURE = Pattern.compile("[0-9]+(?:\\.[0-9]+)?(?:E-?[0-9]+)?(?:ms|us|µs|ns|s|sec|min|h|px|dp|sp|fps|Hz|kHz|MHz|b|B|kB|KB|MB|GB|kbps|Mbps|bps|"
            + "dB|bytes|x[0-9]+(?:px|fps)?|f|L|p|K|EV|x)?|0x[0-9a-fA-F]{1,8}|true|false|null|NaN|Infinity");
    private static final Set<String> UNITS = new HashSet<>(Arrays.asList("ms", "us", "ns", "s", "sec", "min", "px", "dp", "fps", "Hz", "kHz", "KB", "MB", "GB", "kbps", "bytes", "dB"));
    private static final Pattern FAULT = Pattern.compile("(?:[a-z]\\w*\\.)+(?:\\w+\\$)?[A-Z]\\w*(?:Exception|Error|Fault)");
    private static final Set<String> CODES = new HashSet<>(Arrays.asList("ENOENT", "EACCES", "EPERM", "ENOSPC", "EIO", "EROFS", "EPIPE", "EBUSY", "EINVAL", "EMFILE", "ENOMEM",
            "ECONNREFUSED", "ECONNRESET", "ECONNABORTED", "ETIMEDOUT", "EEXIST", "ENOTDIR", "EFBIG", "ENODEV", "EBADF"));
    private static final Pattern ODD = Pattern.compile("[^\\s,;:()\\[\\]{}=+*/%.<>#|@&!?×→~-]");
    private static final Pattern GAPS = Pattern.compile("…(?:[^\\p{L}\\p{N}\\n…]*…)+");
    private static final Pattern FRAME = Pattern.compile("^\\s*(?:at [\\w.$/<>@-]+\\((?:[\\w$.-]+(?::\\d+)?|Native Method|Unknown Source[:\\d]*)\\)|\\.\\.\\. \\d+ (?:more|common frames omitted))\\s*$");
    private static final Pattern THROWN = Pattern.compile("^(\\s*(?:Caused by: |Suppressed: )?)((?:[a-z][\\w$]*\\.)+[A-Z][\\w$]*)(?:: (.*))?$");

    /** The message as it may be kept. */
    public static String message(String tag, String message) {
        if (message == null || message.isEmpty()) return "";
        String s = message.length() > 8 * LONGEST ? message.substring(0, 8 * LONGEST) : message;
        while (!s.isEmpty() && (s.charAt(0) == ' ' || s.charAt(0) == '\n')) s = s.substring(1);
        while (!s.isEmpty() && (s.charAt(s.length() - 1) == ' ' || s.charAt(s.length() - 1) == '\n')) s = s.substring(0, s.length() - 1);
        String t = tag == null ? "*" : tag;
        Known k = known;
        List<Line> own = k.of(t), any = k.of("*");
        // a filled-in name must not lend a line its words: with two that fit, the one that says less is taken, and a line of
        // a single word is not believed where messages without any fixed words are written too
        int least = k.wordless.contains(t) || k.wordless.contains("*") && own.isEmpty() ? 2 : 1;
        boolean place = PLACES.contains(t) || PLACED.matcher(s).matches();
        String out = made(k, s, best(own, any, s, least), place);
        if (out == null) out = pieces(k, s);
        if (place) out = NUMBER.matcher(out).replaceAll(PLACE);
        return guard(out);
    }

    private static Line best(List<Line> own, List<Line> any, String s, int least) {
        Line found = null;
        for (int i = 0; i < 2; i++) {
            for (Line l : i == 0 ? own : any) if (l.words >= least && (found == null || l.letters < found.letters) && l.fit(s) != null) found = l;
        }
        return found;
    }

    private static String made(Known k, String s, Line l, boolean place) {
        if (l == null) return null;
        int[] at = l.fit(s);
        StringBuilder out = new StringBuilder(l.fixed[0]);
        for (int i = 0; i < l.parts.length; i++) out.append(part(k, s.substring(at[2 * i], at[2 * i + 1]), l.parts[i])).append(l.fixed[i + 1]);
        return out.toString();
    }

    /** What was filled in: whole when all of it is harmless, else a mark, with the kind of fault it speaks of. */
    private static String part(Known k, String s, char kind) {
        if (s.trim().isEmpty() || s.equals("null")) return s;
        if (kind == NAME) return MARK;
        if (s.indexOf('\n') >= 0) return trace(s);
        boolean all = !ODD.matcher(TOKEN.matcher(s).replaceAll("")).find();
        StringBuilder faults = new StringBuilder();
        boolean figure = false;                          // "5 ms": a unit is one only after a number
        for (Matcher m = TOKEN.matcher(s); m.find(); ) {
            String t = m.group();
            if (CODES.contains(t) || FAULT.matcher(t).matches()) faults.append(' ').append(t);
            else if (!harmless(k, t, kind == KIND) && !(figure && UNITS.contains(t))) all = false;
            figure = Character.isDigit(t.charAt(t.length() - 1));
        }
        if (all) return s;
        Matcher m = THROWN.matcher(s);
        if (m.matches()) return traceLine(k, s);
        String said = said(k, s);
        return said != null ? said : faults.length() == 0 ? MARK : MARK + " (" + faults.substring(1) + ")";
    }

    /** One word alone, like CAMERA or Export, may be a name a person gave: only where a state or a kind is filled in is it the app's. */
    private static boolean harmless(Known k, String t, boolean kind) {
        if (FIGURE.matcher(t).matches() || CODES.contains(t)) return true;
        int dot = t.lastIndexOf('.');
        if (dot > 0) return FAULT.matcher(t).matches() || (t.startsWith("com.fadcam.") || t.startsWith("cc.joycreator.")) && k.names.contains(t.substring(dot + 1));
        return k.names.contains(t) && (kind || t.indexOf('_') > 0 || t.endsWith("Exception"));
    }

    /** What a fault says of itself, when it is one of the sentences we know; else null. */
    private static String said(Known k, String s) {
        Line l = best(k.of("!"), Collections.emptyList(), s, 2);
        if (l == null) return null;
        int[] at = l.fit(s);
        StringBuilder out = new StringBuilder(l.fixed[0]);
        for (int i = 0; i < l.parts.length; i++) {
            String p = s.substring(at[2 * i], at[2 * i + 1]);
            boolean all = !ODD.matcher(TOKEN.matcher(p).replaceAll("")).find();
            for (Matcher m = TOKEN.matcher(p); m.find(); ) all &= harmless(k, m.group(), false);
            out.append(all ? p : MARK).append(l.fixed[i + 1]);
        }
        return out.toString();
    }

    /** A message that is no line of ours: its numbers and the names of code in it, no words. */
    private static String pieces(Known k, String s) {
        StringBuilder out = new StringBuilder();
        for (String l : s.split("\n")) {
            if (out.length() > 0) out.append('\n');
            if (FRAME.matcher(l).matches() || THROWN.matcher(l).matches()) {
                out.append(traceLine(k, l));
                continue;
            }
            int from = 0;
            boolean place = PAIR.matcher(l).find() || SPOT.matcher(l).find();
            for (Matcher m = TOKEN.matcher(l); m.find(); from = m.end()) {
                out.append(ODD.matcher(l.substring(from, m.start())).replaceAll("")).append(!place && harmless(k, m.group(), false) || FAULT.matcher(m.group()).matches() ? m.group() : MARK);
            }
            out.append(ODD.matcher(l.substring(from)).replaceAll(""));
        }
        return GAPS.matcher(out).replaceAll(MARK);
    }

    /** Whatever the lines let through, these never go: keys, addresses in numbers, places on the map. */
    private static String guard(String s) {
        if (s.indexOf(':') >= 0 || s.indexOf('=') >= 0) s = KEY.matcher(s).replaceAll("$1$2" + SECRET);
        if (figures(s)) {
            s = IP.matcher(s).replaceAll(LINK);
            s = PAIR.matcher(s).replaceAll(PLACE);
            s = SPOT.matcher(s).replaceAll("$1$2" + PLACE);
        }
        return s.length() > LONGEST && s.indexOf('\n') < 0 ? s.substring(0, LONGEST) + MARK : s;
    }

    private static boolean figures(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isDigit(s.charAt(i))) return true;
        return false;
    }

    /** A stack trace: every line of code, and of what was thrown its kind and, if it is a sentence we know, what it says. */
    public static String trace(String trace) {
        StringBuilder out = new StringBuilder();
        Known k = known;
        for (String l : trace.split("\r?\n")) {
            String kept = traceLine(k, l);
            if (kept != null) out.append(out.length() == 0 ? "" : "\n").append(guard(kept));
        }
        return out.length() == 0 ? MARK : out.toString();
    }

    /** Null for a line that is neither code nor the kind of a fault: the words of a fault run on over lines like that. */
    private static String traceLine(Known k, String l) {
        if (FRAME.matcher(l).matches()) return l;
        Matcher m = THROWN.matcher(l);
        if (!m.matches()) return null;
        boolean fault = FAULT.matcher(m.group(2)).matches() || k.names.contains(m.group(2).substring(m.group(2).lastIndexOf('.') + 1));
        String kind = m.group(1) + (fault ? m.group(2) : MARK), words = m.group(3);
        if (words == null || words.isEmpty()) return kind;
        String said = said(k, words);
        return kind + ": " + (said == null ? MARK : said);
    }
}
