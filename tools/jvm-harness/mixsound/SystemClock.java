package android.os;

/** For Media3's own mixer off the device. */
public final class SystemClock {
    public static long elapsedRealtime() { return System.nanoTime() / 1_000_000; }
    public static long uptimeMillis() { return elapsedRealtime(); }
}
