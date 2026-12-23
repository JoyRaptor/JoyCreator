package com.fadcam.ui.faditor.export;

/**
 * How long an export still takes, said only once it is a real estimate: a few seconds and 5% in (2% when it is slow), with three readings
 * in a row that name about the same end. Shown as rough words ("About 20 seconds left"), never "0s" while it works.
 */
public final class ExportTimeLeft {
    private static final long SETTLE_MS = 3000;
    private static final float SETTLE_PART = 0.05f;
    private static final long SLOW_MS = 20_000;
    private static final float SLOW_PART = 0.02f;
    private static final int AGREE = 3;

    private long firstAt = -1;
    private float firstPart;
    private float lastPart = -1;
    /** When it is expected to be done, on the caller's clock; -1 before any estimate. */
    private double end = -1;
    private int agreed;

    /**
     * One progress reading. {@code paceMs}: the exporter's own estimate, -1 when it has none (a film made in parts);
     * the pace since the first reading is used then.
     *
     * @return ms left, at least 1, or -1 while there is no real estimate to show
     */
    public long update(float part, long paceMs, long now) {
        if (firstAt < 0 || part < lastPart - 0.02f) {   // a new export
            firstAt = now;
            firstPart = part;
            end = -1;
            agreed = 0;
        }
        boolean moved = part > lastPart;
        lastPart = part;
        double left = paceMs >= 0 ? paceMs
                : part > firstPart ? (now - firstAt) * (double) (1f - part) / (part - firstPart) : -1;
        boolean far = part >= SETTLE_PART || (part >= SLOW_PART && now - firstAt >= SLOW_MS);
        if (moved && left >= 0 && far && now - firstAt >= SETTLE_MS) {
            double said = now + left;
            if (end >= 0) {
                boolean near = Math.abs(said - end) <= Math.max(3000, 0.35 * Math.max(left, end - now));
                agreed = near ? agreed + 1 : 0;
                end = near ? end * 0.7 + said * 0.3 : said;
            } else {
                end = said;
            }
        }
        if (agreed < AGREE || now > end + 10_000) return -1;   // long past its own promise: say nothing
        return Math.max(1, (long) (end - now));
    }

    /** The words' numbers: {0} a few seconds, {1, n} seconds in fives, {2, n} minutes, {3, h, m} hours. */
    public static int[] rough(long ms) {
        long s = (ms + 999) / 1000;
        if (s <= 7) return new int[]{0};
        long fives = (s + 2) / 5 * 5;
        if (fives < 60) return new int[]{1, (int) fives};
        long min = Math.max(1, (s + 30) / 60);
        if (min < 60) return new int[]{2, (int) min};
        long tens = (min + 5) / 10 * 10;
        return new int[]{3, (int) (tens / 60), (int) (tens % 60)};
    }

    public static String words(android.content.res.Resources r, long ms) {
        int[] v = rough(ms);
        switch (v[0]) {
            case 0: return r.getString(com.fadcam.R.string.export_left_few_seconds);
            case 1: return r.getString(com.fadcam.R.string.export_left_seconds, v[1]);
            case 2: return r.getQuantityString(com.fadcam.R.plurals.export_left_minutes, v[1], v[1]);
            default: return v[2] == 0 ? r.getQuantityString(com.fadcam.R.plurals.export_left_hours, v[1], v[1])
                    : r.getString(com.fadcam.R.string.export_left_hours_minutes, v[1], v[2]);
        }
    }
}
