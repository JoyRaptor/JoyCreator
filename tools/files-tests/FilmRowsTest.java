import cc.joycreator.files.FilmRows;
import cc.joycreator.files.FilmRows.Row;

import java.util.List;
import java.util.Random;

/** The row rule of the film chooser. Run with tools/files-tests/run.sh. */
public final class FilmRowsTest {
    private static int checks;

    private static void yes(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    private static void near(float want, float got, String what) {
        checks++;
        if (Math.abs(want - got) > 0.01f) throw new AssertionError(what + ": wanted " + want + " but got " + got);
    }

    private static List<Row> rows(float width, float... ratios) {
        return FilmRows.rows(ratios, width, 14f, 112f, 190f, 240f);
    }

    public static void main(String[] args) {
        float wide = 16f / 9f, tall = 9f / 16f;
        // 390 dp wide, 16 at both sides: 358 for a row.
        float w = 358f;

        // Nothing: no rows.
        yes(rows(w).isEmpty(), "no films, no rows");
        yes(FilmRows.rows(null, w, 14, 112, 190, 240).isEmpty(), "no list, no rows");
        yes(rows(0f, wide).isEmpty(), "no room, no rows");

        // One film alone on the whole screen takes the full width, at most 240 high, in its own shape.
        List<Row> one = rows(w, wide);
        yes(one.size() == 1 && one.get(0).count == 1, "one film, one row");
        near(w, one.get(0).widths[0], "one wide film alone takes the full width");
        near(w / wide, one.get(0).height, "and keeps its shape");
        List<Row> oneTall = rows(w, tall);
        near(240f, oneTall.get(0).height, "one tall film alone is at most 240 high");
        near(240f * tall, oneTall.get(0).widths[0], "and keeps its shape");

        // Two wide films: (358-14)/(2*1.778) = 96.75 is nearer to 112 than one alone at 201, so they share a row.
        List<Row> two = rows(w, wide, wide);
        yes(two.size() == 1 && two.get(0).count == 2, "two wide films share a row");
        near(96.75f, two.get(0).height, "and fill the width");
        near(w, two.get(0).widths[0] + two.get(0).widths[1] + 14f, "to the last dp");

        // Three wide films: the third would take the row from 96.75 to 61.9; 96.75 is nearer, so it starts the next row.
        List<Row> three = rows(w, wide, wide, wide);
        yes(three.size() == 2 && three.get(0).count == 2 && three.get(1).count == 1, "the third starts a new row");
        near(112f, three.get(1).height, "the last row is at most 112");
        yes(three.get(1).first == 2, "and holds the third film");

        // A wide and a tall one: 344/(1.778+0.5625) = 146.97; a third wide film gives 80.1.
        // 146.97 is 34.97 away, 80.1 is 31.9 away: the third joins.
        List<Row> mixed = rows(w, wide, tall, wide);
        yes(mixed.size() == 1 && mixed.get(0).count == 3, "wide, tall, wide in one row");
        near((w - 28f) / (wide + tall + wide), mixed.get(0).height, "at the height that fills the width");

        // A row that ends early may not exceed 190: two tall films alone would be 305 high.
        // With a third and fourth: 4 tall = (358-42)/2.25 = 140.4; a fifth = (358-56)/2.8125 = 107.4, nearer: five in the row.
        List<Row> talls = rows(w, tall, tall, tall, tall, tall, tall);
        yes(talls.get(0).count == 5, "five tall films in the first row, got " + talls.get(0).count);
        near(302f / (5 * tall), talls.get(0).height, "filling the width");
        yes(talls.size() == 2 && talls.get(1).count == 1 && talls.get(1).height <= 112f, "the sixth alone, at most 112");

        // A very wide one alone is lower than wanted and fills the width.
        List<Row> pano = rows(w, 6f, wide);
        yes(pano.get(0).count == 1, "a panorama has its own row");
        near(w / 6f, pano.get(0).height, "as high as its shape gives");

        // The cap: a film that ends its row at more than 190 is 190 high and does not fill the width.
        // Shape 1.7 alone: 210.6, which is 98.6 from 112; with a strip of 30 to 1 the row would be 10.9 high,
        // 101.1 from 112: it ends before the strip.
        List<Row> capped = rows(w, 1.7f, 30f, 1f);
        yes(capped.get(0).count == 1, "ended before the very wide one");
        near(190f, capped.get(0).height, "and not higher than 190");
        yes(capped.get(0).widths[0] < w, "so it does not fill the width");

        // No shape known: 16:9.
        List<Row> unknown = rows(w, 0f, -1f, Float.NaN, Float.POSITIVE_INFINITY);
        yes(unknown.size() == 2 && unknown.get(0).count == 2, "unknown shapes are laid out as 16:9");
        near(96.75f, unknown.get(0).height, "like two wide films");

        // Any list: every film once and in order, nothing cropped, nothing wider than the room,
        // no row above 190, full rows fill the width unless capped, the last row at most 112.
        Random random = new Random(7);
        for (int round = 0; round < 2_000; round++) {
            int n = 1 + random.nextInt(40);
            float[] ratios = new float[n];
            for (int i = 0; i < n; i++) ratios[i] = random.nextInt(10) == 0 ? 0f : 0.3f + random.nextFloat() * 3.2f;
            float width = 280f + random.nextInt(900);
            List<Row> all = FilmRows.rows(ratios, width, 14f, 112f, 190f, 240f);
            int next = 0;
            for (int r = 0; r < all.size(); r++) {
                Row row = all.get(r);
                yes(row.first == next && row.count >= 1, "films in order, none left out");
                next += row.count;
                yes(row.height <= (n == 1 ? 240.01f : 190.01f) && row.height >= 1f, "a row between 1 and 190 high, one film alone up to 240: " + row.height);
                float sum = 14f * (row.count - 1);
                for (int i = 0; i < row.count; i++) {
                    near(FilmRows.shape(ratios[row.first + i]), row.widths[i] / row.height, "a film keeps its shape");
                    sum += row.widths[i];
                }
                yes(sum <= width + 0.05f, "a row is never wider than the room: " + sum + " in " + width);
                boolean last = r == all.size() - 1;
                if (!last && row.height < 189.9f) near(width, sum, "a full row fills the width");
                if (last) yes(n == 1 || row.height <= 112.01f || Math.abs(sum - width) < 0.05f, "the last row is at most 112 unless it ended by the rule");
            }
            yes(next == n, "every film is in a row");
        }

        // A hundred thousand films are laid out at once.
        float[] many = new float[100_000];
        for (int i = 0; i < many.length; i++) many[i] = i % 3 == 0 ? tall : wide;
        long began = System.nanoTime();
        List<Row> lots = FilmRows.rows(many, w, 14f, 112f, 190f, 240f);
        yes(!lots.isEmpty() && (System.nanoTime() - began) / 1_000_000 < 2_000, "a hundred thousand films in well under two seconds");

        System.out.println("FilmRowsTest: " + checks + " checks pass");
    }
}
