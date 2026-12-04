package android.os;

/**
 * Host-test stand-in (JBX-41, 2026-12-04). The paint engine's Systrace wrapper (gl/media/MediaTrace) reads the SDK level and,
 * from 29 on, android.os.Trace, which the host does not have. 29 by default, so every test sees what it saw before this class
 * existed (MediaWindowPinTest counts on that host failure). A test that runs the stroke path sets 0 (no system trace asked
 * for) and puts 29 back. Android's own class wins on a device; android.jar is compile-only here.
 */
public class Build {
    public static class VERSION {
        public static int SDK_INT = 29;
    }
}
