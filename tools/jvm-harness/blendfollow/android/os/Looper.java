package android.os;

/** Stand-in: there is one thread, the test's. */
public final class Looper {
    private static final Looper MAIN = new Looper();
    public static Looper getMainLooper() { return MAIN; }
    private Looper() {}
}
