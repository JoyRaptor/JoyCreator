package com.fadcam.ui.faditor.sprite;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bulk naming for sprite cells (SPRITELAB_PARITY: Name "from clips", "copy to other sheets").
 * Pure, so the rules are tested off the phone. Both calls return only the NEW names to write;
 * the caller applies them in one step, so it is one undo step.
 */
public final class CellNamer {
    private CellNamer() { }

    /** A saved clip, reduced to what naming needs. */
    public static final class Clip {
        final String name;
        final List<Integer> frames;
        public Clip(String name, List<Integer> frames) { this.name = name; this.frames = frames; }
    }

    /**
     * Name each cell after the first clip that plays it: "walk 1", "walk 2"... by place in the clip,
     * or just the clip name when the clip is one frame. Cells already named are left alone unless
     * {@code overwrite}; frames outside the sheet and clips with a blank name are ignored.
     */
    public static Map<Integer, String> fromClips(List<Clip> clips, int cellCount,
                                                 Map<Integer, String> existing, boolean overwrite) {
        Map<Integer, String> out = new LinkedHashMap<>();
        for (Clip c : clips) {
            String base = c.name == null ? "" : c.name.trim();
            if (base.isEmpty()) continue;
            for (int i = 0; i < c.frames.size(); i++) {
                int cell = c.frames.get(i);
                if (cell < 0 || cell >= cellCount || out.containsKey(cell)) continue;
                if (!overwrite && hasName(existing, cell)) continue;
                out.put(cell, c.frames.size() == 1 ? base : base + " " + (i + 1));
            }
        }
        return out;
    }

    /** The names to add to another sheet: same cell numbers, only cells that exist there. */
    public static Map<Integer, String> copy(Map<Integer, String> from, int targetCellCount,
                                            Map<Integer, String> targetExisting, boolean overwrite) {
        Map<Integer, String> out = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : from.entrySet()) {
            int cell = e.getKey();
            String n = e.getValue() == null ? "" : e.getValue().trim();
            if (n.isEmpty() || cell < 0 || cell >= targetCellCount) continue;
            if (!overwrite && hasName(targetExisting, cell)) continue;
            out.put(cell, n);
        }
        return out;
    }

    private static boolean hasName(Map<Integer, String> m, int cell) {
        String n = m.get(cell);
        return n != null && !n.trim().isEmpty();
    }
}
