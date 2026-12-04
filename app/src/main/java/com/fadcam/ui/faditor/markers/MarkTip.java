package com.fadcam.ui.faditor.markers;

/** Which mark a pen or mouse is over on the ruler, so its name can be read without opening the list. */
public final class MarkTip {
    private MarkTip() { }

    public static final class Hit {
        public final String name;
        public final boolean region;
        public final long startMs;
        /** Same as {@link #startMs} for a bookmark. */
        public final long endMs;

        Hit(String name, boolean region, long startMs, long endMs) {
            this.name = name;
            this.region = region;
            this.startMs = startMs;
            this.endMs = endMs;
        }
    }

    /**
     * The nearest bookmark within the slack wins (a flag is drawn over the bands); otherwise the shortest region under
     * the pointer, so a region inside a longer one can still be read.
     */
    public static Hit at(MarkerWorkspace.State s, long ms, long slackMs) {
        if (s == null) return null;
        MarkerWorkspace.Point flag = null;
        long best = Long.MAX_VALUE;
        for (MarkerWorkspace.Point p : s.points) {
            long d = Math.abs(p.timeMs - ms);
            if (d <= slackMs && d < best) { flag = p; best = d; }
        }
        if (flag != null) return new Hit(flag.name, false, flag.timeMs, flag.timeMs);
        MarkerWorkspace.Region band = null;
        for (MarkerWorkspace.Region r : s.regions) {
            if (ms < r.inMs - slackMs || ms > r.outMs + slackMs) continue;
            if (band == null || r.durationMs() < band.durationMs()) band = r;
        }
        return band == null ? null : new Hit(band.name, true, band.inMs, band.outMs);
    }
}
