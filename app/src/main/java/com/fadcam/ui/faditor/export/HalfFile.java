package com.fadcam.ui.faditor.export;

/** STU-exportretry: a stopped export's half-written file, removed on a thread of its own; {@link #gone} says whether it is. Pure Java. */
final class HalfFile {
    interface Removal { void run() throws Exception; }

    private volatile Thread removing;
    private volatile Exception failed;

    void remove(Removal how, java.util.function.Consumer<Exception> ifNot) {
        Thread t = new Thread(() -> {
            try {
                how.run();
            } catch (Exception e) {
                failed = e;
                ifNot.accept(e);
            }
        }, "faditor-direct-drop");
        removing = t;
        t.start();
    }

    /** Waits at most {@code waitMs}; true as well when nothing was to be removed. Not on the main thread. */
    boolean gone(long waitMs) {
        Thread t = removing;
        if (t == null) return true;
        try {
            t.join(waitMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return !t.isAlive() && failed == null;
    }

    /** After the rest: why there is no second try, or null to begin it (which looks at the free space first, as every start does). */
    static ExportFailureCause whyNoSecondTry(boolean halfFileGone, boolean jobThere) {
        return !halfFileGone ? ExportFailureCause.HALF_FILE_STAYS : !jobThere ? ExportFailureCause.ENCODER_STOPPED : null;
    }
}
