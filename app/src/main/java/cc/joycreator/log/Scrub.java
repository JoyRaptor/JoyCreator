package cc.joycreator.log;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What may not be in the debug log, taken out before a line is written: people send this file to strangers. Out go web and
 * folder addresses, file and project names, keys and passwords, where the phone is, and a person's own words. Rather too much
 * than too little: a line is cut where such a thing may begin, and of what is left only words that the app itself writes are
 * kept ({@code assets/log/words.txt}, made by {@code tools/make_log_words.py}); any other shows as "…". Plain Java, tested by
 * {@code tools/jvm-harness/run-debuglog.sh}.
 */
public final class Scrub {

    private Scrub() { }

    static final String WORDS = "<words>", FILE = "<file>", LINK = "<link>", SECRET = "<secret>", PLACE = "<place>", HELD = "(not kept: may hold your words)";
    static final int LONGEST = 600;

    /** These speak of nothing but a person's words: chats, scripts, notes, scanned codes. Only that they spoke is kept. */
    private static final Set<String> SILENT = new HashSet<>(Arrays.asList(ScrubTags.SILENT));
    /** These name files, projects, layers or places: their line is kept up to where the name would come. */
    private static final Set<String> NAMING = new HashSet<>(Arrays.asList(ScrubTags.NAMING));
    /** These speak of where the phone is: none of their numbers is kept. */
    private static final Set<String> PLACES = new HashSet<>(Arrays.asList(ScrubTags.PLACES));

    private static volatile Set<String> known = new HashSet<>();

    /** The words the app itself writes in its log lines. Until they are here, no word is known and none is kept. */
    static void words(Set<String> all) { known = all; }

    private static final Pattern NAME_COMES = Pattern.compile(
            "(?i)[:=~'\"\\[({<\\p{Nd}→]|->|\\b(?:for|of|to|from|on|in|at|as|with|into|over|item|media|folder|file|beside|made|preview|layer|page|project|microphone|share)\\b");
    private static final Pattern KEY = Pattern.compile("(?i)(token|api[ _-]?key|access[ _-]?key|secret|passw\\w*|passcode|\\bpass|\\bpin|auth\\w*|"
            + "cookie|credentials?|signature)([\"']?\\s*[:=]\\s*).*");
    private static final Pattern BEARER = Pattern.compile("(?i)\\b(bearer|basic)\\s+\\S+");
    private static final Pattern KEY_SHAPE = Pattern.compile("\\b(?:sk|pk|ghp|gho|xox[a-z]|AIza)[-_A-Za-z0-9]{8,}");
    private static final Pattern WEB = Pattern.compile("(?i)\\b[a-z][a-z0-9+.-]*:/{1,3}\\S.*|\\bwww\\.\\S+");
    private static final Pattern IP = Pattern.compile("\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b|\\b(?:[0-9A-Fa-f]{1,4}:){3,}[0-9A-Fa-f:]+");
    private static final Pattern FOLDER = Pattern.compile(
            "(?<![\\w.])/(?:storage|sdcard|mnt|data|tmp|cache|system/media|tree|document)\\b.*?(?=: (?:open|rename|write|read|stat) failed: E[A-Z]+|$)");
    private static final Pattern PAIR = Pattern.compile("[-~+]*\\p{Nd}{1,3}[.,٫]\\p{Nd}+(?:\\s*[,;/ ]\\s*[-~+]*|[-+])\\p{Nd}{1,3}[.,٫]\\p{Nd}+");
    private static final Pattern SPOT = Pattern.compile("(?i)\\b(lat|latitude|lon|lng|longitude)\\b[^\\p{Nd}]{0,4}\\p{Nd}+(?:[.,٫]\\p{Nd}+)?");
    private static final Pattern QUOTED = Pattern.compile("(?<![\\p{L}\\p{N}])['\"“«‘`].*");
    private static final Pattern FILE_NAME = Pattern.compile("[^\\s/]+\\.(?i:mp4|mov|mkv|webm|3gp|m4a|mp3|wav|ogg|aac|flac|png|jpe?g|webp|gif|heic|bmp|"
            + "psd|kra|ora|svg|md|txt|pdf|json|zip|html?|ttf|otf|fadrec|joy\\w*|tmp)(?![\\w(])");
    private static final Pattern BEFORE_NAME = Pattern.compile("\\b(?:for|of|to|from|on|in|at|as|with|into|item|media|file)\\b|[:=]");
    private static final Pattern PARSED = Pattern.compile("(?i)\\{.*|\\bvalue .* (?:of type|at) .*|\\b(?:no value for|unterminated|for input string|unparseable date|expected) .*");
    private static final Pattern OWN = Pattern.compile("(?i)name|title|text|label|caption|word|quer(?:y|ies)|prompt|project|page|layer|folder|file|dir|address|"
            + "location|coordinates|place|note|said|asked|answer|reply|ur[il]|path|json|content|body|doc|song|artist|contact|mail|user|owner|ssid|host|"
            + "template|theme|heading|script|data|description|geocoded|detected|recording:|segment:|trash|output|input");
    private static final Pattern PLAIN = Pattern.compile("^\\s*(?:-?\\d[\\d.,]*\\s?(?:ms|us|s|px|dp|MB|KB|kB|GB|fps|Hz|%|x\\d+|bytes)?|true|false|null|none|yes|no"
            + "|0x[0-9a-fA-F]+)(?=[\\s,;|)\\]]|$)");

    private static final Pattern EMAIL = Pattern.compile("[\\w.%+-]+@[\\w.-]+\\.\\p{L}{2,}");
    private static final Pattern LONG_CODE = Pattern.compile("(?<![\\w.$])(?=[\\w-]*\\d)(?=[\\w-]*[A-Za-z])[\\w-]{24,}(?![\\w.$(])");

    private static final Pattern NUMBER = Pattern.compile("[-~+]*\\p{Nd}[\\p{Nd}.,٫]*");
    private static final Pattern WORD = Pattern.compile("(?:[a-z]\\w*\\.){2,}[A-Z][\\w$]*|<\\w+>|[\\p{L}\\p{M}\\p{N}_$'’]+");
    private static final Pattern FIGURE = Pattern.compile("[0-9]+(?:[a-zA-Zµ]{1,3}|[x×][0-9]+[a-z]{0,3})?|0x[0-9a-fA-F]+|[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+|[A-Z]\\w*(?:Exception|Error)");
    private static final Pattern GAPS = Pattern.compile("…(?:[ ,.'-]*…)+");

    private static final Pattern FRAME = Pattern.compile("^\\s*(?:at [\\w.$/<>@-]+\\((?:[\\w$.-]+(?::\\d+)?|Native Method|Unknown Source[:\\d]*)\\)|\\.\\.\\. \\d+ (?:more|common frames omitted))\\s*$");
    private static final Pattern THROWN = Pattern.compile("^(\\s*(?:Caused by: |Suppressed: )?)([\\w$]+(?:\\.[\\w$]+)+)(?:: (.*))?$");

    /** The message as it may be kept. */
    public static String message(String tag, String message) {
        if (message == null || message.isEmpty()) return "";
        if (tag != null && SILENT.contains(tag)) return HELD;
        String[] all = message.split("\r?\n", -1);
        // a second line is a list, a file or a trace put into the message by hand
        String first = line(tag != null && NAMING.contains(tag) ? upToTheName(all[0]) : all[0]);
        for (String s : ScrubTags.THEN_A_NAME) if (all[0].contains(s)) first = line(all[0].substring(0, all[0].indexOf(s) + s.length())) + " " + WORDS;
        for (String s : ScrubTags.AFTER_A_NAME) if (all[0].contains(s)) first = WORDS + s;
        if (tag != null && PLACES.contains(tag)) first = NUMBER.matcher(first).replaceAll(PLACE);
        if (all.length == 1) return first;
        StringBuilder out = new StringBuilder(first);
        for (int i = 1; i < all.length; i++) {
            String kept = traceLine(all[i]);
            if (kept != null) out.append('\n').append(kept);
        }
        return out.toString();
    }

    /** A stack trace: every line of code, and of what was thrown its kind and as much of its words as may be kept. */
    public static String trace(String trace) {
        StringBuilder out = new StringBuilder();
        for (String l : trace.split("\r?\n")) {
            String kept = traceLine(l);
            if (kept != null) out.append(out.length() == 0 ? "" : "\n").append(kept);
        }
        return out.toString();
    }

    /** Null for a line that is neither code nor the kind of a fault: the words of a fault run on over lines like that. */
    private static String traceLine(String l) {
        if (FRAME.matcher(l).matches()) return l;
        Matcher m = THROWN.matcher(l);
        if (!m.matches()) return null;
        String said = m.group(3), kind = m.group(2);
        if (said == null || said.isEmpty()) return m.group(1) + kind;
        boolean parser = kind.contains("JSON") || kind.contains("Json") || kind.contains("Parse") || kind.contains("NumberFormat") || kind.contains("DateTime");
        return m.group(1) + kind + ": " + (parser ? WORDS : line(said));
    }

    private static String knownWords(String s) {
        Matcher m = WORD.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String w = m.group();
            boolean ours = w.charAt(0) == '<' || w.indexOf('.') > 0 || known.contains(w) || FIGURE.matcher(w).matches();
            m.appendReplacement(out, ours ? Matcher.quoteReplacement(w) : "…");
        }
        m.appendTail(out);
        return GAPS.matcher(out).replaceAll("…");
    }

    private static String upToTheName(String s) {
        Matcher m = NAME_COMES.matcher(s);
        if (!m.find()) return HELD;                      // it may be nothing but a name
        String head = s.substring(0, m.end()).trim();
        return m.end() >= s.trim().length() ? head : head + " " + WORDS;
    }

    private static String line(String s) {
        if (s.length() > 4 * LONGEST) s = s.substring(0, 4 * LONGEST);
        s = KEY.matcher(s).replaceAll("$1$2" + SECRET);
        s = BEARER.matcher(s).replaceAll("$1 " + SECRET);
        s = KEY_SHAPE.matcher(s).replaceAll(SECRET);
        s = WEB.matcher(s).replaceAll(LINK);
        s = IP.matcher(s).replaceAll(LINK);
        s = FOLDER.matcher(s).replaceAll(FILE);
        s = PAIR.matcher(s).replaceAll(PLACE);
        s = SPOT.matcher(s).replaceAll("$1 " + PLACE);
        s = PARSED.matcher(s).replaceAll(WORDS);
        s = ownWords(s);
        s = fileNames(s);
        s = QUOTED.matcher(s).replaceAll(WORDS);
        s = EMAIL.matcher(s).replaceAll(WORDS);
        s = LONG_CODE.matcher(s).replaceAll(SECRET);
        s = knownWords(s);
        return s.length() > LONGEST ? s.substring(0, LONGEST) + "…" : s;
    }

    /** "Project name: Our holiday, 3 layers": from a label that speaks of something a person named, only a plain number is kept. */
    private static String ownWords(String s) {
        int from = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ',' || c == ';' || c == '|') from = i + 1;
            if (c != ':' && c != '=') continue;
            String label = s.substring(Math.max(from, i - 60), i + 1).replaceAll("<\\w+>", ""), value = s.substring(i + 1);
            if (value.trim().isEmpty() || value.trim().startsWith("<") && value.trim().endsWith(">") && value.indexOf(' ', 1) < 0) return s;
            if (OWN.matcher(label).find() && !PLAIN.matcher(value).find()) return s.substring(0, i + 1) + " " + WORDS;
        }
        return s;
    }

    /** A file's name may have spaces in it: it is taken to begin at the last small word that leads up to one. */
    private static String fileNames(String s) {
        Matcher m = FILE_NAME.matcher(s);
        int last = -1;
        int start = -1;
        while (m.find()) {
            if (start < 0) start = m.start();
            last = m.end();
        }
        if (start < 0) return s;
        Matcher b = BEFORE_NAME.matcher(s).region(0, start);
        int cut = 0;
        if (b.find()) cut = b.end();                    // the first one: "for a day in June.mp4" is a name too
        return (s.substring(0, cut) + " " + FILE + s.substring(last)).trim();
    }
}
