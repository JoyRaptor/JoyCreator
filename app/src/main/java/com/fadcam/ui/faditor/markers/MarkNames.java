package com.fadcam.ui.faditor.markers;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Names the mark(s) sitting at a time, so a jump to a flag can say what it landed on ("Drop",
 * "Verse (start)"). Pure Java; the editor shows the text and passes its own translated words.
 */
public final class MarkNames {
    private MarkNames() { }

    /** English words, used by the host test. */
    public static String at(MarkerWorkspace.State s, long ms, long toleranceMs) {
        return at(s, ms, toleranceMs, "%s (start)", "%s (end)", "Region");
    }

    /**
     * @param startFmt/endFmt one %s, the region's name
     * @param regionFallback name used when a region's name is blank
     * @return the names joined by ", ", or null when nothing is marked there
     */
    public static String at(MarkerWorkspace.State s, long ms, long toleranceMs,
                            String startFmt, String endFmt, String regionFallback) {
        if (s == null) return null;
        Set<String> out = new LinkedHashSet<>();
        for (MarkerWorkspace.Point p : s.points) {
            if (p != null && Math.abs(p.timeMs - ms) <= toleranceMs) out.add(clean(p.name, "Bookmark"));
        }
        for (MarkerWorkspace.Region r : s.regions) {
            if (r == null) continue;
            if (Math.abs(r.outMs - ms) <= toleranceMs) out.add(String.format(endFmt, clean(r.name, regionFallback)));
        }
        for (MarkerWorkspace.Region r : s.regions) {
            if (r != null && Math.abs(r.inMs - ms) <= toleranceMs) out.add(String.format(startFmt, clean(r.name, regionFallback)));
        }
        return out.isEmpty() ? null : String.join(", ", out);
    }

    private static String clean(String name, String fallback) {
        return name == null || name.trim().isEmpty() ? fallback : name.trim();
    }
}
