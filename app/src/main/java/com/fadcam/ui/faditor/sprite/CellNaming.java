package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bulk naming for a sprite sheet, kept out of the activity so it can be tested.
 *
 * <p>Two jobs: name every frame after the saved animation ("clip") that uses it, and copy one
 * sheet's names onto another sheet that has the same layout. Neither touches a name the person
 * typed unless they ask to overwrite.</p>
 */
public final class CellNaming {
    private CellNaming() { }

    /**
     * What each frame would be called after its clip: "Walk 1", "Walk 2"... (just "Idle" for a
     * one-frame clip). A frame in several clips keeps the first clip's name. Frames off the grid
     * are ignored. With {@code overwrite} false, frames that already have a name are left out.
     */
    @NonNull
    public static Map<Integer, String> planFromClips(@NonNull SpriteSheet sheet, boolean overwrite) {
        Map<Integer, String> plan = new LinkedHashMap<>();
        int count = sheet.cellCount();
        for (SpriteSheet.Preset p : sheet.getPresets()) {
            if (SpriteSheet.SEQUENCE_PRESET_ID.equals(p.id)) continue;
            String base = p.name == null ? "" : p.name.trim();
            if (base.isEmpty()) continue;
            int n = p.frames.size();
            for (int i = 0; i < n; i++) {
                Integer f = p.frames.get(i);
                if (f == null || f < 0 || f >= count || plan.containsKey(f)) continue;
                if (!overwrite && sheet.cellName(f) != null) continue;
                plan.put(f, n == 1 ? base : base + " " + (i + 1));
            }
        }
        return plan;
    }

    /** Write a plan; returns how many names actually changed. */
    public static int apply(@NonNull SpriteSheet sheet, @NonNull Map<Integer, String> plan) {
        int changed = 0;
        for (Map.Entry<Integer, String> e : plan.entrySet()) {
            String now = sheet.cellName(e.getKey());
            if (e.getValue().equals(now)) continue;
            if (sheet.setCellName(e.getKey(), e.getValue())) changed++;
        }
        return changed;
    }

    /**
     * Put {@code from}'s names on {@code to}, by cell number. Cells {@code to} does not have are
     * skipped; with {@code overwrite} false, cells that already have a name keep it.
     *
     * @return how many names changed
     */
    public static int copyNames(@NonNull SpriteSheet from, @NonNull SpriteSheet to, boolean overwrite) {
        if (from == to) return 0;
        Map<Integer, String> plan = new LinkedHashMap<>();
        int count = from.cellCount();
        for (int c = 0; c < count && c < to.cellCount(); c++) {
            String nm = from.cellName(c);
            if (nm == null) continue;
            if (!overwrite && to.cellName(c) != null) continue;
            plan.put(c, nm);
        }
        return apply(to, plan);
    }

    /**
     * The Undo of {@link #copyNames}: only the names it put there go. One typed or changed since stays, so the Undo can
     * wait on the screen while the person works on.
     *
     * @param was   the sheet's names before the copy, as {@link SpriteSheet#getCellNames} gives them
     * @param after the same just after it
     * @return how many names changed
     */
    public static int takeBack(@NonNull SpriteSheet sheet, @NonNull Map<Integer, String> was, @NonNull Map<Integer, String> after) {
        int changed = 0;
        for (int slot = 0; slot < sheet.cellCount(); slot++) {
            int drawing = sheet.sourceCell(slot);   // names belong to the drawing, wherever it sits now
            String put = after.get(drawing), old = was.get(drawing);
            if (put == null || put.equals(old) || !put.equals(sheet.getCellNames().get(drawing))) continue;
            if (sheet.setCellName(slot, old)) changed++;
        }
        return changed;
    }
}
