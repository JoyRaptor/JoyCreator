package cc.joycreator.avatar.intake;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The "Cut out" door (P051): one picture with a plain background, every separate drawing on it found for you. The sheet cutter does
 * the finding (background taken away where it touches the edge, joined pixels grouped); this only decides which finds are worth
 * offering and in what order: biggest first, and leave out specks (dust, a stray mark) that are tiny next to the biggest. Pure Java.
 */
public final class AutoCutout {
    /** A find smaller than this share of the biggest find is a speck, not a part. */
    public static final double SPECK_SHARE = 0.01;

    private AutoCutout() {
    }

    /** The finds worth offering, biggest first (by how many pixels each holds). */
    public static List<SheetCutter.Comp> ranked(SheetCutter.Sheet s) {
        List<SheetCutter.Comp> out = new ArrayList<>(s.found);
        Collections.sort(out, (a, b) -> b.n != a.n ? Integer.compare(b.n, a.n) : Integer.compare(a.id, b.id));
        if (out.isEmpty()) return out;
        double floor = out.get(0).n * SPECK_SHARE;
        List<SheetCutter.Comp> keep = new ArrayList<>();
        for (SheetCutter.Comp c : out) if (c.n >= floor) keep.add(c);
        return keep;
    }

    /** Which of the offered finds stay: a tick for each, all ticked to begin with; one tap flips one. */
    public static final class Ticks {
        public final List<SheetCutter.Comp> offered;
        private final boolean[] on;

        public Ticks(List<SheetCutter.Comp> offered) {
            this.offered = offered;
            on = new boolean[offered.size()];
            java.util.Arrays.fill(on, true);
        }

        public boolean isOn(int i) {
            return on[i];
        }

        public void flip(int i) {
            on[i] = !on[i];
        }

        public int count() {
            int n = 0;
            for (boolean b : on) if (b) n++;
            return n;
        }

        /** The ticked finds, still biggest first. */
        public List<SheetCutter.Comp> kept() {
            List<SheetCutter.Comp> out = new ArrayList<>();
            for (int i = 0; i < on.length; i++) if (on[i]) out.add(offered.get(i));
            return out;
        }
    }
}
