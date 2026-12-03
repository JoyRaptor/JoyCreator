package com.fadcam.ui.faditor.sprite;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bulk naming of sprite cells, as plain maths with no Android in it so a host test can run it.
 *
 * <p>Two tools: name the cells FROM the clips that use them ("walk 1", "walk 2", ...), and copy
 * names from one sheet to another. Both only ever FILL cells that have no name, unless the
 * caller asks to overwrite, so a hand-typed name is never lost to a bulk press.</p>
 */
public final class CellNaming {
    private CellNaming() {}

    /** One clip as the naming sees it: a name and the cells it plays, in order. */
    public static final class Clip {
        public final String name;
        public final List<Integer> frames;
        public Clip(String name, List<Integer> frames) { this.name = name; this.frames = frames; }
    }

    /**
     * The names "from clips" would give: cell number to name.
     *
     * <p>A clip "walk" over cells 4, 5, 6 gives "walk 1", "walk 2", "walk 3". A clip of one frame
     * is just "walk". A cell used by several clips takes the FIRST clip's name. A frame that
     * repeats inside one clip (ping-pong) names the cell once. Cells outside {@code cellCount}
     * and blank clip names are skipped. Cells already in {@code existing} are left alone unless
     * {@code overwrite}.</p>
     */
    public static Map<Integer, String> fromClips(List<Clip> clips, int cellCount,
                                                 Map<Integer, String> existing, boolean overwrite) {
        Map<Integer, String> out = new LinkedHashMap<>();
        for (Clip c : clips) {
            String base = c.name == null ? "" : c.name.trim();
            if (base.isEmpty()) continue;
            List<Integer> distinct = new ArrayList<>();
            for (int f : c.frames) if (f >= 0 && f < cellCount && !distinct.contains(f)) distinct.add(f);
            for (int i = 0; i < distinct.size(); i++) {
                int cell = distinct.get(i);
                if (out.containsKey(cell)) continue;
                if (!overwrite && hasName(existing, cell)) continue;
                out.put(cell, distinct.size() == 1 ? base : base + " " + (i + 1));
            }
        }
        return out;
    }

    /**
     * The names that copying {@code from} onto a sheet of {@code targetCells} cells would write:
     * same cell number, same name. Cells past the target's end are dropped; named target cells
     * are kept unless {@code overwrite}.
     */
    public static Map<Integer, String> copyNames(Map<Integer, String> from, int targetCells,
                                                 Map<Integer, String> targetExisting, boolean overwrite) {
        Map<Integer, String> out = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : from.entrySet()) {
            int cell = e.getKey();
            String n = e.getValue() == null ? "" : e.getValue().trim();
            if (n.isEmpty() || cell < 0 || cell >= targetCells) continue;
            if (!overwrite && hasName(targetExisting, cell)) continue;
            out.put(cell, n);
        }
        return out;
    }

    private static boolean hasName(Map<Integer, String> m, int cell) {
        String n = m == null ? null : m.get(cell);
        return n != null && !n.trim().isEmpty();
    }
}
