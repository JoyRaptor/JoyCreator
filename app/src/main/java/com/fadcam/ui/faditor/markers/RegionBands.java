package com.fadcam.ui.faditor.markers;

import java.util.ArrayList;
import java.util.List;

/** Every region that overlaps the visible window, so the ruler can tint all of them (not only the active one). */
public final class RegionBands {
    private RegionBands() { }

    public static List<MarkerWorkspace.Region> visible(MarkerWorkspace.State s, long visStartMs, long visEndMs) {
        List<MarkerWorkspace.Region> out = new ArrayList<>();
        for (MarkerWorkspace.Region r : s.sortedRegions()) {
            if (r.outMs > visStartMs && r.inMs < visEndMs) out.add(r);
        }
        return out;
    }
}
