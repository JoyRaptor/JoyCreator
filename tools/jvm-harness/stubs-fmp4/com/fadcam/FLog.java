package com.fadcam;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class FLog {
    public static final java.util.List<String> lines = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    public static void v(String t, String m) { lines.add(m); }
    public static void d(String t, String m) { lines.add(m); }
    public static void i(String t, String m) { lines.add(m); }
    public static void w(String t, String m) { lines.add(m); }
    public static void w(String t, String m, Throwable x) { lines.add(m + " " + x); }
    public static void e(String t, String m) { lines.add(m); }
    public static void e(String t, String m, Throwable x) { lines.add(m + " " + x); }
    private FLog() {}
}
