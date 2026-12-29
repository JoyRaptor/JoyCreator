package cc.joycreator.files;

import java.util.ArrayList;
import java.util.List;

/**
 * Lays films out in rows without cropping any of them (FILES-1, the designer's row rule in
 * CHOOSER-NATIVE.md). Every film keeps its shape; a row is as high as it must be for its films to
 * fill the width, and rows end where that height comes nearest to the wanted one. Plain Java,
 * tested in {@code tools/files-tests}.
 */
public final class FilmRows {

    /** The shape taken for a film whose shape is not known yet. */
    public static final float UNKNOWN = 16f / 9f;

    private FilmRows() {}

    /** One row: which films, how high, and how wide each one is. */
    public static final class Row {
        /** The place of the row's first film in the list. */
        public final int first;
        /** How many films it holds. */
        public final int count;
        public final float height;
        /** Each film's width, in the order of the list. */
        public final float[] widths;

        Row(int first, int count, float height, float[] widths) {
            this.first = first;
            this.count = count;
            this.height = height;
            this.widths = widths;
        }
    }

    /** A film's width by its height as the rule takes it: what is not known, or no shape at all, is 16:9. */
    public static float shape(float ratio) {
        return ratio > 0f && !Float.isNaN(ratio) && !Float.isInfinite(ratio) ? ratio : UNKNOWN;
    }

    /**
     * The rows for films of these shapes (width by height, in the order shown).
     *
     * @param width the room for a row, without the sides
     * @param gap   the space between two films of a row
     * @param want  the height a row should have; the last row is never higher
     * @param most  the height no row exceeds
     * @param alone the height one film alone on the whole screen may have; it takes the full width up to that
     */
    public static List<Row> rows(float[] ratios, float width, float gap, float want, float most, float alone) {
        List<Row> out = new ArrayList<>();
        if (ratios == null || ratios.length == 0 || !(width > 0f)) return out;
        int n = ratios.length;
        if (n == 1) {
            float r = shape(ratios[0]);
            float height = Math.max(1f, Math.min(width / r, alone));
            out.add(new Row(0, 1, height, new float[] {r * height}));
            return out;
        }
        int first = 0;
        while (first < n) {
            float sum = 0f;
            int count = 0;
            boolean full = false;
            while (first + count < n) {
                float r = shape(ratios[first + count]);
                float with = (width - gap * count) / (sum + r);
                if (count > 0 && with < want) {
                    // This film takes the row under the wanted height: end before it if that is nearer.
                    float without = (width - gap * (count - 1)) / sum;
                    if (without - want < want - with) {
                        full = true;
                        break;
                    }
                }
                sum += r;
                count++;
                if (with <= want) {
                    full = true;
                    break;
                }
            }
            float fills = (width - gap * (count - 1)) / sum;
            // A full row fills the width unless that makes it too high; the last one stays at the left.
            float height = Math.max(1f, Math.min(fills, full ? most : want));
            float[] widths = new float[count];
            for (int i = 0; i < count; i++) widths[i] = shape(ratios[first + i]) * height;
            out.add(new Row(first, count, height, widths));
            first += count;
        }
        return out;
    }
}
