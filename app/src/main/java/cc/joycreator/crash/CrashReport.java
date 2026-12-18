package cc.joycreator.crash;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words of a crash report (CRASH-1, private beta): what happened, the app version, the phone model, the Android
 * version and the stack, and nothing personal. Plain Java (no Android), so the JVM suite proves the scrub
 * ({@code tools/jvm-harness/run-crashreport.sh}).
 *
 * <p>The scrub takes out what could name the owner or his work: folder paths, content:// and web addresses, email
 * addresses, quoted words in a message, picture/sound/document file names and long serial-like ids. Stack lines
 * (package, class, method, file and line) are kept whole; they are the app's own names.</p>
 */
public final class CrashReport {

    private CrashReport() { }

    public static final String CRASH = "crash", FREEZE = "freeze", NATIVE = "native";
    public static final int MAX_LINES = 160, MAX_CHARS = 12000;

    private static final String HEAD = "Joy Creator crash report";
    private static final String WHAT = "What happened: ";
    private static final String SAID_CRASH = "The app crashed";
    private static final String SAID_FREEZE = "The app froze (Android said it stopped responding)";
    private static final String SAID_NATIVE = "The app crashed in its drawing or video code";
    private static final String PROMISE = "Nothing else is in this report: no file names, pictures, words you wrote, "
            + "account details or phone serials.";

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern URI = Pattern.compile("\\b(content|file)://\\S+");
    private static final Pattern WEB = Pattern.compile("\\bhttps?://\\S+");
    // an absolute path on the phone's storage or the app's data (may hold spaces); a native library keeps its name
    private static final Pattern PATH = Pattern.compile(
            "(?<![\\w.])/(?:storage|sdcard|mnt|data|tmp|cache|apex|system/media)/[^\\n:()\\[\\],;\"']*");
    private static final Pattern LIB = Pattern.compile("([\\w.+-]+\\.(?:so|apk|oat|odex|vdex|dex))\\s*$");
    private static final Pattern THREAD_LINE = Pattern.compile("^\\s*\"[^\"\\n]*\"\\s.*\\bprio=.*$");
    private static final Pattern QUOTED = Pattern.compile("'[^'\\n]{1,200}'|\"[^\"\\n]{1,200}\"");
    private static final Pattern FILE_NAME = Pattern.compile(
            "(?<![\\w.$])[\\w-]{1,80}\\.(?i:mp4|mov|mkv|webm|3gp|m4a|mp3|wav|ogg|aac|flac|png|jpe?g|webp|gif|heic|bmp|"
                    + "psd|kra|ora|svg|md|txt|pdf|json|zip|joy\\w*)(?![\\w.$])");   // (not a package: cc.joycreator.avatar)
    // a serial-like token: letters and digits mixed, 8 or more, not part of a dotted name or a call
    private static final Pattern LONG_ID = Pattern.compile(
            "(?<![\\w.$])(?=[A-Za-z0-9_=-]*\\d)(?=[A-Za-z0-9_=-]*[A-Za-z])[A-Za-z0-9_=-]{8,}(?![\\w.$(])");

    /** Takes out of {@code text} what could name a person, a file or a phone. Line by line, so stack lines stay whole. */
    public static String scrub(String text) {
        if (text == null) return "";
        String[] lines = text.split("\n", -1);
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            out.append(scrubLine(lines[i]));
        }
        return out.toString();
    }

    private static String scrubLine(String line) {
        String s = EMAIL.matcher(line).replaceAll("<email>");
        s = URI.matcher(s).replaceAll("$1://<removed>");
        s = WEB.matcher(s).replaceAll("<link>");
        Matcher m = PATH.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            Matcher lib = LIB.matcher(m.group().trim());
            String keep = lib.find() ? "<path>/" + lib.group(1) : "<path>";
            boolean space = m.group().endsWith(" ");
            m.appendReplacement(b, Matcher.quoteReplacement(keep + (space ? " " : "")));
        }
        m.appendTail(b);
        s = b.toString();
        if (!THREAD_LINE.matcher(s).matches()) s = QUOTED.matcher(s).replaceAll("'<text>'");
        s = FILE_NAME.matcher(s).replaceAll("<file>");
        s = LONG_ID.matcher(s).replaceAll("<id>");
        return s;
    }

    /** The main thread's block of an Android freeze (ANR) trace: from its {@code "main" prio=} line to the blank line. */
    public static String mainThreadOf(String trace) {
        if (trace == null) return "";
        String[] lines = trace.split("\n");
        StringBuilder out = new StringBuilder();
        boolean in = false;
        for (String l : lines) {
            if (!in && l.startsWith("\"main\"") && l.contains("prio=")) in = true;
            else if (in && l.trim().isEmpty()) break;
            if (in) out.append(l).append('\n');
        }
        return out.toString().trim();
    }

    /** Cut to {@link #MAX_LINES} lines and {@link #MAX_CHARS} characters, so it fits a message; says when it cut. */
    public static String trim(String text) {
        if (text == null) return "";
        String[] lines = text.split("\n");
        StringBuilder out = new StringBuilder();
        int kept = 0;
        for (String l : lines) {
            if (kept >= MAX_LINES || out.length() + l.length() + 1 > MAX_CHARS) break;
            out.append(l).append('\n');
            kept++;
        }
        if (kept < lines.length) out.append("(").append(lines.length - kept).append(" more lines cut)\n");
        return out.toString().trim();
    }

    /** The whole report: header lines, the scrubbed and trimmed stack, and what is not in it. */
    public static String compose(String kind, long whenMillis, String app, String phone, String android,
                                 String thread, String stack) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        String said = FREEZE.equals(kind) ? SAID_FREEZE : NATIVE.equals(kind) ? SAID_NATIVE : SAID_CRASH;
        return HEAD + "\n"
                + WHAT + said + "\n"
                + "When: " + f.format(new Date(whenMillis)) + "\n"
                + "App: " + app + "\n"
                + "Phone: " + phone + "\n"
                + "Android: " + android + "\n"
                + "Thread: " + scrub(thread) + "\n"
                + "\n"
                + trim(scrub(stack)) + "\n"
                + "\n"
                + PROMISE + "\n";
    }

    /** Which kind a composed report is (for the offer's words). */
    public static String kindOf(String report) {
        if (report == null) return "";
        if (report.contains(WHAT + SAID_FREEZE)) return FREEZE;
        if (report.contains(WHAT + SAID_NATIVE)) return NATIVE;
        if (report.contains(WHAT + SAID_CRASH)) return CRASH;
        return "";
    }
}
