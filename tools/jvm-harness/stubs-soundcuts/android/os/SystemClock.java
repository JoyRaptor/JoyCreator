package android.os;

/** For SoundCutsTest: android.jar's own needs a phone. */
public final class SystemClock {
    private SystemClock() { }
    public static long elapsedRealtime() { return System.nanoTime() / 1_000_000; }
    public static long uptimeMillis() { return System.nanoTime() / 1_000_000; }
    public static long elapsedRealtimeNanos() { return System.nanoTime(); }
}
