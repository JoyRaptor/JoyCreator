package cc.joycreator.tape;

import java.util.concurrent.atomic.AtomicInteger;

/** While a stretch of tape that is in sight is read, reading that can wait stands still: a phone has only so many decoders and cores. */
public final class SightFirst {
    private static final AtomicInteger BUSY = new AtomicInteger();

    private SightFirst() {}

    public static void begin() { BUSY.incrementAndGet(); }

    /** Always after {@link #begin}, whatever happened. */
    public static void end() { BUSY.decrementAndGet(); }

    /** Called again and again by reading that can wait. */
    public static void giveWay() throws InterruptedException {
        while (BUSY.get() > 0) Thread.sleep(20);
    }
}
