package com.fadcam.opengl;

/** How long a take waits for the part that draws it to come up. A phone that is busy may need seconds. */
public final class EngineWait {

    public static volatile long ms = 10_000;
    /** On the app's own thread nobody may wait longer than this. */
    static final long ON_MAIN_MS = 1500;

    /** Tests only: the drawing part comes up this much later, or takes this much longer for every picture. */
    public static volatile long lateForTestMs, slowForTestMs;
    /** Tests only: the encoder gives its pictures only once the take is being closed. */
    public static volatile boolean picturesLateForTest;
    /** Tests only: a film takes this much longer to close. */
    public static volatile long closesLateForTestMs;

    private EngineWait() { }

    /** Right before a film is closed, when nothing more goes into it. */
    static void closing() {
        if (closesLateForTestMs <= 0) return;
        try {
            Thread.sleep(closesLateForTestMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
