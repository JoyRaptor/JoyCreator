package com.fadcam;

import cc.joycreator.log.LogBook;
import cc.joycreator.log.LogLine.Kind;

import java.util.regex.Pattern;

/**
 * What the app says of itself: to Android's own log, without addresses, keys and folders, and to the debug log a person can switch
 * on ({@link LogBook}, which cleans it far more strictly).
 */
public final class FLog {

    private static final String[] INSTEAD = {"[REDACTED_URL]", "[REDACTED_IP]", "$1=REDACTED", "[REDACTED_PATH]"};
    private static final Pattern[] PRIVATE = {
            Pattern.compile("(?i)https?://[^\\s\\]]+"),
            Pattern.compile("\\b(?:(?:25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(?:25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\b"),
            Pattern.compile("(?i)\\b(token|apikey|api_key|access_key|secret|password|pass|auth|bearer)\\b\\s*[:=]\\s*[A-Za-z0-9._\\-+/=]{6,}"),
            Pattern.compile("(?i)(?:/storage/|/sdcard/|/data/|/Users/|C:\\\\)[^\\s\"']+")};

    private FLog() { }

    public static void d(String tag, String message) { say(Kind.DEBUG, tag, message, null); }
    public static void d(String tag, String message, Throwable t) { say(Kind.DEBUG, tag, message, t); }
    public static void d(String tag, Object... parts) { say(Kind.DEBUG, tag, parts); }

    public static void i(String tag, String message) { say(Kind.INFO, tag, message, null); }
    public static void i(String tag, String message, Throwable t) { say(Kind.INFO, tag, message, t); }
    public static void i(String tag, Object... parts) { say(Kind.INFO, tag, parts); }

    public static void w(String tag, String message) { say(Kind.WARN, tag, message, null); }
    public static void w(String tag, String message, Throwable t) { say(Kind.WARN, tag, message, t); }
    public static void w(String tag, Object... parts) { say(Kind.WARN, tag, parts); }

    public static void e(String tag, String message) { say(Kind.ERROR, tag, message, null); }
    public static void e(String tag, String message, Throwable t) { say(Kind.ERROR, tag, message, t); }
    public static void e(String tag, Object... parts) { say(Kind.ERROR, tag, parts); }

    public static void v(String tag, String message) { say(Kind.VERBOSE, tag, message, null); }
    public static void v(String tag, String message, Throwable t) { say(Kind.VERBOSE, tag, message, t); }
    public static void v(String tag, Object... parts) { say(Kind.VERBOSE, tag, parts); }

    /** Words, numbers and a fault, in the order they come. */
    private static void say(Kind kind, String tag, Object[] parts) {
        StringBuilder words = new StringBuilder();
        Throwable thrown = null;
        if (parts != null) {
            for (Object p : parts) {
                if (p instanceof Throwable) thrown = (Throwable) p;
                else if (p != null) words.append(p);
            }
        }
        say(kind, tag, words.toString(), thrown);
    }

    private static void say(Kind kind, String tag, String message, Throwable t) {
        String by = tag == null || tag.isEmpty() ? "JoyCreator" : tag, words = message == null ? "" : message;
        LogBook.add(kind, by, words, t);
        if (t != null) words += "\n" + android.util.Log.getStackTraceString(t);
        for (int i = 0; i < PRIVATE.length; i++) words = PRIVATE[i].matcher(words).replaceAll(INSTEAD[i]);
        switch (kind) {                              // each by its own name: a release build drops d, i and v (proguard-rules.pro)
            case DEBUG: android.util.Log.d(by, words); break;
            case INFO: android.util.Log.i(by, words); break;
            case VERBOSE: android.util.Log.v(by, words); break;
            case WARN: android.util.Log.w(by, words); break;
            default: android.util.Log.e(by, words);
        }
    }
}