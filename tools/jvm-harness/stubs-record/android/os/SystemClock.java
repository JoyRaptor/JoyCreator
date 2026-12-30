package android.os;

/** Stand-in: the clock and the wait that the take's times ask for. */
public final class SystemClock {
    private SystemClock() { }

    public static long elapsedRealtime() { return System.nanoTime() / 1_000_000L; }

    public static long uptimeMillis() { return elapsedRealtime(); }

    public static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
