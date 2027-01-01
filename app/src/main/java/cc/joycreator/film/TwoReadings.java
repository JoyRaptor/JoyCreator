package cc.joycreator.film;

/** When two readings of a film's length may shorten a clip ({@link SureFilmLength}). */
final class TwoReadings {
    /** Two readers count the last picture or the last sound differently. */
    static final long SAME_MS = 500;
    /** An answer this late (a slow card, a folder far away) would change a film somebody is already working on. */
    static final long LATE_MS = 15_000;
    /** A film changed this lately may still be growing: a recorder writes every two seconds. */
    static final long QUIET_MS = 10_000;

    private TwoReadings() {}

    /** The longer of the two when they agree, so less is cut; 0, cut nothing, in every other case. */
    static long agreed(long firstMs, long secondMs, boolean quiet, long tookMs) {
        return firstMs > 0 && secondMs > 0 && quiet && tookMs <= LATE_MS && Math.abs(firstMs - secondMs) <= SAME_MS ? Math.max(firstMs, secondMs) : 0;
    }

    /** Whether nobody was writing it: {size, changed at} before and after the second reading, null where it could not be opened. */
    static boolean quiet(long[] before, long[] after, long nowMs) {
        return before != null && after != null && before[0] == after[0] && before[1] == after[1] && nowMs - after[1] >= QUIET_MS;
    }
}
