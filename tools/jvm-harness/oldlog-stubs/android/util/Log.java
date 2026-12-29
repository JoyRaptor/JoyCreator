package android.util;
public class Log {
    public static int w(String tag, String words, Throwable t) { return 0; }
    public static String getStackTraceString(Throwable t) { return t.toString(); }
}
