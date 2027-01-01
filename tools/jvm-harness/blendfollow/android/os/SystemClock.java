package android.os;

/** Stand-in: the test's own clock. */
public final class SystemClock {
    public static volatile long now = 10_000;
    public static long uptimeMillis() { return now; }
    public static long elapsedRealtime() { return now; }
    private SystemClock() {}
}
