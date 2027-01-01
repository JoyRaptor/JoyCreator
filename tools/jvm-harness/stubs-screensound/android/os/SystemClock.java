package android.os;

/** A made clock: an hour goes by as fast as it can be worked out. */
public final class SystemClock {
    public static long ns;
    public static java.util.function.LongConsumer passes = by -> ns += by;
    public static long elapsedRealtimeNanos() { return ns; }
    public static long elapsedRealtime() { return ns / 1_000_000; }
    public static void sleep(long ms) { passes.accept(ms * 1_000_000); }
}
