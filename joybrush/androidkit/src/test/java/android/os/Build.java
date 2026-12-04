package android.os;

/**
 * Host-test stand-in (JBX-41, 2026-12-04): the paint engine's stroke trace (gl/media/MediaTrace) reads the SDK level. 0 = an old
 * phone, so no system trace is asked for. Android's own class wins on a device; android.jar is compile-only here.
 */
public class Build {
    public static class VERSION {
        public static final int SDK_INT = 0;
    }
}
