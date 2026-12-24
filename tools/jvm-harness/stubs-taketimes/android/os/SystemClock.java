package android.os;

public final class SystemClock {
    public static long elapsedRealtimeNanos() { return System.nanoTime() + 7_000_000_000_000L; }
    public static long elapsedRealtime() { return elapsedRealtimeNanos() / 1_000_000; }
}
