package com.fadcam.ui.faditor.export;

/**
 * STU-exportretry, off device: a folder that will not let the half-written film go, and a phone that is full before the
 * second try. The folder and the free space are stand-ins; the classes are the app's own.
 */
public class ExportRetryTest {
    static int passed, failed;

    static void check(String what, boolean ok) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "ok: " : "FAIL: ") + what);
    }

    /** A place on a phone with so much room. */
    static final class Place extends java.io.File {
        final long total, free;
        Place(long total, long free) { super("place"); this.total = total; this.free = free; }
        @Override public long getTotalSpace() { return total; }
        @Override public long getUsableSpace() { return free; }
    }

    static ExportFailureCause after(HalfFile.Removal folder, long waitMs) {
        HalfFile h = new HalfFile();
        h.remove(folder, e -> { });
        return HalfFile.whyNoSecondTry(h.gone(waitMs), true);
    }

    public static void main(String[] a) throws Exception {
        // the half file
        check("nothing was written in a folder: the second try begins", new HalfFile().gone(0) && HalfFile.whyNoSecondTry(true, true) == null);
        boolean[] gone = {false};
        ExportFailureCause slow = after(() -> { Thread.sleep(300); gone[0] = true; }, 5000);
        check("a slow folder is waited for, and the file is gone before the second try", slow == null && gone[0]);
        check("a folder that refuses: no second try", after(() -> { throw new java.io.IOException("in use"); }, 5000) == ExportFailureCause.HALF_FILE_STAYS);
        java.util.concurrent.CountDownLatch answers = new java.util.concurrent.CountDownLatch(1);
        long t0 = System.nanoTime();
        ExportFailureCause hangs = after(answers::await, 200);
        check("a folder that does not answer: no second try, and no endless wait",
                hangs == ExportFailureCause.HALF_FILE_STAYS && (System.nanoTime() - t0) / 1_000_000L < 2000);
        answers.countDown();
        check("the export is not on the list any more: no second try, and not called twice",
                HalfFile.whyNoSecondTry(true, false) == ExportFailureCause.ENCODER_STOPPED);

        // the words
        ExportFailureCause stays = ExportFailureCause.classify(ExportFailureCause.HALF_FILE_STAYS_CLASS, "x");
        check("its own words, with Retry, and it does not say twice", stays.retryable && stays.userMessage.contains("still in the way") && !stays.userMessage.contains("twice"));
        ExportFailureCause once = ExportFailureCause.classify(ExportFailureCause.ENCODER_STOPPED_CLASS, "Codec exception");
        check("stopped once: not \"twice\"", once == ExportFailureCause.ENCODER_STOPPED && once.retryable && !once.userMessage.contains("twice"));
        ExportFailureCause twice = ExportFailureCause.classify(ExportFailureCause.ENCODER_GAVE_UP_CLASS, "Codec exception");
        check("stopped twice, with Retry, and no advice about the quality", twice.userMessage.contains("stopped twice") && twice.retryable && !twice.userMessage.contains("quality"));
        check("a format the phone cannot encode keeps its words", ExportFailureCause.classify("androidx.media3.transformer.ExportException", "Codec exception") == ExportFailureCause.CODEC_FAILURE);

        // a phone that is full when the second try begins
        long needs = ExportSpace.estimateBytes(60_000L, 20_000_000L, false, false);
        long big = 64L << 30;
        check("room before the first try", !ExportSpace.shortOfSpace(needs, ExportSpace.freeIn(new Place(big, needs + ExportSpace.RESERVE_BYTES + 1))));
        check("filled meanwhile: refused", ExportSpace.shortOfSpace(needs, ExportSpace.freeIn(new Place(big, needs))));
        check("filled to the last byte: refused", ExportSpace.shortOfSpace(needs, ExportSpace.freeIn(new Place(big, 0))));
        ExportFailureCause full = ExportFailureCause.classify(ExportFailureCause.NO_ROOM_CLASS, "needs more room");
        check("a full phone says space, not that the phone stopped", full == ExportFailureCause.STORAGE_FULL && full.retryable && !full.userMessage.contains("stopped"));

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
