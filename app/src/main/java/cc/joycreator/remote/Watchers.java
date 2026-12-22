package cc.joycreator.remote;

import java.util.HashMap;
import java.util.Map;

/** Who is watching right now: the addresses that were given picture in the last few seconds. Plain Java, any thread. */
public final class Watchers {

    /** Pieces are two seconds long; a browser that took none for this long has stopped watching. */
    public static final long GONE_MS = 10_000L;

    private final Map<String, Long> seen = new HashMap<>();
    private long bytes;

    /** Only for a request that was let in: a stranger's knock is not a watcher. */
    public synchronized void gave(String address, long size, long nowMs) {
        seen.put(address, nowMs);
        bytes += size;
    }

    public synchronized int now(long nowMs) {
        seen.values().removeIf(t -> nowMs - t > GONE_MS);
        return seen.size();
    }

    public synchronized long bytes() {
        return bytes;
    }

    public synchronized void reset() {
        seen.clear();
        bytes = 0;
    }
}
