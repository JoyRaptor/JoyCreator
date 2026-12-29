package android.util;

/** What OkHttp's Android build calls of the phone's log, off the phone. */
public final class Log {
    public static boolean isLoggable(String tag, int level) { return false; }
    public static int println(int level, String tag, String text) { return 0; }
    public static int w(String tag, String text, Throwable t) { return 0; }
    public static String getStackTraceString(Throwable t) { return String.valueOf(t); }
}
